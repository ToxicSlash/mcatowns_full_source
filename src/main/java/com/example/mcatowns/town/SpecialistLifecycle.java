package com.example.mcatowns.town;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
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
        final Set<UUID> expiryChecks=new LinkedHashSet<>();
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
        ServerLivingEntityEvents.AFTER_DEATH.register((entity,source)->{
            if(entity instanceof VillagerEntity&&entity.getWorld() instanceof ServerWorld world)
                cancelPending(world,entity.getUuid());
        });
        ServerEntityWorldChangeEvents.AFTER_ENTITY_CHANGE_WORLD.register((original,replacement,origin,destination)->{
            if(original instanceof VillagerEntity)cancelPending(origin,original.getUuid());
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity,world)->{
            if(!(entity instanceof VillagerEntity villager)||SpecialistCandidate.get(villager)==null)return;
            var state=SpecialistInvitations.get(world);
            var runtime=RUNTIMES.get(world);
            if(runtime!=null)runtime.expiryChecks.remove(villager.getUuid());
            var entry=state.find(villager.getUuid());
            if(entry!=null&&entry.phase()==SpecialistInvitations.Phase.INVITED
                    &&SpecialistRelocationService.valid(entry,villager))
                state.updateSource(entry,villager.getBlockPos());
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity,world)->{
            if(!(entity instanceof VillagerEntity villager)||SpecialistCandidate.get(villager)==null)return;
            var entry=SpecialistInvitations.get(world).find(villager.getUuid());
            if(entry==null)return;
            long now=world.getServer().getOverworld().getTime();
            if(entry.phase()==SpecialistInvitations.Phase.EXPIRED||entry.due(now))
                RUNTIMES.computeIfAbsent(world,w->new Runtime()).expiryChecks.add(villager.getUuid());
        });
        // Entity-manager callbacks only queue identity; destructive cleanup
        // happens after world ticking. Expired unloaded tombstones do not tick.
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
                    ||entry.phase()==SpecialistInvitations.Phase.ARRIVED||entry.terminal()){
                release(world,lease);active.remove();
            }
        }
        if(Math.floorMod(now,20)!=0)return;
        // Copy at most one batch before discard: unload callbacks may remove
        // IDs from this same set, so never hold its iterator across callbacks.
        var expiredIds=runtime.expiryChecks.stream().limit(BATCH).toList();
        runtime.expiryChecks.removeAll(expiredIds);
        for(var id:expiredIds)cleanupExpired(world,runtime,state,id,now);
        var registry=PlayerTownRegistry.get(world);
        for(var entry:state.nextBatch(BATCH)){
            UUID id=entry.villager();
            var town=registry.getTownById(entry.townId()).orElse(null);
            if(town==null||!registry.isOwner(entry.townId(),entry.owner())){
                // Town removed/ownership lost: retire admission without deleting the NPC.
                cancelPending(world,id);
                continue;
            }
            var data=TownSavedData.get(world,entry.townId());
            if(data.getResidents().contains(id)){
                // Retain a committed terminal record after registration:
                // an invitation save newer than town data cannot invite again.
                stopLease(world,runtime,id);
                runtime.attempted.remove(id);
                if(entry.phase()==SpecialistInvitations.Phase.ARRIVED)state.markCommitted(entry);
                else finish(world,runtime,state,entry);
                continue;
            }
            if(world.getEntity(id) instanceof VillagerEntity npc&&SpecialistArrival.get(npc)!=null
                    &&!entry.terminal()){
                SpecialistRelocationService.reconcileLoaded(world,state,entry,now);
                entry=state.find(id);
                if(entry==null)continue;
            }
            if(entry.due(now)){
                entry=state.markExpired(entry,now);
                if(entry==null)continue;
            }
            if(entry.phase()==SpecialistInvitations.Phase.EXPIRED){
                cleanupExpired(world,runtime,state,id,now);
                continue;
            }
            if(entry.phase()==SpecialistInvitations.Phase.ARRIVED){
                SpecialistRelocationService.reconcileLoaded(world,state,entry,now);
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
    private static void cleanupExpired(ServerWorld world,Runtime runtime,SpecialistInvitations state,UUID id,long now){
        var entry=state.find(id);
        if(entry==null||!(entry.phase()==SpecialistInvitations.Phase.EXPIRED||entry.due(now)))return;
        if(residentAnywhere(world,id)){
            // A saved employment always wins over an old expiry record.
            finish(world,runtime,state,entry);
            return;
        }
        if(entry.due(now))entry=state.markExpired(entry,now);
        if(entry==null||entry.phase()!=SpecialistInvitations.Phase.EXPIRED)return;
        stopLease(world,runtime,id);
        runtime.attempted.remove(id);
        var entity=world.getEntity(id);
        if(entity instanceof VillagerEntity villager&&SpecialistRelocationService.matchesReceipt(entry,villager)
                &&villager.isAlive()){
            // A mount/passenger state must not prevent expiry forever. Do not
            // remove any other entity: dismount this one before discard.
            villager.stopRiding();
            villager.removeAllPassengers();
            villager.discard();
        }
        // Retain only the persistent identity tombstone, not recurring work.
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
    public static void cancelTown(ServerWorld world,String townId){
        if(!SpecialistLifecycleActivation.enabled())return;
        var state=SpecialistInvitations.get(world);
        var runtime=RUNTIMES.get(world);
        for(var id:state.cancelTown(townId))if(runtime!=null){
            stopLease(world,runtime,id);
            runtime.attempted.remove(id);
            runtime.expiryChecks.remove(id);
        }
    }
    private static void cancelPending(ServerWorld world,UUID id){
        var state=SpecialistInvitations.get(world);
        if(state.cancel(state.find(id))==null)return;
        var runtime=RUNTIMES.get(world);
        if(runtime!=null){
            stopLease(world,runtime,id);
            runtime.attempted.remove(id);
            runtime.expiryChecks.remove(id);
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
