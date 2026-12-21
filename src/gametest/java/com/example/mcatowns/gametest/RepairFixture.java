package com.example.mcatowns.gametest;

import com.example.mcatowns.town.*;
import com.example.mcatowns.util.InventoryHelper;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.text.Text;
import java.util.*;

final class RepairFixture {
    static void verify(ServerPlayerEntity player,TownSavedData data,BlockPos anchor,Item coin){
        var world=player.getServerWorld();
        var inventory=player.getInventory();
        var before=new ArrayList<ItemStack>();
        for(int i=0;i<inventory.size();i++)before.add(inventory.getStack(i).copy());
        var previous=player.getPos();
        int selected=inventory.selectedSlot;
        var building=new RegisteredTownBuilding(UUID.randomUUID(),"blacksmith",1,anchor,anchor,anchor,
                BuildingStatus.UNDERSTAFFED,0,List.of(),0,0);
        var e=Registries.ENTITY_TYPE.get(new Identifier("mca","male_villager")).create(world);
        check(e instanceof VillagerEntity,"Native smith missing");
        var smith=(VillagerEntity)e;
        boolean registered=false,logisticsRegistered=false;
        var supply=anchor.add(4,0,0);
        var logistics=new RegisteredTownBuilding(UUID.randomUUID(),"storehouse",1,supply,supply,supply,
                BuildingStatus.UNDERSTAFFED,0,List.of(),0,0);
        try{
            check(data.getTownRank()==TownRank.HAMLET,"Smith needs earned Hamlet");
            check(data.registerBuilding(building),"Smith fixture workplace registration");
            registered=true;
            TownBuildingService.refreshDerivedValues(data);
            smith.setBreedingAge(0);smith.setAiDisabled(true);smith.setPersistent();
            smith.refreshPositionAndAngles(previous.x+1,previous.y,previous.z,0,0);
            check(world.spawnEntity(smith)&&data.addSpecialist(smith.getUuid(),"blacksmith"),"Smith fixture employment");
            inventory.clear();inventory.selectedSlot=0;
            var sword=new ItemStack(Items.IRON_SWORD);
            sword.setDamage(100);sword.setCustomName(Text.literal("Repair witness"));
            sword.getOrCreateNbt().putString("CIWitness","retained");
            inventory.setStack(0,sword);
            inventory.setStack(1,new ItemStack(coin,16));
            var id=smith.getUuid();
            var unassigned=BlacksmithRepairService.quote(player,data,id);
            check(!unassigned.eligible()&&unassigned.reason().contains("Assign"),"Unassigned smith explanation: "+unassigned);
            check(TownWorkforceSystem.assign(data,id,building.id())==TownWorkforceSystem.AssignmentResult.ASSIGNED,"Smith assignment");
            check(data.getBuildingAt(anchor).status()==BuildingStatus.INFRASTRUCTURE_BLOCKED
                    &&!BlacksmithRepairService.quote(player,data,id).eligible()
                    &&BlacksmithRepairService.quote(player,data,id).reason().contains("infrastructure"),"Smith without logistics offered service");
            check(data.registerBuilding(logistics),"Repair fixture logistics registration");
            logisticsRegistered=true;
            TownBuildingService.refreshDerivedValues(data);
            var quote=BlacksmithRepairService.quote(player,data,id);
            check(quote.eligible()&&quote.cost()>0&&quote.damage()==100,"Smith quote missing: "+quote
                    +" workplace="+data.getBuildingAt(anchor).status());
            int cost=quote.cost();
            inventory.setStack(1,new ItemStack(coin,cost-1));
            check(BlacksmithRepairService.quote(player,data,id).reason().contains("Currency:"),"Missing repair fee explanation");
            BlacksmithRepairService.repair(player,id,quote.itemId(),quote.damage(),cost);
            check(sword.getDamage()==100&&InventoryHelper.count(inventory,coin)==cost-1,"Shortage charged repair");
            inventory.setStack(1,new ItemStack(coin,cost));
            player.teleport(world,previous.x+12,previous.y,previous.z,0,0);
            BlacksmithRepairService.repair(player,id,quote.itemId(),quote.damage(),cost);
            check(sword.getDamage()==100&&InventoryHelper.count(inventory,coin)==cost,"Remote repair");
            player.teleport(world,previous.x,previous.y,previous.z,0,0);
            var assigned=data.getBuildingAt(anchor);
            data.replaceBuilding(assigned.withStatus(BuildingStatus.NEEDS_INSPECTION));
            BlacksmithRepairService.repair(player,id,quote.itemId(),quote.damage(),cost);
            check(sword.getDamage()==100&&InventoryHelper.count(inventory,coin)==cost,"Blocked repair");
            data.replaceBuilding(assigned);
            BlacksmithRepairService.repair(player,id,quote.itemId(),quote.damage()+1,cost);
            check(sword.getDamage()==100&&InventoryHelper.count(inventory,coin)==cost,"Stale quote repaired");
            BlacksmithRepairService.repair(player,id,quote.itemId(),quote.damage(),cost);
            check(sword.getDamage()==0&&InventoryHelper.count(inventory,coin)==0
                    &&"Repair witness".equals(sword.getName().getString())
                    &&"retained".equals(sword.getNbt().getString("CIWitness")),"Repair payment or NBT failed");
            inventory.setStack(1,new ItemStack(coin,cost));
            BlacksmithRepairService.repair(player,id,quote.itemId(),quote.damage(),cost);
            check(InventoryHelper.count(inventory,coin)==cost,"Replay charged repaired item");
            System.out.println("TOWN_CONNECTED_BLACKSMITH_REPAIR_OK");
        } finally {
            data.removeResident(smith.getUuid());smith.discard();
            if(registered)data.unregisterBuilding(anchor);
            if(logisticsRegistered)data.unregisterBuilding(supply);
            for(int i=0;i<before.size();i++)inventory.setStack(i,before.get(i));
            inventory.selectedSlot=selected;
            player.teleport(world,previous.x,previous.y,previous.z,0,0);
            TownBuildingService.refreshDerivedValues(data);
        }
    }
    private static void check(boolean condition,String message){if(!condition)throw new IllegalStateException(message);}
}
