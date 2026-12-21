package com.example.mcatowns.town;

import com.example.mcatowns.config.MCATownsConfig;
import com.example.mcatowns.util.InventoryHelper;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import java.util.UUID;

/** One synchronous server-owned repair of the carried vanilla-durability
 * stack. No crafting, enchantment changes or custom durability adapters. */
public final class BlacksmithRepairService {
    private BlacksmithRepairService() {}
    public record Quote(String itemId,int damage,int cost,boolean eligible,String reason) {}
    private static Quote unavailable(String reason){return new Quote("",0,0,false,reason);}

    public static Quote quote(ServerPlayerEntity player,TownSavedData data,UUID id){
        if(data.getSpecialistLevel(id)<1||SpecialistType.fromId(data.getSpecialists().get(id))!=SpecialistType.BLACKSMITH
                ||!data.getTownRank().unlocks(TownRank.HAMLET)
                ||!PlayerTownRegistry.get(player.getServerWorld()).isOwner(data.getTownId(),player))
            return unavailable("Requires your employed Blacksmith and Hamlet rank.");
        var stack=player.getMainHandStack();
        if(stack.isEmpty()||stack.getCount()!=1||!stack.isDamageable()||!stack.isDamaged()||stack.getMaxDamage()<=0)
            return unavailable("Hold one damaged repairable item in your main hand.");
        int damage=stack.getDamage();
        if(damage<=0||damage>stack.getMaxDamage())return unavailable("Item durability is invalid.");
        long full=Math.max(1,MCATownsConfig.get().blacksmithFullRepairCost);
        int cost=(int)Math.max(1,(damage*full+stack.getMaxDamage()-1)/stack.getMaxDamage());
        var currency=TownMoney.feeCoin();
        String reason=SpecialistServiceAccess.accessProblem(player,data,id,SpecialistType.BLACKSMITH);
        if(reason.isEmpty()&&!player.getAbilities().creativeMode){
            if(currency==null)reason="Configured currency is unavailable.";
            else if(InventoryHelper.count(player.getInventory(),currency)<cost)
                reason="Currency: "+InventoryHelper.count(player.getInventory(),currency)+"/"+cost+".";
        }
        return new Quote(Registries.ITEM.getId(stack.getItem()).toString(),damage,cost,reason.isEmpty(),reason);
    }

    public static void repair(ServerPlayerEntity player,UUID id,String expectedItem,int expectedDamage,int expectedCost){
        var world=player.getServerWorld();
        var town=PlayerTownRegistry.get(world).getOwnedTown(player.getUuid()).orElse(null);
        if(town==null)return;
        var data=TownSavedData.get(world,town.townId());
        var quote=quote(player,data,id);
        if(!quote.eligible()||!quote.itemId().equals(expectedItem)||quote.damage()!=expectedDamage||quote.cost()!=expectedCost){
            player.sendMessage(Text.literal(quote.eligible()?"Repair quote changed.":quote.reason()),true);
            if(world.getEntity(id) instanceof VillagerEntity villager)VillagerRecruitmentService.open(player,villager);
            return;
        }
        if(!player.getAbilities().creativeMode)InventoryHelper.remove(player.getInventory(),TownMoney.feeCoin(),quote.cost());
        player.getMainHandStack().setDamage(0);
        player.getInventory().markDirty();
        player.sendMessage(Text.literal("Equipment repaired."),false);
        if(world.getEntity(id) instanceof VillagerEntity villager)VillagerRecruitmentService.open(player,villager);
    }
}
