package com.example.mcatowns.town;

import net.minecraft.block.Blocks;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.UUID;

/** Loaded-world half of specialist transport. No forced generation, entity cloning,
 * per-entity ticks or permanent tickets. Not registered in the live lifecycle yet.
 */
public final class SpecialistRelocationService {
    private SpecialistRelocationService(){}
    public enum Result { REJECTED, NOT_DEPARTED, SOURCE_UNLOADED, DESTINATION_UNREADY, ARRIVED, ALREADY_ARRIVED }

    public static Result advance(ServerPlayerEntity owner,UUID candidate){
        if(owner==null||candidate==null)return Result.REJECTED;
        var world=owner.getServerWorld();
        if(!world.getServer().isOnThread())return Result.REJECTED;
        var state=SpecialistInvitations.get(world);
        var entry=state.find(candidate);
        if(entry==null||!entry.owner().equals(owner.getUuid())||entry.terminal())return Result.REJECTED;
        var registry=PlayerTownRegistry.get(world);
        var town=registry.getTownById(entry.townId()).orElse(null);
        if(town==null||!registry.isOwner(entry.townId(),owner))return Result.REJECTED;
        long now=world.getServer().getOverworld().getTime();
        if(entry.phase()==SpecialistInvitations.Phase.ARRIVED){
            return reconcileLoaded(world,state,entry,now)?Result.ALREADY_ARRIVED:Result.DESTINATION_UNREADY;
        }
        var loaded=world.getEntity(candidate);
        if(loaded instanceof VillagerEntity npc&&valid(entry,npc)&&SpecialistArrival.get(npc)!=null){
            return reconcileLoaded(world,state,entry,now)?Result.ALREADY_ARRIVED:Result.REJECTED;
        }
        if(entry.phase()==SpecialistInvitations.Phase.INVITED){
            var delta=owner.getPos().subtract(entry.departure());
            if(!SpecialistTravelPolicy.departed(delta.x,delta.y,delta.z))return Result.NOT_DEPARTED;
        }
        var entity=world.getEntity(candidate);
        if(entity==null)return Result.SOURCE_UNLOADED;
        if(!(entity instanceof VillagerEntity villager)||!valid(entry,villager))return Result.REJECTED;
        if(TownSavedData.get(world,town.townId()).getResidents().contains(candidate))return Result.REJECTED;
        if(entry.phase()==SpecialistInvitations.Phase.INVITED){
            var landing=findLanding(world,villager,town.center());
            if(landing==null)return Result.DESTINATION_UNREADY;
            entry=state.beginTransfer(entry,villager.getBlockPos(),landing);
            if(entry==null)return Result.REJECTED;
        }
        var landing=entry.landing();
        // A saved intent may have moved the entity before the queue was saved.
        // Confirm the exact live UUID at the planned position before retry.
        if(!atLanding(villager,landing)){
            if(!safe(world,villager,landing))return Result.DESTINATION_UNREADY;
            villager.getNavigation().stop();
            villager.requestTeleport(landing.getX()+.5,landing.getY(),landing.getZ()+.5);
            if(!atLanding(villager,landing))return Result.DESTINATION_UNREADY;
        }
        if(!SpecialistArrival.record(villager,SpecialistArrival.of(entry,landing,now)))return Result.REJECTED;
        return state.markArrived(entry,now)==null?Result.REJECTED:Result.ARRIVED;
    }

    /** Queue newer than entity: recover only the original source chunk or
     * already-confirmed landing. No teleport of a normally wandering NPC
     * with an existing valid receipt. No forced loads for recovery. */
    static boolean reconcileLoaded(ServerWorld world,SpecialistInvitations state,SpecialistInvitations.Invitation entry,long now){
        if(entry.terminal()||!(world.getEntity(entry.villager()) instanceof VillagerEntity villager)||!valid(entry,villager))return false;
        var witness=SpecialistArrival.get(villager);
        if(witness!=null){
            if(!witness.matches(entry)||witness.time()>now)return false;
            if(entry.phase()==SpecialistInvitations.Phase.ARRIVED&&entry.arrivedAt()==witness.time())return true;
            var recovered=state.recoverArrival(entry,witness,now);
            if(recovered==null)return false;
            // Both files must agree on the earlier timestamp before registration.
            return recovered.arrivedAt()==witness.time()||SpecialistArrival.record(villager,
                    SpecialistArrival.of(recovered,recovered.landing(),recovered.arrivedAt()));
        }
        if(entry.phase()!=SpecialistInvitations.Phase.ARRIVED||entry.due(now)||entry.arrivedAt()>now)return false;
        var landing=entry.landing();
        if(!atLanding(villager,landing)){
            if(!new net.minecraft.util.math.ChunkPos(villager.getBlockPos()).equals(new net.minecraft.util.math.ChunkPos(entry.source()))
                    ||!safe(world,villager,landing))return false;
            villager.getNavigation().stop();
            villager.requestTeleport(landing.getX()+.5,landing.getY(),landing.getZ()+.5);
            if(!atLanding(villager,landing))return false;
        }
        return SpecialistArrival.record(villager,SpecialistArrival.of(entry,landing,entry.arrivedAt()));
    }
    static boolean valid(SpecialistInvitations.Invitation entry,VillagerEntity villager){
        return villager.isAlive()&&!villager.isBaby()&&!villager.hasVehicle()&&!villager.hasPassengers()
                &&matchesReceipt(entry,villager);
    }
    static boolean matchesReceipt(SpecialistInvitations.Invitation entry,VillagerEntity villager){
        if(!entry.villager().equals(villager.getUuid())
                ||!Registries.ENTITY_TYPE.getId(villager.getType()).getNamespace().equals("mca"))return false;
        var receipt=SpecialistCandidate.get(villager);
        var origin=SpecialistOrigin.get(villager);
        return receipt!=null&&entry.choice().equals(receipt.choice())&&entry.owner().equals(receipt.claimant())
                &&origin!=null&&origin.origin()==SpecialistIntroductionCatalog.Origin.WILD;
    }
    static boolean atLanding(VillagerEntity villager,BlockPos landing){
        return SpecialistTravelPolicy.atLanding(villager.getX()-landing.getX()-.5,
                villager.getY()-landing.getY(),villager.getZ()-landing.getZ()-.5);
    }
    private static BlockPos findLanding(ServerWorld world,VillagerEntity villager,BlockPos center){
        // Fixed bounded near-centre search. Prefer nearest horizontal ring.
        for(int radius=0;radius<=4;radius++)for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++){
            if(Math.max(Math.abs(dx),Math.abs(dz))!=radius)continue;
            for(int dy:new int[]{0,1,-1,2,-2}){
                var p=center.add(dx,dy,dz);
                if(safe(world,villager,p))return p;
            }
        }
        return null;
    }
    private static boolean safe(ServerWorld world,VillagerEntity villager,BlockPos p){
        if(p.getY()<=world.getBottomY()||p.getY()+2>=world.getTopY()||!world.getWorldBorder().contains(p))return false;
        // Check surrounding columns first so collision queries never initiate generation.
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)
            if(!world.isChunkLoaded(p.add(dx,0,dz))||!world.getWorldBorder().contains(p.add(dx,0,dz)))return false;
        var below=world.getBlockState(p.down());
        if(!below.isSolidBlock(world,p.down())||!below.getFluidState().isEmpty()
                ||below.isOf(Blocks.MAGMA_BLOCK)||below.isOf(Blocks.CACTUS)||below.isOf(Blocks.CAMPFIRE)
                ||below.isOf(Blocks.SOUL_CAMPFIRE))return false;
        if(!world.getBlockState(p).isAir()||!world.getBlockState(p.up()).isAir())return false;
        var box=villager.getBoundingBox().offset(p.getX()+.5-villager.getX(),p.getY()-villager.getY(),p.getZ()+.5-villager.getZ());
        return world.isSpaceEmpty(villager,box);
    }
}
