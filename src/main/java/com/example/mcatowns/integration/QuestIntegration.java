package com.example.mcatowns.integration;

import com.example.mcatowns.MCATowns;
import com.example.mcatowns.config.MCATownsConfig;
import com.example.mcatowns.town.SpecialistCandidate;
import com.example.mcatowns.town.SpecialistIntroductionCatalog;
import com.example.mcatowns.town.SpecialistOrigin;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;

import java.lang.reflect.Method;
import java.util.UUID;

/** Optional, exact provider contract. No global trait/shared progress grants admission. */
public final class QuestIntegration {
    private QuestIntegration() {}
    private static boolean warned;
    public static void registerCatalogue(){
        if(!SpecialistQuestPool.supported())return;
        var container=net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(MCATowns.MOD_ID).orElseThrow();
        if(!net.fabricmc.fabric.api.resource.ResourceManagerHelper.registerBuiltinResourcePack(
                new Identifier(MCATowns.MOD_ID,"specialist_introductions"),container,
                net.fabricmc.fabric.api.resource.ResourcePackActivationType.ALWAYS_ENABLED))
            MCATowns.LOGGER.warn("Specialist introductions resource pack unavailable; native assignment remains fail-closed");
    }
    private record Provider(Object manager,Method hasQuest,Method getQuestId,Method hasRumor,
                            Method rollDone,Method setId,Method setClaimed,Method setRollDone){}
    private static final class Binding {
        static final Provider VALUE=resolve();
        private static Provider resolve(){
            if(!SpecialistQuestPool.supported())return null;
            try{
                var manager=Class.forName("net.mebahelrpgrquest.quest.QuestManager");
                var giver=Class.forName("net.mebahelrpgrquest.quest.QuestGiver");
                return new Provider(manager.getField("INSTANCE").get(null),manager.getMethod("hasQuest",Identifier.class),
                    giver.getMethod("mebahelrpgrquest$getQuestId"),giver.getMethod("mebahelrpgrquest$hasRumor"),
                    giver.getMethod("mebahelrpgrquest$isQuestRollDone"),giver.getMethod("mebahelrpgrquest$setQuestId",Identifier.class),
                    giver.getMethod("mebahelrpgrquest$setQuestClaimed",boolean.class),giver.getMethod("mebahelrpgrquest$setQuestRollDone",boolean.class));
            }catch(ReflectiveOperationException|LinkageError ex){warn(ex);return null;}
        }
    }
    private static void warn(Throwable ex){
        if(!warned){warned=true;MCATowns.LOGGER.warn("Specialist introductions unavailable: native quest contract mismatch",ex);}
    }
    /** Called before the native first roll; no dependency on ENTITY_LOAD listener order.
     * A missing or incomplete catalogue must not replace an ordinary native offer or mark a roll.
     */
    public static void beforeNativeAssignment(Entity entity,ServerWorld world){
        if(!(entity instanceof VillagerEntity villager)||villager.isBaby()
                ||!net.minecraft.registry.Registries.ENTITY_TYPE.getId(villager.getType()).getNamespace().equals("mca")
                ||entity.getWorld()!=world||!world.getServer().isOnThread())return;
        var origin=SpecialistOrigin.get(entity);
        if(origin==null||origin.origin()!=SpecialistIntroductionCatalog.Origin.WILD)return;
        var provider=Binding.VALUE;
        if(provider==null)return;
        try{
            if((boolean)provider.rollDone.invoke(entity)||provider.getQuestId.invoke(entity)!=null
                    ||(boolean)provider.hasRumor.invoke(entity))return;
            // Do not activate partial catalogues or reroll based on missing variants.
            for(var choice:SpecialistIntroductionCatalog.choices())
                if(!(boolean)provider.hasQuest.invoke(provider.manager,new Identifier(choice.questId())))return;
            var decision=SpecialistCandidate.chooseOnce(villager,MCATownsConfig.get().specialistChancePercent);
            if(decision==null||decision.choice()==null||decision.claimant()!=null)return;
            var id=new Identifier(decision.choice().questId());
            provider.setId.invoke(entity,id);
            provider.setClaimed.invoke(entity,false);
            provider.setRollDone.invoke(entity,true);
        }catch(ReflectiveOperationException|IllegalArgumentException ex){warn(ex);}
    }
    /** Called only at the native successful claim transition, before giver advancement. */
    public static void recordSuccessfulClaim(ServerPlayerEntity player,Entity giver,Identifier questId){
        if(!SpecialistQuestPool.supported()||questId==null||player.getWorld()!=giver.getWorld()
                ||!player.getServerWorld().getServer().isOnThread()||!giver.isAlive())return;
        SpecialistCandidate.recordClaim(giver,questId.toString(),player.getUuid());
    }
    public static boolean introductionsComplete(ServerPlayerEntity player,UUID villagerId){
        if(!SpecialistQuestPool.supported())return false;
        var entity=player.getServerWorld().getEntity(villagerId);
        var decision=SpecialistCandidate.get(entity);
        return decision!=null&&decision.choice()!=null&&player.getUuid().equals(decision.claimant());
    }
}
