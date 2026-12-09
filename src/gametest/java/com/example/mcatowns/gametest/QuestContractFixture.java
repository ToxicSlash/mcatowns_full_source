package com.example.mcatowns.gametest;

import com.example.mcatowns.config.MCATownsConfig;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import java.util.*;

/** Observation of the real installed conversion seam, not provenance proof.
 * The test-only unique tag is deliberately copied by MCA after entity addition. */
final class QuestContractFixture {
    private static final String TAG="mcatowns_ci_conversion_contract";
    private final Map<UUID,String> atLoad=new HashMap<>();
    private ServerWorld world;
    private BlockPos pos;
    private UUID source;
    private int ticks,oldChance;
    private boolean complete;
    void register(){
        ServerEntityEvents.ENTITY_LOAD.register((entity,w)->{
            if(world!=w||complete||pos==null||!(entity instanceof VillagerEntity)
                    ||entity.getBlockPos().getSquaredDistance(pos)>256)return;
            if(atLoad.size()<32)atLoad.put(entity.getUuid(),"type="+entity.getType()+" tagged="+entity.getCommandTags().contains(TAG)+" "+quest(entity));
        });
    }
    void start(ServerWorld w,BlockPos p) {
        if(!FabricLoader.getInstance().isModLoaded("mebahelrpgrquest"))
            throw new IllegalStateException("Pinned native quest provider absent");
        try{
            var type=Class.forName("net.mebahelrpgrquest.quest.QuestManager");
            for(var method:type.getDeclaredMethods())
                if(method.getName().equals("parseQuestForValidation")||method.getName().equals("getRandomQuest"))
                    System.out.println("TOWN_NATIVE_QUEST_METHOD "+method.toGenericString());
        }catch(ReflectiveOperationException e){throw new IllegalStateException("Native quest manager contract unavailable",e);}
        world=w;pos=p;
        oldChance=MCATownsConfig.get().specialistChancePercent;
        MCATownsConfig.get().specialistChancePercent=0;
        var villager=EntityType.VILLAGER.create(w);
        if(villager==null)throw new IllegalStateException("Vanilla villager unavailable");
        villager.setBreedingAge(0);villager.setAiDisabled(true);villager.setPersistent();
        villager.addCommandTag(TAG);
        villager.refreshPositionAndAngles(p.getX()+.5,p.getY(),p.getZ()+.5,0,0);
        source=villager.getUuid();
        System.out.println("TOWN_CONVERSION_SOURCE "+source+" spawnReturn="+w.spawnEntity(villager));
    }
    void tick(ServerWorld w){
        if(world!=w||complete||pos==null)return;
        if(++ticks>200)throw new IllegalStateException("MCA conversion witness missing: "+atLoad);
        var entities=w.getEntitiesByClass(VillagerEntity.class,new Box(pos).expand(16),e->e.getCommandTags().contains(TAG));
        if(entities.size()>1)throw new IllegalStateException("Duplicate conversion probe identity");
        if(entities.isEmpty())return;
        var converted=entities.get(0);
        if(converted.getUuid().equals(source)||!net.minecraft.registry.Registries.ENTITY_TYPE.getId(converted.getType()).getNamespace().equals("mca"))return;
        String load=atLoad.get(converted.getUuid());
        if(load==null)throw new IllegalStateException("No ENTITY_LOAD observation for converted villager");
        System.out.println("TOWN_CONVERSION_OBSERVED source="+source+" result="+converted.getUuid()+" load={"+load+"} after={"+quest(converted)+"}");
        converted.discard();
        MCATownsConfig.get().specialistChancePercent=oldChance;
        atLoad.clear();complete=true;
        System.out.println("TOWN_CONNECTED_QUEST_CONTRACT_OK");
    }
    private static String quest(net.minecraft.entity.Entity entity){
        // Diagnostic only: enumerate the actual public getter signatures rather
        // than relying on an unverified guessed getter or callback order.
        var info=new StringBuilder();
        for(var m:entity.getClass().getMethods()){
            if(m.getParameterCount()!=0||!m.getName().startsWith("mebahelrpgrquest$"))continue;
            if(!(m.getName().contains("QuestId")||m.getName().contains("RollDone")||m.getName().contains("Claimed")))continue;
            try{info.append(m.getName()).append('=').append(m.invoke(entity)).append(' ');}
            catch(ReflectiveOperationException ex){throw new IllegalStateException("Quest getter invocation",ex);}
        }
        return info.toString();
    }
    void requireComplete(){if(!complete)throw new IllegalStateException("Incomplete native quest conversion contract");}
}
