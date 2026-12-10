package com.example.mcatowns.gametest;

import com.example.mcatowns.config.MCATownsConfig;
import com.example.mcatowns.town.SpecialistOrigin;
import com.example.mcatowns.town.SpecialistCandidate;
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
    private NativeSpecialistClaimFixture claimFixture;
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
    void tick(net.minecraft.server.network.ServerPlayerEntity player){
        var w=player.getServerWorld();
        if(world!=w||complete||pos==null)return;
        if(claimFixture!=null){
            if(claimFixture.tick(player)){
                complete=true;
                System.out.println("TOWN_CONNECTED_QUEST_CONTRACT_OK");
            }
            return;
        }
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
        // Catalogue is still inactive in production. Exercise persisted negative
        // and positive decisions on disposable copies, not native quest claims.
        if(SpecialistCandidate.get(converted)!=null)throw new IllegalStateException("Inactive pack created a candidate");
        var negative=SpecialistCandidate.chooseOnce(converted,0);
        if(negative==null||negative.choice()!=null||SpecialistCandidate.chooseOnce(converted,100)!=negative)
            throw new IllegalStateException("Negative roll changed after config change");
        var saved=converted.writeNbt(new NbtCompound());
        var restored=converted.getType().create(w);
        if(restored==null)throw new IllegalStateException("Cannot create NBT roundtrip villager");
        restored.readNbt(saved);
        if(!origin.equals(SpecialistOrigin.get(restored)))throw new IllegalStateException("Origin NBT roundtrip mismatch");
        if(!negative.equals(SpecialistCandidate.get(restored))||!negative.equals(SpecialistCandidate.chooseOnce(restored,100)))
            throw new IllegalStateException("Negative roll lost on reload");
        restored.discard();
        System.out.println("TOWN_CONVERSION_OBSERVED source="+source+" result="+converted.getUuid()+" load={"+load+"} after={"+quest(converted)+"}");
        converted.discard();
        MCATownsConfig.get().specialistChancePercent=oldChance;
        atLoad.clear();
        System.out.println("TOWN_CONNECTED_ORIGIN_TRANSFER_OK");
        validateQuestDefinitions();
        claimFixture=new NativeSpecialistClaimFixture(w,pos);
        claimFixture.start();
    }
    private static void validateQuestDefinitions(){
        try{
            var type=Class.forName("net.mebahelrpgrquest.quest.QuestManager");
            var manager=type.getField("INSTANCE").get(null);
            var parser=type.getMethod("parseQuestForValidation",net.minecraft.util.Identifier.class,com.google.gson.JsonObject.class);
            var lookup=type.getMethod("getQuest",net.minecraft.util.Identifier.class);
            var constructor=type.getDeclaredConstructor();
            constructor.setAccessible(true);
            var isolated=constructor.newInstance(); // test only: never mutate the live singleton
            var definitionType=Class.forName("net.mebahelrpgrquest.quest.QuestDefinition");
            var insert=type.getMethod("putSyncedQuest",definitionType);
            var random=type.getMethod("getRandomQuest",net.minecraft.util.math.random.Random.class);
            var ordinaryId=new net.minecraft.util.Identifier("mcatowns","ci_ordinary_control");
            Object ordinary=null;
            for(var choice:SpecialistIntroductionCatalog.choices()){
                var id=new net.minecraft.util.Identifier(choice.questId());
                try(var stream=SpecialistIntroductionCatalog.class.getClassLoader().getResourceAsStream(SpecialistIntroductionCatalog.RESOURCE_ROOT+id.getPath()+".json")){
                    if(stream==null)throw new IllegalStateException("Missing quest "+id);
                    var json=com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                    var definition=parser.invoke(manager,id,json);
                    if(definition==null||!id.equals(definition.getClass().getMethod("id").invoke(definition))||lookup.invoke(manager,id)!=null)
                        throw new IllegalStateException("Quest parser or inactive definition mismatch "+id);
                    var objectives=(java.util.List<?>)definition.getClass().getMethod("allObjectives").invoke(definition);
                    var expected=json.getAsJsonArray("goals");
                    if(objectives.size()!=expected.size())throw new IllegalStateException("Dropped/extra goal "+id);
                    var byId=new java.util.HashMap<String,Object>();
                    for(var objective:objectives){
                        var oc=objective.getClass();
                        if(byId.put((String)oc.getMethod("getId").invoke(objective),objective)!=null)
                            throw new IllegalStateException("Duplicate parsed goal "+id);
                    }
                    for(var element:expected){
                        var goal=element.getAsJsonObject();
                        var objective=byId.get(goal.get("id").getAsString());
                        if(objective==null)throw new IllegalStateException("Missing parsed goal "+id+" "+goal);
                        var oc=objective.getClass();
                        if(!(boolean)oc.getMethod("isMandatory").invoke(objective)
                                ||(int)oc.getMethod("getAmount").invoke(objective)!=goal.get("amount").getAsInt())
                            throw new IllegalStateException("Goal count or mandatory mismatch "+id+" "+goal);
                        if(goal.has("collect")){
                            var item=new net.minecraft.util.Identifier(goal.get("collect").getAsString());
                            if(!(boolean)oc.getMethod("isCollectItemObjective").invoke(objective)
                                    ||!item.equals(oc.getMethod("getItemId").invoke(objective))
                                    ||!net.minecraft.registry.Registries.ITEM.containsId(item))
                                throw new IllegalStateException("Goal item/type mismatch "+id+" "+goal);
                        }else if(!(boolean)oc.getMethod("isReturnToQuestGiverObjective").invoke(objective)){
                            throw new IllegalStateException("Missing same-giver return "+id);
                        }
                    }
                    var dc=definition.getClass();
                    if((boolean)dc.getMethod("recruitCompanion").invoke(definition)
                            ||(boolean)dc.getMethod("hasThreatTarget").invoke(definition)
                            ||(boolean)dc.getMethod("hasNextQuest").invoke(definition))
                        throw new IllegalStateException("Unexpected quest side effect "+id);
                    insert.invoke(isolated,definition);
                    if(lookup.invoke(isolated,id)!=definition)throw new IllegalStateException("Explicit specialist lookup lost "+id);
                    if(ordinary==null)ordinary=parser.invoke(isolated,ordinaryId,json);
                    System.out.println("TOWN_NATIVE_QUEST_PARSE "+id+" goals="+objectives.size());
                }catch(java.io.IOException e){throw new IllegalStateException(e);}
            }
            var rng=net.minecraft.util.math.random.Random.create(227L);
            if(((Optional<?>)random.invoke(isolated,rng)).isPresent())throw new IllegalStateException("Specialist-only registry leaked ordinary random assignment");
            insert.invoke(isolated,ordinary);
            // Deterministically enumerate all possible random indices via an observing RNG proxy.
            final int[] calls={0};
            var single=(net.minecraft.util.math.random.Random)java.lang.reflect.Proxy.newProxyInstance(
                    net.minecraft.util.math.random.Random.class.getClassLoader(),new Class<?>[]{net.minecraft.util.math.random.Random.class},
                    (proxy,method,args)->{
                        if(args==null||args.length!=1||!(args[0] instanceof Integer bound)||method.getReturnType()!=int.class||bound!=1)
                            throw new IllegalStateException("Expected exactly one ordinary pool entry: "+method+" "+java.util.Arrays.toString(args));
                        calls[0]++;return 0;
                    });
            var result=(Optional<?>)random.invoke(isolated,single);
            if(result.orElse(null)!=ordinary||calls[0]!=1)throw new IllegalStateException("Ordinary control lost or wrong random call count");
            if(lookup.invoke(manager,ordinaryId)!=null)throw new IllegalStateException("Isolated probe leaked into singleton");
            System.out.println("TOWN_NATIVE_QUEST_POOL_ISOLATION_OK");
            for(var method:type.getDeclaredMethods())
                if(method.getName().equals("parseQuestForValidation")||method.getName().equals("getRandomQuest"))
                    System.out.println("TOWN_NATIVE_QUEST_METHOD "+method.toGenericString());
        }catch(ReflectiveOperationException e){throw new IllegalStateException("Native quest manager contract unavailable",e);}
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
    boolean isComplete(){return complete;}
    void requireComplete(){if(!complete)throw new IllegalStateException("Incomplete native quest conversion contract");}
}
