package com.example.mcatowns.gametest;

import com.example.mcatowns.config.MCATownsConfig;
import com.example.mcatowns.town.SpecialistOrigin;
import com.example.mcatowns.town.SpecialistIntroductionCatalog;
import net.minecraft.entity.SpawnReason;
import net.minecraft.nbt.NbtCompound;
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
            if(atLoad.size()<32)atLoad.put(entity.getUuid(),"type="+entity.getType()+" tagged="+entity.getCommandTags().contains(TAG)+" origin="+SpecialistOrigin.get(entity)+" "+quest(entity));
        });
    }
    void start(ServerWorld w,BlockPos p) {
        if(!FabricLoader.getInstance().isModLoaded("mebahelrpgrquest"))
            throw new IllegalStateException("Pinned native quest provider absent");
        try{
            var type=Class.forName("net.mebahelrpgrquest.quest.QuestManager");
            var manager=type.getField("INSTANCE").get(null);
            var parser=type.getMethod("parseQuestForValidation",net.minecraft.util.Identifier.class,com.google.gson.JsonObject.class);
            var lookup=type.getMethod("getQuest",net.minecraft.util.Identifier.class);
            for(var choice:SpecialistIntroductionCatalog.choices()){
                var id=new net.minecraft.util.Identifier(choice.questId());
                try(var stream=SpecialistIntroductionCatalog.class.getClassLoader().getResourceAsStream(SpecialistIntroductionCatalog.RESOURCE_ROOT+id.getPath()+".json")){
                    if(stream==null)throw new IllegalStateException("Missing quest "+id);
                    var json=com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                    var definition=parser.invoke(manager,id,json);
                    if(definition==null||!id.equals(definition.getClass().getMethod("id").invoke(definition))||lookup.invoke(manager,id)!=null)
                        throw new IllegalStateException("Quest parser or inactive definition mismatch "+id);
                    System.out.println("TOWN_NATIVE_QUEST_PARSE "+id);
                }catch(java.io.IOException e){throw new IllegalStateException(e);}
            }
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
        villager.initialize(w,w.getLocalDifficulty(p),SpawnReason.NATURAL,null,null);
        source=villager.getUuid();
        var origin=SpecialistOrigin.get(villager);
        if(origin==null||origin.origin()!=SpecialistIntroductionCatalog.Origin.WILD||!source.equals(origin.sourceId()))throw new IllegalStateException("Vanilla natural source not recorded: "+origin);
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
        var origin=SpecialistOrigin.get(converted);
        if(origin==null||origin.origin()!=SpecialistIntroductionCatalog.Origin.WILD||!source.equals(origin.sourceId())||!load.contains("sourceId="+source))throw new IllegalStateException("Origin not transferred before ENTITY_LOAD: "+load+" now="+origin);
        var saved=converted.writeNbt(new NbtCompound());
        var restored=converted.getType().create(w);
        if(restored==null)throw new IllegalStateException("Cannot create NBT roundtrip villager");
        restored.readNbt(saved);
        if(!origin.equals(SpecialistOrigin.get(restored)))throw new IllegalStateException("Origin NBT roundtrip mismatch");
        restored.discard();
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
