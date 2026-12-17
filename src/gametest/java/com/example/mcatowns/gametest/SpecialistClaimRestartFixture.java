package com.example.mcatowns.gametest;

import com.example.mcatowns.town.*;
import com.example.mcatowns.integration.MCAIntegration;
import com.example.mcatowns.util.InventoryHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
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
    private static UUID architectId,smithId,scholarId;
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
            if(decision!=null&&decision.choice()!=null){
                if(decision.choice().role()==SpecialistType.ARCHITECT)architectId=villager.getUuid();
                if(decision.choice().role()==SpecialistType.BLACKSMITH)smithId=villager.getUuid();
                if(decision.choice().role()==SpecialistType.SCHOLAR)scholarId=villager.getUuid();
            }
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
            SpecialistDimensionAuthorityFixture.verify(player,giver);
            require(com.example.mcatowns.town.SpecialistInvitationService.invite(player,giver),"Native claim invitation failed");
            var entry=com.example.mcatowns.town.SpecialistInvitations.get(world).find(giver.getUuid());
            require(entry!=null&&entry.owner().equals(player.getUuid())&&entry.townId().equals(town.townId())
                    &&entry.choice().equals(receipt.choice())&&entry.recruitmentPosition().equals(player.getBlockPos()),
                    "Incorrect owner-bound invitation");
            require(!com.example.mcatowns.town.SpecialistInvitationService.invite(player,giver),"Duplicate invitation");
            require(residents.equals(data.getResidents())&&!data.getSpecialists().containsKey(giver.getUuid()),"Invitation added employment");
            for(int i=0;i<items.size();i++)require(net.minecraft.item.ItemStack.areEqual(items.get(i),player.getInventory().getStack(i)),"Invitation charged inventory");
            System.out.println("TOWN_SPECIALIST_INVITATION_OWNER_OK");
            if(SpecialistLifecycleActivation.enabled()){
                require(SpecialistTradeGuard.blocked(giver),"Pending architect not trade-blocked");
                player.teleport(world,entry.departure().x+49,entry.departure().y,entry.departure().z,yaw,pitch);
                require(SpecialistRelocationService.advance(player,giver.getUuid())==SpecialistRelocationService.Result.NOT_DEPARTED,
                        "Specialist relocated before 50 blocks");
                player.teleport(world,entry.departure().x+50,entry.departure().y,entry.departure().z,yaw,pitch);
                var result=SpecialistRelocationService.advance(player,giver.getUuid());
                require(result==SpecialistRelocationService.Result.ARRIVED,"Exact 50-block relocation failed: "+result);
                var arrived=SpecialistInvitations.get(world).find(giver.getUuid());
                require(arrived.phase()==SpecialistInvitations.Phase.ARRIVED&&world.getEntity(giver.getUuid())==giver
                        &&SpecialistArrival.get(giver)!=null&&!data.getResidents().contains(giver.getUuid()),"Arrival identity or state mismatch");
                require(SpecialistRelocationService.advance(player,giver.getUuid())==SpecialistRelocationService.Result.ALREADY_ARRIVED
                        &&arrived.equals(SpecialistInvitations.get(world).find(giver.getUuid())),"Arrival replay reset deadline");
                System.out.println("TOWN_SPECIALIST_TRAVEL_49_50_OK");
            }
        }finally{player.teleport(world,original.x,original.y,original.z,yaw,pitch);}
    }

    static void rejectVisitor(net.minecraft.server.network.ServerPlayerEntity visitor)throws Exception{
        NativeSpecialistClaimFixture.verifySharedVisitor(visitor);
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

    /** Run after earned Hamlet and existing service witnesses. Only registered
     * building metadata is seeded for the smith; actual bed, native claimant,
     * relocation and registration use the production server transaction. */
    static final class SmithRegistration {
        private final ServerPlayerEntity player;
        private final ServerWorld world;
        private final TownSavedData data;
        private final VillagerEntity smith;
        private final RegisteredTownBuilding workplace,supply;
        private final java.util.ArrayList<ItemStack> before=new java.util.ArrayList<>();
        private final net.minecraft.util.math.Vec3d pos;
        private final float yaw,pitch;
        private final int fee,selected;
        private final net.minecraft.item.Item coin;
        SmithRegistration(ServerPlayerEntity player,TownSavedData data,BlockPos base){
            this.player=player;this.world=player.getServerWorld();this.data=data;
            require(world.getEntity(smithId) instanceof VillagerEntity,"Native claimed smith missing");
            smith=(VillagerEntity)world.getEntity(smithId);
            pos=player.getPos();yaw=player.getYaw();pitch=player.getPitch();
            var inventory=player.getInventory();
            selected=inventory.selectedSlot;
            for(int i=0;i<inventory.size();i++)before.add(inventory.getStack(i).copy());
            workplace=RegisteredTownBuilding.legacy("blacksmith",base.add(0,8,-8));
            supply=RegisteredTownBuilding.legacy("storehouse",base.add(4,8,-8));
            fee=com.example.mcatowns.config.MCATownsConfig.get().specialistRecruitmentCost;
            coin=TownMoney.feeCoin();
        }
        void start()throws Exception{
            require(SpecialistLifecycleActivation.enabled()&&!SpecialistTradeGuard.blocked(smith)
                    &&data.getTownRank()==TownRank.HAMLET&&MCAIntegration.supportsRecruitment(smith),"Smith prerequisites");
            // Safe stand at parked giver, preserve actual player inventory.
            var stand=smith.getBlockPos().south(2);
            world.setBlockState(stand.down(),net.minecraft.block.Blocks.STONE.getDefaultState());
            player.teleport(world,stand.getX()+.5,stand.getY(),stand.getZ()+.5,yaw,pitch);
            require(SpecialistInvitationService.canInvite(player,smith),"Claimed smith cannot invite");
            Files.writeString(Path.of(System.getProperty("town.test.connected"),"specialist-npc"),smithId.toString());
            // The connected client must open the screen through actual sneak interaction.
        }
        void afterInvite(){
            var entry=SpecialistInvitations.get(world).find(smithId);
            require(entry!=null&&entry.owner().equals(player.getUuid())&&entry.phase()==SpecialistInvitations.Phase.INVITED,
                    "Real invitation button did not create owner-bound pending state");
            for(int i=0;i<before.size();i++)require(ItemStack.areEqual(before.get(i),player.getInventory().getStack(i)),
                    "Invitation charged inventory");
            require(!data.getResidents().contains(smithId),"Invitation employed smith");
            System.out.println("TOWN_SPECIALIST_INVITE_UI_OK");
            // Player is at a safe nearby stand; move past the accepted threshold.
            player.teleport(world,entry.departure().x+50,entry.departure().y,entry.departure().z,yaw,pitch);
            require(SpecialistRelocationService.advance(player,smithId)==SpecialistRelocationService.Result.ARRIVED,"Smith relocation failed");
            player.teleport(world,smith.getX()+1,smith.getY(),smith.getZ(),yaw,pitch);
            require(data.registerBuilding(workplace)&&data.registerBuilding(supply),"Smith fixture building registration");
            TownBuildingService.refreshDerivedValues(data);
            player.getInventory().clear();
            player.getInventory().setStack(0,new ItemStack(coin,fee));
            // The connected client opens the arrived villager's screen again.
        }
        void afterRegistration(){
            var inventory=player.getInventory();
            var home=data.getSpecialistHome(smithId);
            require(home!=null&&"blacksmith".equals(data.getSpecialists().get(smithId))
                    &&data.getResidents().contains(smithId)&&InventoryHelper.count(inventory,coin)==0
                    &&MCAIntegration.ownsNativeHome(world,smith,home.bed())
                    &&TownWorkforceSystem.assignedBuilding(data,smithId).id().equals(workplace.id())
                    &&SpecialistInvitations.get(world).find(smithId).phase()==SpecialistInvitations.Phase.COMMITTED,
                    "Registration button did not commit exact native home/workplace/fee");
            System.out.println("TOWN_SPECIALIST_REGISTER_UI_OK");
            player.teleport(world,smith.getX()+1,smith.getY(),smith.getZ(),yaw,pitch);
            var sword=new ItemStack(net.minecraft.item.Items.IRON_SWORD);
            sword.setDamage(100);
            inventory.selectedSlot=0;
            inventory.setStack(0,sword);
            // Registration spent the entire recruitment fee. A valid repair price
            // can be quoted before payment, but eligibility includes available funds.
            var unfunded=BlacksmithRepairService.quote(player,data,smithId);
            require(unfunded.cost()>0&&!unfunded.eligible(),
                    "Expected priced but unfunded repair after registration: "+unfunded);
            inventory.setStack(1,new ItemStack(coin,unfunded.cost()));
            var quote=BlacksmithRepairService.quote(player,data,smithId);
            require(quote.eligible()&&quote.cost()==unfunded.cost()
                    &&quote.damage()==100&&quote.itemId().equals(unfunded.itemId()),
                    "Funded employed smith repair unavailable: "+quote
                            +" workplace="+TownWorkforceSystem.assignedBuilding(data,smithId));
            // No direct service call: the client must reopen via ordinary interact
            // and click its exact server-quoted repair button.
        }
        void afterRepair()throws Exception{
            var inventory=player.getInventory();
            try{
                var sword=player.getMainHandStack();
                require(sword.isOf(net.minecraft.item.Items.IRON_SWORD)&&sword.getDamage()==0
                        &&InventoryHelper.count(inventory,coin)==0,"Newly employed smith UI repair/payment failed");
                System.out.println("TOWN_SPECIALIST_EMPLOYED_SERVICE_OK");
                require(SpecialistTradeGuard.blocked(smith),"Employed smith not trade-blocked");
                smith.setCustomer(player);
                require(smith.getCustomer()!=player,"Native customer assignment bypassed guard");
                var dialogue=Class.forName("net.mebahelrpgrquest.network.QuestDialogueNetworking");
                var action=dialogue.getDeclaredMethod("handleDialogueAction",ServerPlayerEntity.class,UUID.class,Identifier.class,int.class);
                action.setAccessible(true);
                action.invoke(null,player,smithId,new Identifier(SpecialistCandidate.get(smith).choice().questId()),
                        dialogue.getField("ACTION_TRADE").getInt(null));
                require(smith.getCustomer()!=player&&!(player.currentScreenHandler instanceof net.minecraft.screen.MerchantScreenHandler),
                        "Stale provider Trade opened merchant");
                System.out.println("TOWN_SPECIALIST_REGISTER_AND_TRADE_OK");
            }finally{
                for(int i=0;i<before.size();i++)inventory.setStack(i,before.get(i));
                inventory.selectedSlot=selected;
                player.teleport(world,pos.x,pos.y,pos.z,yaw,pitch);
            }
        }
    }

    /** Observe real unload, then allow the normal scheduler to restore the
     * existing entity. Test setup moves the invited NPC, not the scheduler. */
    static final class UnloadedTravel {
        private final BlockPos remote=new BlockPos(520,240,520);
        private final net.minecraft.util.math.ChunkPos remoteChunk=new net.minecraft.util.math.ChunkPos(remote);
        private net.minecraft.util.math.Vec3d original;
        private float yaw,pitch;
        private int stage,ticks;
        void start(ServerPlayerEntity player){
            var world=player.getServerWorld();
            original=player.getPos();yaw=player.getYaw();pitch=player.getPitch();
            require(world.getEntity(scholarId) instanceof VillagerEntity,"Claimed scholar absent");
            var scholar=(VillagerEntity)world.getEntity(scholarId);
            var stand=scholar.getBlockPos().south(2);
            world.setBlockState(stand.down(),net.minecraft.block.Blocks.STONE.getDefaultState());
            player.teleport(world,stand.getX()+.5,stand.getY(),stand.getZ()+.5,yaw,pitch);
            require(SpecialistInvitationService.invite(player,scholar),"Scholar invitation failed");
            world.setChunkForced(remoteChunk.x,remoteChunk.z,true);
            world.getChunk(remote);
            scholar.requestTeleport(remote.getX()+.5,remote.getY(),remote.getZ()+.5);
            require(new net.minecraft.util.math.ChunkPos(scholar.getBlockPos()).equals(remoteChunk),"Fixture source move failed");
        }
        boolean tick(ServerPlayerEntity player){
            var world=player.getServerWorld();
            var state=SpecialistInvitations.get(world);
            var entry=state.find(scholarId);
            require(entry!=null,"Unloaded scholar invitation lost");
            ++ticks;
            if(stage==0){
                require(entry.phase()==SpecialistInvitations.Phase.INVITED,"Scholar departed before owner threshold");
                if(ticks<60)return false;
                require(world.getEntity(scholarId)!=null&&new net.minecraft.util.math.ChunkPos(entry.source()).equals(remoteChunk),
                        "Scheduler did not track moved source");
                world.setChunkForced(remoteChunk.x,remoteChunk.z,false);
                stage=1;ticks=0;return false;
            }
            if(stage==1){
                require(entry.phase()==SpecialistInvitations.Phase.INVITED,"Scholar moved before source unloaded");
                if(world.getEntity(scholarId)!=null||world.isChunkLoaded(remote)){
                    require(ticks<500,"Scholar source did not unload");
                    return false;
                }
                require(new net.minecraft.util.math.ChunkPos(entry.source()).equals(remoteChunk),"Unloaded source not persisted");
                System.out.println("TOWN_SPECIALIST_SOURCE_UNLOADED_OK");
                player.teleport(world,original.x,original.y,original.z,yaw,pitch);
                stage=2;ticks=0;return false;
            }
            if(entry.phase()!=SpecialistInvitations.Phase.ARRIVED){
                require(ticks<240,"Scheduler did not relocate unloaded scholar: "+entry.phase());
                return false;
            }
            require(world.getEntity(scholarId) instanceof VillagerEntity,"Relocated original scholar absent");
            var scholar=(VillagerEntity)world.getEntity(scholarId);
            require(SpecialistArrival.get(scholar)!=null&&SpecialistArrival.get(scholar).time()==entry.arrivedAt()
                    &&!new net.minecraft.util.math.ChunkPos(scholar.getBlockPos()).equals(remoteChunk),
                    "Unloaded relocation lost receipt or source identity");
            System.out.println("TOWN_SPECIALIST_UNLOADED_TRAVEL_OK");
            return true;
        }
    }

    private static VillagerEntity claimedArchitect(ServerWorld world){
        if(architectId!=null&&world.getEntity(architectId) instanceof VillagerEntity v)return v;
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
        UUID[] expiredIds=new UUID[2];
        int[] expiryStage={0};
        long[] expiryDeadline={0};
        boolean[] reloaded={false};
        var remote=new BlockPos(520,240,520);
        var remoteChunk=new net.minecraft.util.math.ChunkPos(remote);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity,world)->{
            if(expiryStage[0]==4&&entity.getUuid().equals(expiredIds[1]))reloaded[0]=true;
        });
        ServerTickEvents.END_SERVER_TICK.register(server->{
            var world=server.getOverworld();
            if(expiryStage[0]!=0){
                var state=SpecialistInvitations.get(world);
                ++ticks[0];
                if(expiryStage[0]==1){
                    if(ticks[0]<40)return;
                    world.setChunkForced(remoteChunk.x,remoteChunk.z,false);
                    expiryStage[0]=2;ticks[0]=0;return;
                }
                if(expiryStage[0]==2){
                    if(world.getEntity(expiredIds[1])!=null||world.isChunkLoaded(remote)){
                        require(ticks[0]<500,"Expiry scholar did not unload");return;
                    }
                    require(state.find(expiredIds[1]).phase()==SpecialistInvitations.Phase.ARRIVED,"Premature expiry");
                    server.getSaveProperties().getMainWorldProperties().setTime(expiryDeadline[0]);
                    expiryStage[0]=3;ticks[0]=0;return;
                }
                if(expiryStage[0]==3){
                    require(!world.isChunkLoaded(remote)&&world.getEntity(expiredIds[1])==null,
                            "Expiry loaded remote source");
                    boolean marked=true;
                    for(var id:expiredIds){
                        var entry=state.find(id);
                        marked&=entry!=null&&entry.phase()==SpecialistInvitations.Phase.EXPIRED&&world.getEntity(id)==null;
                    }
                    if(!marked){require(ticks[0]<120,"Expiry did not mark both records");return;}
                    System.out.println("TOWN_SPECIALIST_UNLOADED_EXPIRY_OK");
                    expiryStage[0]=4;ticks[0]=0;
                    // Fixture-only reloading; production must not request it.
                    world.setChunkForced(remoteChunk.x,remoteChunk.z,true);
                    return;
                }
                if(!reloaded[0]||world.getEntity(expiredIds[1])!=null){
                    require(ticks[0]<240,"Expired scholar did not reload and discard");return;
                }
                world.setChunkForced(remoteChunk.x,remoteChunk.z,false);
                for(var id:ids)if(!java.util.Arrays.asList(expiredIds).contains(id))
                    require(world.getEntity(id) instanceof VillagerEntity v&&v.isAlive(),"Expiry removed employed or unrelated villager");
                System.out.println("TOWN_SPECIALIST_EXPIRED_RELOAD_OK");
                System.out.println("TOWN_SPECIALIST_EXPIRY_CLEANUP_OK");
                server.stop(false);
                return;
            }
            var entities=ids.stream().map(world::getEntity).filter(VillagerEntity.class::isInstance)
                    .map(VillagerEntity.class::cast).filter(e->e.getCommandTags().contains(TAG)).toList();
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
            var architect=entities.stream().filter(e->{var d=SpecialistCandidate.get(e);return d!=null&&d.choice()!=null
                    &&d.choice().role()==SpecialistType.ARCHITECT;}).findFirst().orElseThrow();
            var receipt=SpecialistCandidate.get(architect);
            var invitation=com.example.mcatowns.town.SpecialistInvitations.get(world).find(architect.getUuid());
            require(invitation!=null&&invitation.owner().equals(receipt.claimant())
                    &&invitation.choice().equals(receipt.choice())
                    &&PlayerTownOwner.matches(world,invitation),"Invitation did not survive actual restart");
            if(SpecialistLifecycleActivation.enabled()){
                var smith=entities.stream().filter(e->{var d=SpecialistCandidate.get(e);return d!=null&&d.choice()!=null
                        &&d.choice().role()==SpecialistType.BLACKSMITH;}).findFirst().orElseThrow();
                var registered=SpecialistInvitations.get(world).find(smith.getUuid());
                require(registered!=null&&registered.phase()==SpecialistInvitations.Phase.COMMITTED
                        &&SpecialistArrival.get(smith)!=null&&SpecialistArrival.get(smith).time()==registered.arrivedAt(),
                        "Registered specialist lost arrival/terminal state on restart");
                var town=TownSavedData.get(world,registered.townId());
                var home=town.getSpecialistHome(smith.getUuid());
                require(home!=null&&town.getResidents().contains(smith.getUuid())
                        &&"blacksmith".equals(town.getSpecialists().get(smith.getUuid()))
                        &&MCAIntegration.ownsNativeHome(world,smith,home.bed())
                        &&TownWorkforceSystem.assignedBuilding(town,smith.getUuid())!=null
                        &&SpecialistTradeGuard.blocked(smith),"Registered specialist did not survive restart");
                require(invitation.phase()==SpecialistInvitations.Phase.ARRIVED
                        &&SpecialistArrival.get(architect)!=null&&SpecialistArrival.get(architect).time()==invitation.arrivedAt(),
                        "Pending architect lost original arrival deadline");
                var scholar=entities.stream().filter(e->{var d=SpecialistCandidate.get(e);return d!=null&&d.choice()!=null
                        &&d.choice().role()==SpecialistType.SCHOLAR;}).findFirst().orElseThrow();
                var scholarEntry=SpecialistInvitations.get(world).find(scholar.getUuid());
                require(scholarEntry!=null&&scholarEntry.phase()==SpecialistInvitations.Phase.ARRIVED
                        &&SpecialistArrival.get(scholar)!=null&&SpecialistArrival.get(scholar).time()==scholarEntry.arrivedAt(),
                        "Unloaded-source scholar arrival lost on restart");
                expiredIds[0]=architect.getUuid();expiredIds[1]=scholar.getUuid();
                // Disposable restart only: accelerate elapsed game ticks, not
                // day time or the stored deadline, then observe normal scheduler.
                long deadline=Math.max(SpecialistTravelPolicy.deadline(invitation.arrivedAt()),
                        SpecialistTravelPolicy.deadline(scholarEntry.arrivedAt()));
                expiryDeadline[0]=deadline;
                world.setChunkForced(remoteChunk.x,remoteChunk.z,true);
                world.getChunk(remote);
                scholar.requestTeleport(remote.getX()+.5,remote.getY(),remote.getZ()+.5);
                require(new net.minecraft.util.math.ChunkPos(scholar.getBlockPos()).equals(remoteChunk),"Expiry source move failed");
                expiryStage[0]=1;ticks[0]=0;
                System.out.println("TOWN_SPECIALIST_REGISTERED_RESTART_OK");
            }
            System.out.println("TOWN_SPECIALIST_INVITATION_RESTART_OK");
            System.out.println("TOWN_NATIVE_SPECIALIST_WORLD_RESTART_OK roles=3 born=1");
            if(expiryStage[0]==0)server.stop(false);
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
