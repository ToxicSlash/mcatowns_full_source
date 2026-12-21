package com.example.mcatowns.gametest;

import com.example.mcatowns.town.*;
import com.example.mcatowns.registry.ModBlocks;
import com.example.mcatowns.registry.ModItems;
import com.example.mcatowns.integration.MCAIntegration;
import com.example.mcatowns.util.InventoryHelper;
import net.minecraft.block.*;
import net.minecraft.block.enums.BedPart;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import java.util.*;

/** Earn ranks in the real founded town. Material acquisition and friendship
 * are fixture inputs, not simulated playtime. No direct grants of rank,
 * prosperity, residents, buildings or town tokens. */
final class ProgressionFixture {
    private final BlockPos base,board,home2,home3,office,store;
    private final Map<BlockPos,BlockState> blocks=new LinkedHashMap<>();
    private final List<ItemStack> inventory=new ArrayList<>();
    private final List<BlockPos> registered=new ArrayList<>();
    private final List<VillagerEntity> recruits=new ArrayList<>();
    private net.minecraft.util.math.Vec3d previous;
    private int oldHearts,oldChance,selected;
    private Item coin;
    ProgressionFixture(BlockPos base){
        this.base=base;
        board=base.add(0,0,7);
        home2=base.add(-12,0,-12);
        office=base.add(0,0,-12);
        home3=base.add(12,0,-12);
        store=base.add(12,0,12);
    }
    void prepare(ServerPlayerEntity player,TownSavedData data,Item fee) {
        var world=player.getServerWorld();
        var inv=player.getInventory();
        previous=player.getPos(); selected=inv.selectedSlot; coin=fee;
        for(int i=0;i<inv.size();i++)inventory.add(inv.getStack(i).copy());
        var cfg=com.example.mcatowns.config.MCATownsConfig.get();
        oldHearts=cfg.residentFriendshipHearts;oldChance=cfg.specialistChancePercent;
        cfg.residentFriendshipHearts=0;cfg.specialistChancePercent=0;
        try{
            check(data.getTownRank()==TownRank.UNRANKED&&data.getResidents().isEmpty()
                    &&data.getRegisteredBuildingCount()==3,"Progression requires the fresh earned settlement");
            inv.clear();inv.selectedSlot=0;
            inv.setStack(0,new ItemStack(Registries.ITEM.get(new Identifier("mca","blueprint"))));
            inv.setStack(1,new ItemStack(coin,64));
            var bell=bell(player);
            move(player,bell);
            TownProgressionService.advance(player,bell);
            check(data.getTownRank()==TownRank.UNRANKED,"Premature Camp");
            room(world,home2,true);room(world,office,false);
            put(world,office,ModBlocks.MAYOR_DESK.getDefaultState());
            put(world,board.down(),Blocks.STONE.getDefaultState());
            put(world,board,Registries.BLOCK.get(new Identifier("bountiful","bountyboard")).getDefaultState());
            register(player,data,"residence",home2);
            register(player,data,"civic_office",office);
            register(player,data,"bounty_board",board);
            check(data.getRegisteredBuildingCount()==6,"Camp physical criteria incomplete");
            var campChecklist=TownProgressionService.checklist(data, TownTokenService.count(inv,data));
            check(campChecklist.size()==6 && TownProgressionService.checklistComplete(campChecklist),
                    "Earned Camp checklist incomplete: "+campChecklist);
            move(player,bell);
            TownProgressionService.advance(player,bell);
            check(data.getTownRank()==TownRank.CAMP,"Earned Camp advancement failed: "+TownProgressionService.checklist(data,0));
            room(world,home3,true);room(world,store,false);
            put(world,store,ModBlocks.STOREHOUSE.getDefaultState());
            register(player,data,"residence",home3);
            register(player,data,"storehouse",store);
            check(data.getRegisteredBuildingCount()==8,"Hamlet physical criteria incomplete");
            // POI updates settle in the existing connected phase boundary.
        }catch(RuntimeException e){cleanup(player,data);throw e;}
    }
    void finish(ServerPlayerEntity player,TownSavedData data) throws Exception {
        var world=player.getServerWorld();
        var inv=player.getInventory();
        try{
            check(TownTokenService.count(inv,data)==0&&data.getResidents().isEmpty(),"Progression inputs unexpectedly granted");
            var bell=bell(player);
            move(player,bell);
            TownProgressionService.advance(player,bell);
            check(data.getTownRank()==TownRank.CAMP,"Hamlet allowed before residents");
            var type=Registries.ENTITY_TYPE.get(new Identifier("mca","male_villager"));
            for(int i=0;i<4;i++){
                var e=type.create(world);
                check(e instanceof VillagerEntity,"Native recruit type absent");
                var v=(VillagerEntity)e;
                v.setBreedingAge(0);v.setAiDisabled(true);v.setInvulnerable(true);v.setPersistent();
                v.refreshPositionAndAngles(base.getX()+2.5,base.getY(),base.getZ()+2.5,0,0);
                check(world.spawnEntity(v)&&MCAIntegration.supportsRecruitment(v),"Native recruit spawn failed");
                recruits.add(v);
                player.teleport(world,v.getX(),v.getY(),v.getZ()+1,0,0);
                VillagerRecruitmentService.recruit(player,v.getUuid());
                check(data.getResidents().contains(v.getUuid())&&!data.getSpecialists().containsKey(v.getUuid()),
                        "Native recruitment failed for resident "+i);
            }
            check(data.getResidents().size()==4,"Four real residents required");
            var beds=new HashSet<BlockPos>();
            for(var v:recruits){
                var home=v.getBrain().getOptionalMemory(net.minecraft.entity.ai.brain.MemoryModuleType.HOME).orElseThrow();
                check(beds.add(home.getPos())&&!MCAIntegration.hasAvailableHome(world,home.getPos()),"Duplicate/unreserved bed");
            }
            // Earn prosperity and sufficient tokens via native cash-in, not a
            // direct grant. Retain eight earned tokens outside inventory to
            // test the otherwise-valid foreign-token rejection.
            move(player,board);
            for(int i=0;i<32&&(TownTokenService.count(inv,data)<8||data.getProsperity()<25);i++)
                BountifulRedemptionFixture.earnOne(player,data,board);
            int earned=TownTokenService.count(inv,data);
            check(earned>=8&&TownProgressionService.requirementsMet(data,TownRank.HAMLET),"Earned criteria incomplete");
            var earnedStacks=new LinkedHashMap<Integer,ItemStack>();
            for(int i=0;i<inv.size();i++)if(TownTokenService.matches(inv.getStack(i),data,ModItems.TOWN_TOKEN)){
                earnedStacks.put(i,inv.getStack(i));inv.setStack(i,ItemStack.EMPTY);
            }
            int slot=8;
            while(!inv.getStack(slot).isEmpty()&&slot<35)slot++;
            check(inv.getStack(slot).isEmpty(),"Foreign token test needs a slot");
            var foreign=TownTokenService.create(TownSavedData.create(),ModItems.TOWN_TOKEN,8);
            inv.setStack(slot,foreign);
            move(player,bell);
            TownProgressionService.advance(player,bell);
            check(data.getTownRank()==TownRank.CAMP&&foreign.getCount()==8,"Foreign tokens advanced Hamlet");
            check(!TownProgressionService.checklistComplete(TownProgressionService.checklist(data,TownTokenService.count(inv,data))),
                    "Foreign tokens incorrectly satisfy Hamlet checklist");
            inv.setStack(slot,ItemStack.EMPTY);
            earnedStacks.forEach(inv::setStack);
            check(TownProgressionService.checklistComplete(TownProgressionService.checklist(data,TownTokenService.count(inv,data))),
                    "Earned tokens did not satisfy Hamlet checklist");
            TownProgressionService.advance(player,bell);
            check(data.getTownRank()==TownRank.HAMLET&&TownTokenService.count(inv,data)==earned-8,"Hamlet payment incorrect");
            TownProgressionService.advance(player,bell);
            check(data.getTownRank()==TownRank.HAMLET&&TownTokenService.count(inv,data)==earned-8,"Rank cap/replay failed");
            var loaded=TownSavedData.fromNbt(data.snapshotNbt());
            check(loaded.getTownRank()==TownRank.HAMLET&&loaded.getResidents().size()==4
                    &&loaded.getRegisteredBuildingCount()==8,"Earned progression lost on save");
            System.out.println("TOWN_CONNECTED_EARNED_HAMLET_OK");
        }finally{cleanup(player,data);}
    }
    private void register(ServerPlayerEntity player,TownSavedData data,String type,BlockPos target){
        int count=data.getRegisteredBuildingCount();
        int before=InventoryHelper.count(player.getInventory(),coin);
        move(player,target);
        BlueprintSessionService.setDetected(player,List.of(target),target);
        TownBuildingService.inspect(player,type);
        check(BlueprintSessionService.get(player).inspectionPassed(),"Inspection failed: "+type+" "+target);
        TownBuildingService.register(player,type);
        check(data.getRegisteredBuildingCount()==count+1&&InventoryHelper.count(player.getInventory(),coin)
                ==before-TownBuildingDefinition.get(type).registrationCurrency(),"Registration/payment failed: "+type);
        var b=data.getRegisteredBuildings().stream().filter(x->x.anchor().equals(target)&&x.type().equals(type)).findFirst().orElseThrow();
        registered.add(b.anchor());
    }
    private void room(ServerWorld world,BlockPos center,boolean beds){
        for(var p:BlockPos.iterate(center.add(-3,-1,-3),center.add(3,3,3))){
            var pos=p.toImmutable();
            boolean shell=Math.abs(pos.getX()-center.getX())==3||Math.abs(pos.getZ()-center.getZ())==3
                    ||pos.getY()==center.getY()-1||pos.getY()==center.getY()+3;
            put(world,pos,shell?Blocks.STONE.getDefaultState():Blocks.AIR.getDefaultState());
        }
        var door=Blocks.OAK_DOOR.getDefaultState().with(DoorBlock.FACING,Direction.SOUTH);
        var entrance=center.add(0,0,-3);
        put(world,entrance,door);put(world,entrance.up(),door.with(DoorBlock.HALF,net.minecraft.block.enums.DoubleBlockHalf.UPPER));
        if(beds){
            var bed=Blocks.RED_BED.getDefaultState().with(BedBlock.FACING,Direction.SOUTH);
            for(int x:new int[]{-2,2}){
                var foot=center.add(x,0,-1);
                put(world,foot,bed);put(world,foot.south(),bed.with(BedBlock.PART,BedPart.HEAD));
            }
        }
    }
    private void put(ServerWorld world,BlockPos pos,BlockState state){
        check(world.isChunkLoaded(pos),"Progression fixture chunk not loaded: "+pos);
        blocks.putIfAbsent(pos,world.getBlockState(pos));world.setBlockState(pos,state,3);
    }
    private static BlockPos bell(ServerPlayerEntity p){
        return PlayerTownRegistry.get(p.getServerWorld()).getOwnedTown(p.getUuid()).orElseThrow().anchor();
    }
    private static void move(ServerPlayerEntity p,BlockPos pos){
        p.teleport(p.getServerWorld(),pos.getX()+.5,pos.getY(),pos.getZ()+1.5,0,0);
    }
    private void cleanup(ServerPlayerEntity player,TownSavedData data){
        var world=player.getServerWorld();
        for(var v:recruits){
            var memory=net.minecraft.entity.ai.brain.MemoryModuleType.HOME;
            v.releaseTicketFor(memory);v.getBrain().forget(memory);data.removeResident(v.getUuid());v.discard();
        }
        for(var anchor:registered)data.unregisterBuilding(anchor);
        blocks.forEach((pos,state)->world.setBlockState(pos,state,3));
        var cfg=com.example.mcatowns.config.MCATownsConfig.get();
        cfg.residentFriendshipHearts=oldHearts;cfg.specialistChancePercent=oldChance;
        for(int i=0;i<inventory.size();i++)player.getInventory().setStack(i,inventory.get(i));
        player.getInventory().selectedSlot=selected;
        player.teleport(world,previous.x,previous.y,previous.z,0,0);
        BlueprintSessionService.clear(player.getUuid());
        TownBuildingService.refreshDerivedValues(data);
    }
    private static void check(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
}
