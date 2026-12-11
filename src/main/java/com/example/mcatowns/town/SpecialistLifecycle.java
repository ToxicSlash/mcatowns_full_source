package com.example.mcatowns.town;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;

import java.util.*;

/** Dormant until the complete specialist feature is activated. A small
 * round-robin of saved invitations, plus at most two asynchronous readiness
 * leases server-wide. No synchronous chunk requests or global entity scans. */
public final class SpecialistLifecycle {
    private SpecialistLifecycle(){}
    private static final int BATCH=16, MAX_LEASES=2, RADIUS=2;
    private static final int LEASE_TICKS=100;
    private static final ChunkTicketType<UUID> TICKET=ChunkTicketType.create(
            "mcatowns_specialist_travel",Comparator.<UUID>naturalOrder(),LEASE_TICKS);
    private record Lease(UUID id,UUID owner,Set<ChunkPos> chunks,long until){}
    private static final class Runtime {
        final Map<UUID,Lease> leases=new HashMap<>();
        // One readiness attempt per owner session.
        // Missing/dead source cannot cause endless background chunk requests.
        final Map<UUID,UUID> attempted=new HashMap<>();
    }
    private static final Map<ServerWorld,Runtime> RUNTIMES=new IdentityHashMap<>();
    private static boolean registered;
    public static void register(){
        if(registered)return;
        registered=true;
        ServerTickEvents.END_WORLD_TICK.register(SpecialistLifecycle::tick);
        ServerWorldEvents.UNLOAD.register((server,world)->{
            var runtime=RUNTIMES.remove(world);
            if(runtime!=null)for(var lease:runtime.leases.values())release(world,lease);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->{
            UUID owner=handler.player.getUuid();
            for(var item:RUNTIMES.entrySet()){
                var runtime=item.getValue();
                runtime.attempted.values().removeIf(owner::equals);
                var it=runtime.leases.values().iterator();
                while(it.hasNext()){
                    var lease=it.next();
                    if(lease.owner().equals(owner)){release(item.getKey(),lease);it.remove();}
                }
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity,world)->{
            if(!(entity instanceof VillagerEntity villager)||SpecialistCandidate.get(villager)==null)return;
            var state=SpecialistInvitations.get(world);
            var entry=state.find(villager.getUuid());
            if(entry!=null&&entry.phase()==SpecialistInvitations.Phase.INVITED
                    &&SpecialistRelocationService.valid(entry,villager))
                state.updateSource(entry,villager.getBlockPos());
        });
        // No mutation/discard inside the entity-manager load callback. The
        // bounded world-tick pass reconciles loaded entities and due entries.
    }

    static void tick(ServerWorld world){
        var runtime=RUNTIMES.computeIfAbsent(world,w->new Runtime());
        var state=SpecialistInvitations.get(world);
        long now=world.getServer().getOverworld().getTime();
        var active=runtime.leases.values().iterator();
        while(active.hasNext()){
            var lease=active.next();
            var entry=state.find(lease.id());
            var owner=world.getServer().getPlayerManager().getPlayer(lease.owner());
            if(now>=lease.until()||entry==null||owner==null||owner.getWorld()!=world
                    ||entry.phase()==SpecialistInvitations.Phase.ARRIVED||entry.phase()==SpecialistInvitations.Phase.EXPIRED){
                release(world,lease);active.remove();
            }
        }
        if(Math.floorMod(now,20)!=0)return;
        var registry=PlayerTownRegistry.get(world);
        for(var entry:state.nextBatch(BATCH)){
            UUID id=entry.villager();
            var town=registry.getTownById(entry.townId()).orElse(null);
            if(town==null||!registry.isOwner(entry.townId(),entry.owner())){
                // Town removed/ownership lost: release the invitation, not the NPC.
                finish(world,runtime,state,entry);
                continue;
            }
            var data=TownSavedData.get(world,entry.townId());
            if(data.getResidents().contains(id)){
                // A committed employment wins over stale pending state.
                finish(world,runtime,state,entry);
                continue;
            }
            if(entry.due(now)){
                entry=state.markExpired(entry,now);
                if(entry==null)continue;
            }
            if(entry.phase()==SpecialistInvitations.Phase.EXPIRED){
                stopLease(world,runtime,id);
                var entity=world.getEntity(id);
                if(entity instanceof VillagerEntity villager&&SpecialistRelocationService.valid(entry,villager)
                        &&!residentAnywhere(world,id)){
                    // Keep the tombstone: entity and PersistentState files can
                    // be saved independently. A restored expired NPC is still denied.
                    villager.discard();
                }
                continue;
            }
            if(entry.phase()==SpecialistInvitations.Phase.ARRIVED){
                stopLease(world,runtime,id);
                continue;
            }
            var owner=world.getServer().getPlayerManager().getPlayer(entry.owner());
            if(owner==null||owner.getWorld()!=world)continue;
            if(world.getEntity(id) instanceof VillagerEntity villager
                    &&SpecialistRelocationService.valid(entry,villager)
                    &&entry.phase()==SpecialistInvitations.Phase.INVITED){
                var updated=state.updateSource(entry,villager.getBlockPos());
                if(updated!=null)entry=updated;
            }
            var result=SpecialistRelocationService.advance(owner,id);
            if(result==SpecialistRelocationService.Result.ARRIVED||result==SpecialistRelocationService.Result.ALREADY_ARRIVED){
                stopLease(world,runtime,id);
                runtime.attempted.remove(id);
            }else if(result==SpecialistRelocationService.Result.SOURCE_UNLOADED
                    ||result==SpecialistRelocationService.Result.DESTINATION_UNREADY){
                tryLease(world,runtime,entry,town,now);
            }else if(result==SpecialistRelocationService.Result.REJECTED){
                stopLease(world,runtime,id);
            }
        }
    }
    private static boolean residentAnywhere(ServerWorld world,UUID id){
        // Destructive cleanup is rare and only for a matching expired loaded
        // NPC; consult existing town authority before removal.
        return TownManager.getTickContexts(world).stream()
                .anyMatch(town->TownSavedData.get(world,town.townId()).getResidents().contains(id));
    }
    private static void tryLease(ServerWorld world,Runtime runtime,SpecialistInvitations.Invitation entry,TownContext town,long now){
        if(runtime.attempted.containsKey(entry.villager())||runtime.leases.containsKey(entry.villager()))return;
        int count=RUNTIMES.values().stream().mapToInt(r->r.leases.size()).sum();
        if(count>=MAX_LEASES)return;
        var destination=entry.landing()==null?town.center():entry.landing();
        if(!world.getWorldBorder().contains(entry.source())||!world.getWorldBorder().contains(destination))return;
        var source=new ChunkPos(entry.source());
        var target=new ChunkPos(destination);
        Set<ChunkPos> chunks=new LinkedHashSet<>();
        chunks.add(source);chunks.add(target);
        runtime.attempted.put(entry.villager(),entry.owner());
        var lease=new Lease(entry.villager(),entry.owner(),Set.copyOf(chunks),now+LEASE_TICKS);
        runtime.leases.put(entry.villager(),lease);
        try{
            for(var chunk:lease.chunks())world.getChunkManager().addTicket(TICKET,chunk,RADIUS,lease.id());
        }catch(RuntimeException failure){
            stopLease(world,runtime,lease.id());
            throw failure;
        }
    }
    private static void finish(ServerWorld world,Runtime runtime,SpecialistInvitations state,SpecialistInvitations.Invitation entry){
        stopLease(world,runtime,entry.villager());
        runtime.attempted.remove(entry.villager());
        state.remove(entry);
    }
    private static void stopLease(ServerWorld world,Runtime runtime,UUID id){
        var lease=runtime.leases.remove(id);
        if(lease!=null)release(world,lease);
    }
    private static void release(ServerWorld world,Lease lease){
        for(var chunk:lease.chunks())world.getChunkManager().removeTicket(TICKET,chunk,RADIUS,lease.id());
    }
}
