package com.example.mcatowns.town;

import com.example.mcatowns.registry.ModItems;
import com.example.mcatowns.util.InventoryHelper;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import java.util.UUID;

/** Initial material conversion, not a loot generator or advanced research unlock.
 * Both conversions consume one input; repeat requests must pay again. */
public final class ScholarStudyService {
    private ScholarStudyService(){}
    public record Quote(String inputId,String outputId,int essenceCost,boolean eligible,String reason){}
    private record Plan(Quote quote,ItemStack result,Item essence,int slot){}
    private static final Quote NONE=new Quote("","",0,false,"Hold an ancient or studied item in your main hand.");
    public static Quote quote(ServerPlayerEntity player,TownSavedData data,UUID id){
        var plan=plan(player,data,id);
        return plan==null?NONE:plan.quote();
    }
    private static Plan plan(ServerPlayerEntity player,TownSavedData data,UUID id){
        if(data.getSpecialistLevel(id)<1||SpecialistType.fromId(data.getSpecialists().get(id))!=SpecialistType.SCHOLAR)return null;
        var hand=player.getMainHandStack();
        if(hand.isEmpty())return null;
        Item input=hand.getItem(),output=null;
        int cost=1;
        if(input==ModItems.ANCIENT_MANUSCRIPT)output=ModItems.STUDIED_MANUSCRIPT;
        else if(input==ModItems.ANCIENT_TRINKET)output=ModItems.STUDIED_TRINKET;
        else if(input==ModItems.ANCIENT_ARTIFACT)output=ModItems.STUDIED_ARTIFACT;
        else if(input==ModItems.STUDIED_MANUSCRIPT||input==ModItems.STUDIED_TRINKET||input==ModItems.STUDIED_ARTIFACT){
            output=ModItems.RESEARCH_TOKEN;cost=0;
        }
        if(output==null)return null;
        Item essence=cost==0?null:SpecialistServiceAccess.greatEssence();
        var result=output==ModItems.RESEARCH_TOKEN?TownTokenService.create(data,output,1):new ItemStack(output);
        int slot=destination(player,result);
        boolean validFee=cost==0||essence!=null&&essence!=input&&essence!=output
                &&essence!=ModItems.TOWN_TOKEN&&essence!=ModItems.RESEARCH_TOKEN
                &&InventoryHelper.count(player.getInventory(),essence)>=cost;
        String reason=SpecialistServiceAccess.accessProblem(player,data,id,SpecialistType.SCHOLAR);
        if(reason.isEmpty()&&slot<0)reason="Make room for the resulting item in your inventory.";
        if(reason.isEmpty()&&!validFee){
            if(essence==null||essence==input||essence==output||essence==ModItems.TOWN_TOKEN||essence==ModItems.RESEARCH_TOKEN)
                reason="Configured Great Essence is unavailable or conflicts with the exchange.";
            else reason="Great Essence: "+InventoryHelper.count(player.getInventory(),essence)+"/"+cost+".";
        }
        return new Plan(new Quote(Registries.ITEM.getId(input).toString(),Registries.ITEM.getId(output).toString(),cost,reason.isEmpty(),reason),
                result,essence,slot);
    }
    // A single held material can always be replaced in place. Otherwise reserve
    // an exact compatible stack or empty main-inventory slot before charging.
    private static int destination(ServerPlayerEntity player,ItemStack result){
        var inv=player.getInventory();
        if(player.getMainHandStack().getCount()==1)return inv.selectedSlot;
        for(int i=0;i<inv.main.size();i++){
            var stack=inv.getStack(i);
            if(ItemStack.canCombine(stack,result)&&stack.getCount()<stack.getMaxCount())return i;
        }
        for(int i=0;i<inv.main.size();i++)if(inv.getStack(i).isEmpty())return i;
        return -1;
    }
    public static void study(ServerPlayerEntity player,UUID id,String input,String output,int expectedCost){
        var world=player.getServerWorld();
        var town=PlayerTownRegistry.get(world).getOwnedTown(player.getUuid()).orElse(null);
        if(town==null)return;
        var data=TownSavedData.get(world,town.townId());
        var plan=plan(player,data,id);
        if(plan==null||!plan.quote().eligible()||!plan.quote().inputId().equals(input)
                ||!plan.quote().outputId().equals(output)||plan.quote().essenceCost()!=expectedCost){
            player.sendMessage(Text.literal(plan==null?NONE.reason():plan.quote().eligible()?"Study quote changed.":plan.quote().reason()),true);
            if(world.getEntity(id) instanceof VillagerEntity villager)VillagerRecruitmentService.open(player,villager);
            return;
        }
        // The slot is reserved synchronously. Fee cannot overlap input/output.
        var inv=player.getInventory();
        if(expectedCost>0)InventoryHelper.remove(inv,plan.essence(),expectedCost);
        player.getMainHandStack().decrement(1);
        var existing=inv.getStack(plan.slot());
        if(existing.isEmpty())inv.setStack(plan.slot(),plan.result());
        else existing.increment(1);
        inv.markDirty();
        player.sendMessage(Text.literal("Scholar exchange complete."),false);
        if(world.getEntity(id) instanceof VillagerEntity villager)VillagerRecruitmentService.open(player,villager);
    }
}
