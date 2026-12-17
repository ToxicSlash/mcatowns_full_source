package com.example.mcatowns.town;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.PersistentState;

import java.util.HashMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Dimension-local authority for outstanding invitations. No resident membership,
 * home reservations, tick scans or entity copies. All mutations on server thread.
 * Transfer intent and arrival timestamp are persisted with the same UUID.
 */
public final class SpecialistInvitations extends PersistentState {
    // Provisional independent queue cap; not a rank, bed or employment limit.
    static final int MAX_PER_TOWN=4;
    private final Map<UUID,Invitation> pending=new HashMap<>();
    private final ArrayDeque<UUID> work=new ArrayDeque<>();
    private final Map<String,Integer> activeByTown=new HashMap<>();

    public enum Phase { INVITED, TRANSFER_INTENT, ARRIVED, EXPIRED, COMMITTED, CANCELLED }

    public record Invitation(UUID villager, UUID owner, String townId,
                             SpecialistIntroductionCatalog.Choice choice, BlockPos recruitmentPosition,
                             Vec3d departure, BlockPos source, Phase phase, BlockPos landing, long arrivedAt) {
        public Invitation {
            recruitmentPosition=recruitmentPosition.toImmutable();
            source=source.toImmutable();
            if(landing!=null)landing=landing.toImmutable();
            if(!Double.isFinite(departure.x)||!Double.isFinite(departure.y)||!Double.isFinite(departure.z)
                    ||phase==null||(phase!=Phase.CANCELLED&&((phase==Phase.INVITED)!=(landing==null)
                    ||((phase==Phase.ARRIVED||phase==Phase.EXPIRED||phase==Phase.COMMITTED)!=(arrivedAt>=0))))
                    ||(phase==Phase.CANCELLED&&arrivedAt>=0&&landing==null))
                throw new IllegalArgumentException("Invalid invitation lifecycle");
        }
        public Invitation(UUID villager,UUID owner,String townId,SpecialistIntroductionCatalog.Choice choice,
                          BlockPos recruitmentPosition){
            this(villager,owner,townId,choice,recruitmentPosition,Vec3d.ofBottomCenter(recruitmentPosition),
                    recruitmentPosition,Phase.INVITED,null,-1);
        }
        public Invitation(UUID villager,UUID owner,String townId,SpecialistIntroductionCatalog.Choice choice,
                          BlockPos recruitmentPosition,Vec3d departure,BlockPos source){
            this(villager,owner,townId,choice,recruitmentPosition,departure,source,Phase.INVITED,null,-1);
        }
        Invitation with(Phase next,BlockPos newSource,BlockPos newLanding,long arrival){
            return new Invitation(villager,owner,townId,choice,recruitmentPosition,departure,newSource,next,newLanding,arrival);
        }
        public boolean terminal(){return phase==Phase.EXPIRED||phase==Phase.COMMITTED||phase==Phase.CANCELLED;}
        public boolean due(long now){return phase==Phase.ARRIVED&&SpecialistTravelPolicy.expired(arrivedAt,now);}
    }

    public static SpecialistInvitations get(ServerWorld world){
        return world.getPersistentStateManager().getOrCreate(SpecialistInvitations::fromNbt,
                SpecialistInvitations::new,"mcatowns_specialist_invitations");
    }

    public Invitation find(UUID villager){return pending.get(villager);}

    /** A receipt is single-use even if its villager changes dimensions.
     * Request-time only: query other dimension state by UUID, never load chunks
     * or traverse invitation histories. Cancellation still releases local work. */
    static boolean hasRecordInOtherWorld(ServerWorld world,UUID villager,
                                         java.util.function.Predicate<Invitation> matches){
        for(var other:world.getServer().getWorlds()){
            if(other==world)continue;
            var entry=get(other).find(villager);
            if(entry!=null&&matches.test(entry))return true;
        }
        return false;
    }

    boolean canAdd(UUID villager,String townId){
        if(villager==null||townId==null||townId.isBlank()||pending.containsKey(villager))return false;
        return activeByTown.getOrDefault(townId,0)<MAX_PER_TOWN;
    }

    boolean add(Invitation invitation){
        if(invitation==null||invitation.phase()!=Phase.INVITED||invitation.owner()==null||invitation.choice()==null
                ||!SpecialistIntroductionCatalog.choices().contains(invitation.choice())
                ||!canAdd(invitation.villager(),invitation.townId()))return false;
        pending.put(invitation.villager(),invitation);
        indexActive(invitation);
        markDirty();
        return true;
    }

    private void indexActive(Invitation entry){
        if(entry.terminal())return;
        work.addLast(entry.villager());
        activeByTown.merge(entry.townId(),1,Integer::sum);
    }
    private void unindexActive(Invitation entry){
        if(entry.terminal())return;
        work.remove(entry.villager());
        activeByTown.computeIfPresent(entry.townId(),(id,count)->count<=1?null:count-1);
    }

    /** Bounded round-robin of actual pending records, not world/entity scans. */
    List<Invitation> nextBatch(int limit){
        int count=Math.min(Math.max(0,limit),work.size());
        var batch=new ArrayList<Invitation>(count);
        for(int i=0;i<count;i++){
            UUID id=work.removeFirst();
            var entry=pending.get(id);
            if(entry!=null){work.addLast(id);batch.add(entry);}
        }
        return batch;
    }
    boolean remove(Invitation expected){
        if(expected==null||!pending.remove(expected.villager(),expected))return false;
        unindexActive(expected);
        markDirty();
        return true;
    }

    /** Compare-and-transition on the server thread; stale handles cannot mutate state. */
    private Invitation replace(Invitation expected,Invitation next){
        if(expected==null||!expected.equals(pending.get(expected.villager())))return null;
        pending.put(expected.villager(),next);
        if(!expected.terminal()&&next.terminal())unindexActive(expected);
        markDirty();
        return next;
    }
    Invitation updateSource(Invitation expected,BlockPos source){
        if(expected==null||expected.phase()!=Phase.INVITED)return null;
        if(expected.source().equals(source))return expected.equals(find(expected.villager()))?expected:null;
        return replace(expected,expected.with(Phase.INVITED,source,null,-1));
    }
    Invitation beginTransfer(Invitation expected,BlockPos source,BlockPos landing){
        if(expected==null||expected.phase()!=Phase.INVITED||landing==null)return null;
        return replace(expected,expected.with(Phase.TRANSFER_INTENT,source,landing,-1));
    }
    Invitation markArrived(Invitation expected,long now){
        if(expected==null||expected.phase()!=Phase.TRANSFER_INTENT||now<0)return null;
        return replace(expected,expected.with(Phase.ARRIVED,expected.source(),expected.landing(),now));
    }
    /** Reconcile an entity save newer than the queue, never reset the clock.
     * Identity comparison includes the original invitation and planned landing. */
    Invitation recoverArrival(Invitation expected,SpecialistArrival witness,long now){
        if(expected==null||expected.terminal()||witness==null||!witness.matches(expected)
                ||witness.time()>now)return null;
        long at=expected.phase()==Phase.ARRIVED?Math.min(expected.arrivedAt(),witness.time()):witness.time();
        return replace(expected,expected.with(Phase.ARRIVED,expected.source(),witness.landing(),at));
    }
    Invitation cancel(Invitation expected){
        if(expected==null||expected.terminal())return null;
        return replace(expected,expected.with(Phase.CANCELLED,expected.source(),expected.landing(),expected.arrivedAt()));
    }
    /** Rare ownership deletion/refoundation, never an idle tick scan. */
    List<UUID> cancelTown(String townId){
        var cancelled=new ArrayList<UUID>();
        if(!activeByTown.containsKey(townId))return cancelled;
        for(var id:List.copyOf(work)){
            var entry=find(id);
            if(entry!=null&&entry.townId().equals(townId)&&cancel(entry)!=null)cancelled.add(id);
        }
        return cancelled;
    }
    Invitation markCommitted(Invitation expected){
        if(expected==null||expected.phase()!=Phase.ARRIVED)return null;
        return replace(expected,expected.with(Phase.COMMITTED,expected.source(),expected.landing(),expected.arrivedAt()));
    }
    Invitation markExpired(Invitation expected,long now){
        if(expected==null||!expected.due(now))return null;
        // Retain identity until a future entity-load cleanup can safely remove it.
        return replace(expected,expected.with(Phase.EXPIRED,expected.source(),expected.landing(),expected.arrivedAt()));
    }
    public static SpecialistInvitations fromNbt(NbtCompound nbt){
        var state=new SpecialistInvitations();
        var entries=nbt.getList("Invitations",NbtElement.COMPOUND_TYPE);
        for(int i=0;i<entries.size();i++){
            var tag=entries.getCompound(i);
            if(!tag.containsUuid("Villager")||!tag.containsUuid("Owner")
                    ||!tag.contains("RecruitmentPosition",NbtElement.LONG_TYPE))continue;
            String town=tag.getString("Town");
            if(town.isBlank())continue;
            var role=SpecialistType.fromId(tag.getString("Role"));
            String quest=tag.getString("Quest");
            var choice=SpecialistIntroductionCatalog.choices().stream()
                    .filter(c->c.role()==role&&c.questId().equals(quest)).findFirst().orElse(null);
            if(choice==null)continue;
            UUID id=tag.getUuid("Villager");
            // Keep saved invitations even if a future version lowers the cap.
            var recruitment=BlockPos.fromLong(tag.getLong("RecruitmentPosition"));
            try{
                var phase=tag.contains("Phase",NbtElement.STRING_TYPE)?Phase.valueOf(tag.getString("Phase")):Phase.INVITED;
                var source=tag.contains("Source",NbtElement.LONG_TYPE)?BlockPos.fromLong(tag.getLong("Source")):recruitment;
                var departure=tag.contains("DepartureX",NbtElement.DOUBLE_TYPE)
                        &&tag.contains("DepartureY",NbtElement.DOUBLE_TYPE)&&tag.contains("DepartureZ",NbtElement.DOUBLE_TYPE)
                        ?new Vec3d(tag.getDouble("DepartureX"),tag.getDouble("DepartureY"),tag.getDouble("DepartureZ"))
                        :Vec3d.ofBottomCenter(recruitment);
                var landing=tag.contains("Landing",NbtElement.LONG_TYPE)?BlockPos.fromLong(tag.getLong("Landing")):null;
                long arrival=tag.contains("ArrivedAt",NbtElement.LONG_TYPE)?tag.getLong("ArrivedAt"):-1;
                state.pending.putIfAbsent(id,new Invitation(id,tag.getUuid("Owner"),town,choice,recruitment,
                        departure,source,phase,landing,arrival));
            }catch(IllegalArgumentException ignored){
                // Malformed state does not grant movement, employment or expiry.
            }
        }
        state.pending.values().forEach(state::indexActive);
        return state;
    }

    @Override public NbtCompound writeNbt(NbtCompound nbt){
        var entries=new NbtList();
        for(var invitation:pending.values()){
            var tag=new NbtCompound();
            tag.putUuid("Villager",invitation.villager());
            tag.putUuid("Owner",invitation.owner());
            tag.putString("Town",invitation.townId());
            tag.putString("Role",invitation.choice().role().id());
            tag.putString("Quest",invitation.choice().questId());
            tag.putLong("RecruitmentPosition",invitation.recruitmentPosition().asLong());
            tag.putDouble("DepartureX",invitation.departure().x);
            tag.putDouble("DepartureY",invitation.departure().y);
            tag.putDouble("DepartureZ",invitation.departure().z);
            tag.putLong("Source",invitation.source().asLong());
            tag.putString("Phase",invitation.phase().name());
            if(invitation.landing()!=null)tag.putLong("Landing",invitation.landing().asLong());
            if(invitation.arrivedAt()>=0)tag.putLong("ArrivedAt",invitation.arrivedAt());
            entries.add(tag);
        }
        nbt.put("Invitations",entries);
        return nbt;
    }
}
