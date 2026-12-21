package com.example.mcatowns.gametest;

import com.example.mcatowns.town.*;
import com.example.mcatowns.registry.ModItems;
import com.example.mcatowns.util.InventoryHelper;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import java.util.*;

final class ScholarFixture {
    static void verify(ServerPlayerEntity player,TownSavedData data,BlockPos anchor,Item coin){
        var world=player.getServerWorld();
        var inv=player.getInventory();
        var saved=new ArrayList<ItemStack>();
        for(int i=0;i<inv.size();i++)saved.add(inv.getStack(i).copy());
        var previous=player.getPos();
        int selected=inv.selectedSlot;
        var config=com.example.mcatowns.config.MCATownsConfig.get();
        String originalEssence=config.greatEssenceItemId;
        var library=building("scholar",anchor);
        var store=building("storehouse",anchor.add(4,0,0));
        var entity=Registries.ENTITY_TYPE.get(new Identifier("mca","male_villager")).create(world);
        check(entity instanceof VillagerEntity,"Native scholar missing");
        var npc=(VillagerEntity)entity;
        boolean storeRegistered=false,libraryRegistered=false;
        try{
            check(data.registerBuilding(store),"Scholar fixture logistics");
            storeRegistered=true;
            check(data.registerBuilding(library),"Scholar fixture library");
            libraryRegistered=true;
            TownBuildingService.refreshDerivedValues(data);
            npc.setBreedingAge(0);npc.setAiDisabled(true);npc.setPersistent();
            npc.refreshPositionAndAngles(previous.x+1,previous.y,previous.z,0,0);
            check(world.spawnEntity(npc)&&data.addSpecialist(npc.getUuid(),"scholar"),"Scholar fixture employment");
            var id=npc.getUuid();
            inv.clear();inv.selectedSlot=0;
            inv.setStack(0,new ItemStack(ModItems.ANCIENT_MANUSCRIPT));
            inv.setStack(1,new ItemStack(coin,2));
            config.greatEssenceItemId="numismatics:bevel";
            check(!ScholarStudyService.quote(player,data,id).eligible()
                    &&ScholarStudyService.quote(player,data,id).reason().contains("Assign"),"Unassigned scholar explanation");
            check(TownWorkforceSystem.assign(data,id,library.id())==TownWorkforceSystem.AssignmentResult.ASSIGNED,"Scholar assignment");
            var quote=ScholarStudyService.quote(player,data,id);
            check(quote.eligible()&&quote.essenceCost()==1,"Study quote unavailable");
            config.greatEssenceItemId="mcatowns:ci_missing_essence";
            check(ScholarStudyService.quote(player,data,id).reason().contains("Great Essence"),"Missing essence explanation");
            act(player,id,quote);
            check(player.getMainHandStack().isOf(ModItems.ANCIENT_MANUSCRIPT)&&InventoryHelper.count(inv,coin)==2,"Missing provider paid study");
            config.greatEssenceItemId="numismatics:bevel";
            player.teleport(world,previous.x+12,previous.y,previous.z,0,0);
            act(player,id,quote);
            check(player.getMainHandStack().isOf(ModItems.ANCIENT_MANUSCRIPT)&&InventoryHelper.count(inv,coin)==2,"Remote study");
            player.teleport(world,previous.x,previous.y,previous.z,0,0);
            var assigned=data.getBuildingAt(anchor);
            data.replaceBuilding(assigned.withStatus(BuildingStatus.NEEDS_INSPECTION));
            act(player,id,quote);
            check(player.getMainHandStack().isOf(ModItems.ANCIENT_MANUSCRIPT)&&InventoryHelper.count(inv,coin)==2,"Blocked study");
            data.replaceBuilding(assigned);
            act(player,id,quote);
            check(player.getMainHandStack().isOf(ModItems.STUDIED_MANUSCRIPT)&&InventoryHelper.count(inv,coin)==1,"Study did not pay exactly");
            act(player,id,quote);
            check(player.getMainHandStack().isOf(ModItems.STUDIED_MANUSCRIPT)&&InventoryHelper.count(inv,coin)==1,"Stale study converted wrong item");
            for(int i=1;i<inv.main.size();i++)inv.setStack(i,new ItemStack(Items.COBBLESTONE,64));
            inv.setStack(0,new ItemStack(ModItems.STUDIED_MANUSCRIPT,2));
            var exchange=ScholarStudyService.quote(player,data,id);
            check(!exchange.eligible()&&exchange.reason().contains("inventory"),"No output space explanation: "+exchange);
            act(player,id,exchange);
            check(inv.getStack(0).getCount()==2&&TownTokenService.count(inv,data,ModItems.RESEARCH_TOKEN)==0,"Full inventory consumed study");
            inv.setStack(2,ItemStack.EMPTY);
            exchange=ScholarStudyService.quote(player,data,id);
            check(exchange.eligible()&&exchange.essenceCost()==0,"Exchange quote missing");
            act(player,id,exchange);
            check(inv.getStack(0).getCount()==1&&TownTokenService.count(inv,data,ModItems.RESEARCH_TOKEN)==1,"Exchange did not pay exactly");
            check(!TownTokenService.matches(inv.getStack(2),TownSavedData.create(),ModItems.RESEARCH_TOKEN),"Foreign research token accepted");
            act(player,id,exchange);
            check(inv.getStack(0).isOf(ModItems.RESEARCH_TOKEN)&&TownTokenService.count(inv,data,ModItems.RESEARCH_TOKEN)==2,"Single item output not replaced");
            act(player,id,exchange);
            check(TownTokenService.count(inv,data,ModItems.RESEARCH_TOKEN)==2,"Exchange minted free token");
            System.out.println("TOWN_CONNECTED_SCHOLAR_STUDY_OK");
        }finally{
            data.removeResident(npc.getUuid());npc.discard();
            if(libraryRegistered)data.unregisterBuilding(anchor);
            if(storeRegistered)data.unregisterBuilding(store.anchor());
            config.greatEssenceItemId=originalEssence;
            for(int i=0;i<saved.size();i++)inv.setStack(i,saved.get(i));
            inv.selectedSlot=selected;
            player.teleport(world,previous.x,previous.y,previous.z,0,0);
            TownBuildingService.refreshDerivedValues(data);
        }
    }
    private static RegisteredTownBuilding building(String type,BlockPos anchor){
        return new RegisteredTownBuilding(UUID.randomUUID(),type,1,anchor,anchor,anchor,BuildingStatus.UNDERSTAFFED,0,List.of(),0,0);
    }
    private static void act(ServerPlayerEntity p,UUID id,ScholarStudyService.Quote q){
        ScholarStudyService.study(p,id,q.inputId(),q.outputId(),q.essenceCost());
    }
    private static void check(boolean valid,String message){if(!valid)throw new IllegalStateException(message);}
}
