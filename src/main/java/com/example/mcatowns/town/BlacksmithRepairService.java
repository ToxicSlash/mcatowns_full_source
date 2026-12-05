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
    public record Quote(String itemId,int damage,int cost,boolean eligible) {}
    private static final Quote NONE=new Quote("",0,0,false);

    public static Quote quote(ServerPlayerEntity player,TownSavedData data,UUID id){
        if(data.getSpecialistLevel(id)<1||SpecialistType.fromId(data.getSpecialists().get(id))!=SpecialistType.BLACKSMITH
                ||!data.getTownRank().unlocks(TownRank.HAMLET)
                ||!PlayerTownRegistry.get(player.getServerWorld()).isOwner(data.getTownId(),player))return NONE;
        var stack=player.getMainHandStack();
        if(stack.isEmpty()||stack.getCount()!=1||!stack.isDamageable()||!stack.isDamaged()||stack.getMaxDamage()<=0)return NONE;
        int damage=stack.getDamage();
        if(damage<=0||damage>stack.getMaxDamage())return NONE;
        long full=Math.max(1,MCATownsConfig.get().blacksmithFullRepairCost);
        int cost=(int)Math.max(1,(damage*full+stack.getMaxDamage()-1)/stack.getMaxDamage());
        var work=TownWorkforceSystem.assignedBuilding(data,id);
        var entity=player.getServerWorld().getEntity(id);
        var currency=TownMoney.feeCoin();
        boolean usable=work!=null&&"blacksmith".equals(work.type())
                &&work.status()!=BuildingStatus.NEEDS_INSPECTION&&work.status()!=BuildingStatus.INFRASTRUCTURE_BLOCKED
                &&TownBuildingService.buildingBoundsLoaded(player.getServerWorld(),work)
                &&entity instanceof VillagerEntity villager&&VillagerRecruitmentService.canInteract(player,villager)
                &&(player.getAbilities().creativeMode||currency!=null&&InventoryHelper.count(player.getInventory(),currency)>=cost);
        return new Quote(Registries.ITEM.getId(stack.getItem()).toString(),damage,cost,usable);
    }

    public static void repair(ServerPlayerEntity player,UUID id,String expectedItem,int expectedDamage,int expectedCost){
        var world=player.getServerWorld();
        var town=PlayerTownRegistry.get(world).getOwnedTown(player.getUuid()).orElse(null);
        if(town==null)return;
        var data=TownSavedData.get(world,town.townId());
        var quote=quote(player,data,id);
        if(!quote.eligible()||!quote.itemId().equals(expectedItem)||quote.damage()!=expectedDamage||quote.cost()!=expectedCost){
            player.sendMessage(Text.literal("Repair unavailable or quote changed."),true);
            return;
        }
        if(!player.getAbilities().creativeMode)InventoryHelper.remove(player.getInventory(),TownMoney.feeCoin(),quote.cost());
        player.getMainHandStack().setDamage(0);
        player.getInventory().markDirty();
        player.sendMessage(Text.literal("Equipment repaired."),false);
        if(world.getEntity(id) instanceof VillagerEntity villager)VillagerRecruitmentService.open(player,villager);
    }
}
