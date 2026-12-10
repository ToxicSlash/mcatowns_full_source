package com.example.mcatowns.gametest;

import com.example.mcatowns.town.SpecialistCandidate;
import com.example.mcatowns.town.SpecialistIntroductionCatalog;
import com.example.mcatowns.town.SpecialistOrigin;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

/** Real save/stop/reopen of the exact givers that completed the native claims.
 * Runs only in the disposable connected fixture and its subsequent server JVM.
 */
final class SpecialistClaimRestartFixture {
    static final String TAG="mcatowns_ci_specialist_restart";
    private static final BlockPos PARK=new BlockPos(8,240,8);
    private SpecialistClaimRestartFixture(){}

    static void retain(ServerWorld world,List<VillagerEntity> villagers)throws IOException{
        String directory=System.getProperty("town.test.connected");
        require(directory!=null,"Connected fixture directory absent");
        require(villagers.size()==4,"Expected three claimed givers and native child");
        var expected=new Properties();
        int roles=0,born=0;
        for(int i=0;i<villagers.size();i++){
            var villager=villagers.get(i);
            var origin=SpecialistOrigin.get(villager);
            var decision=SpecialistCandidate.get(villager);
            require(origin!=null,"Missing origin before restart");
            if(origin.origin()==SpecialistIntroductionCatalog.Origin.WILD){
                require(decision!=null&&decision.choice()!=null&&decision.claimant()!=null,"Missing native claim before restart");
                roles++;
            }else{
                require(origin.origin()==SpecialistIntroductionCatalog.Origin.BORN&&decision==null,"Unexpected birth decision");
                born++;
            }
            expected.setProperty("id."+i,villager.getUuid().toString());
            snapshot(expected,i,villager);
            villager.setAiDisabled(true);
            villager.setNoGravity(true);
            villager.setInvulnerable(true);
            villager.setPersistent();
            villager.setVelocity(0,0,0);
            villager.addCommandTag(TAG);
            // Same loaded spawn chunk, above all later town interactions.
            villager.refreshPositionAndAngles(PARK.getX()+i+.5,PARK.getY(),PARK.getZ()+.5,0,0);
        }
        require(roles==3&&born==1,"Wrong restart cohort");
        try(var output=Files.newOutputStream(Path.of(directory,"specialist-restart.properties"))){
            expected.store(output,"Observed native claim receipts before server shutdown");
        }
        System.out.println("TOWN_NATIVE_SPECIALIST_WORLD_RESTART_READY roles=3 born=1");
    }

    /** Exercise the real native claim receipt after the owner founds a town,
     * before registering a single building, bed or employment slot. */
    static void inviteOwner(net.minecraft.server.network.ServerPlayerEntity player,
                            com.example.mcatowns.town.TownContext town,
                            com.example.mcatowns.town.TownSavedData data){
        var world=player.getServerWorld();
        var giver=claimedArchitect(world);
        var receipt=SpecialistCandidate.get(giver);
        require(data.getRegisteredBuildings().isEmpty(),"Invitation fixture requires no buildings");
        var residents=Set.copyOf(data.getResidents());
        var original=player.getPos();
        float yaw=player.getYaw(),pitch=player.getPitch();
        var items=new java.util.ArrayList<net.minecraft.item.ItemStack>();
        for(int i=0;i<player.getInventory().size();i++)items.add(player.getInventory().getStack(i).copy());
        try{
            player.teleport(world,giver.getX()+1,giver.getY(),giver.getZ(),yaw,pitch);
            require(com.example.mcatowns.town.SpecialistInvitationService.canInvite(player,giver),"Actual claimant cannot invite without a bed");
            require(com.example.mcatowns.town.SpecialistInvitationService.invite(player,giver),"Native claim invitation failed");
            var entry=com.example.mcatowns.town.SpecialistInvitations.get(world).find(giver.getUuid());
            require(entry!=null&&entry.owner().equals(player.getUuid())&&entry.townId().equals(town.townId())
                    &&entry.choice().equals(receipt.choice())&&entry.recruitmentPosition().equals(player.getBlockPos()),
                    "Incorrect owner-bound invitation");
            require(!com.example.mcatowns.town.SpecialistInvitationService.invite(player,giver),"Duplicate invitation");
            require(residents.equals(data.getResidents())&&!data.getSpecialists().containsKey(giver.getUuid()),"Invitation added employment");
            for(int i=0;i<items.size();i++)require(net.minecraft.item.ItemStack.areEqual(items.get(i),player.getInventory().getStack(i)),"Invitation charged inventory");
            System.out.println("TOWN_SPECIALIST_INVITATION_OWNER_OK");
        }finally{player.teleport(world,original.x,original.y,original.z,yaw,pitch);}
    }

    static void rejectVisitor(net.minecraft.server.network.ServerPlayerEntity visitor){
        var world=visitor.getServerWorld();
        var giver=claimedArchitect(world);
        var entry=com.example.mcatowns.town.SpecialistInvitations.get(world).find(giver.getUuid());
        var original=visitor.getPos();
        float yaw=visitor.getYaw(),pitch=visitor.getPitch();
        try{
            visitor.teleport(world,giver.getX()+1,giver.getY(),giver.getZ(),yaw,pitch);
            require(entry!=null&&!entry.owner().equals(visitor.getUuid()),"Visitor invitation fixture missing");
            require(!com.example.mcatowns.integration.QuestIntegration.introductionsComplete(visitor,giver.getUuid()),"Another player inherited native claim");
            require(!com.example.mcatowns.town.SpecialistInvitationService.invite(visitor,giver),"Visitor stole invitation");
            require(entry.equals(com.example.mcatowns.town.SpecialistInvitations.get(world).find(giver.getUuid())),"Visitor altered invitation");
            System.out.println("TOWN_SPECIALIST_INVITATION_VISITOR_OK");
        }finally{visitor.teleport(world,original.x,original.y,original.z,yaw,pitch);}
    }

    private static VillagerEntity claimedArchitect(ServerWorld world){
        return world.getEntitiesByClass(VillagerEntity.class,new Box(PARK).expand(16),e->e.getCommandTags().contains(TAG))
                .stream().filter(e->{var d=SpecialistCandidate.get(e);return d!=null&&d.choice()!=null&&d.claimant()!=null
                        &&d.choice().role()==com.example.mcatowns.town.SpecialistType.ARCHITECT;})
                .findFirst().orElseThrow(()->new IllegalStateException("Parked native claimed architect unavailable"));
    }

    private static void snapshot(Properties target,int index,VillagerEntity villager){
        var origin=SpecialistOrigin.get(villager);
        var decision=SpecialistCandidate.get(villager);
        String prefix="state."+index+".";
        target.setProperty(prefix+"type",net.minecraft.registry.Registries.ENTITY_TYPE.getId(villager.getType()).toString());
        target.setProperty(prefix+"origin",origin==null?"":origin.origin().name());
        target.setProperty(prefix+"source",origin==null?"":origin.sourceId().toString());
        target.setProperty(prefix+"structure",origin==null?"":origin.structureId());
        target.setProperty(prefix+"decision",decision==null?"absent":decision.choice()==null?"negative":"selected");
        target.setProperty(prefix+"role",decision==null||decision.choice()==null?"":decision.choice().role().id());
        target.setProperty(prefix+"quest",decision==null||decision.choice()==null?"":decision.choice().questId());
        target.setProperty(prefix+"claimant",decision==null||decision.claimant()==null?"":decision.claimant().toString());
    }

    static void registerVerification(){
        String file=System.getProperty("town.test.specialistRestart");
        if(file==null)return;
        var expected=new Properties();
        try(var input=Files.newInputStream(Path.of(file))){expected.load(input);}
        catch(IOException ex){throw new IllegalStateException("Read native receipt manifest",ex);}
        var ids=new HashSet<UUID>();
        for(int i=0;i<4;i++)require(ids.add(UUID.fromString(expected.getProperty("id."+i))),"Duplicate manifest UUID");
        ServerLifecycleEvents.SERVER_STARTED.register(server->server.getOverworld().getChunk(PARK));
        int[] ticks={0};
        ServerTickEvents.END_SERVER_TICK.register(server->{
            var world=server.getOverworld();
            var entities=world.getEntitiesByClass(VillagerEntity.class,new Box(PARK).expand(16),e->e.getCommandTags().contains(TAG));
            if(entities.size()<4){
                if(++ticks[0]>=200)throw new IllegalStateException("Saved native claim cohort missing: "+entities.size());
                return;
            }
            require(entities.size()==4,"Duplicate native receipt entities");
            var actual=new Properties();
            for(int i=0;i<4;i++){
                var id=UUID.fromString(expected.getProperty("id."+i));
                var villager=entities.stream().filter(e->e.getUuid().equals(id)).findFirst().orElseThrow();
                actual.setProperty("id."+i,id.toString());
                snapshot(actual,i,villager);
            }
            require(expected.equals(actual),"Native claim persistence mismatch: expected="+expected+" actual="+actual);
            var architect=claimedArchitect(world);
            var receipt=SpecialistCandidate.get(architect);
            var invitation=com.example.mcatowns.town.SpecialistInvitations.get(world).find(architect.getUuid());
            require(invitation!=null&&invitation.owner().equals(receipt.claimant())
                    &&invitation.choice().equals(receipt.choice())
                    &&PlayerTownOwner.matches(world,invitation),"Invitation did not survive actual restart");
            System.out.println("TOWN_SPECIALIST_INVITATION_RESTART_OK");
            System.out.println("TOWN_NATIVE_SPECIALIST_WORLD_RESTART_OK roles=3 born=1");
            server.stop(false);
        });
    }
    private static final class PlayerTownOwner{
        static boolean matches(ServerWorld world,com.example.mcatowns.town.SpecialistInvitations.Invitation invitation){
            return com.example.mcatowns.town.PlayerTownRegistry.get(world).getOwnedTown(invitation.owner())
                    .map(t->t.townId().equals(invitation.townId())).orElse(false);
        }
    }
    private static void require(boolean value,String message){if(!value)throw new IllegalStateException(message);}
}
