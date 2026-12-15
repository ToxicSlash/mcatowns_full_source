package com.example.mcatowns.gametest;

import com.example.mcatowns.config.MCATownsConfig;
import com.example.mcatowns.integration.QuestIntegration;
import com.example.mcatowns.town.SpecialistCandidate;
import com.example.mcatowns.town.SpecialistIntroductionCatalog;
import com.example.mcatowns.town.SpecialistOrigin;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

/** Disposable server-side witness for the pinned native assignment and claim paths.
 * No direct invocation of Towns' hooks, no fabricated quest progress, no production pack activation.
 * The test-only registry snapshot is restored before ordinary town gameplay continues.
 */
final class NativeSpecialistClaimFixture {
    private static final String PREFIX="mcatowns_ci_native_specialist_";
    private record Source(String tag,UUID id,SpecialistIntroductionCatalog.Origin origin,boolean vanillaAccepted){}
    private final ServerWorld world;
    private final BlockPos pos;
    private final List<Source> sources=new ArrayList<>();
    private Object manager,oldRegistry;
    private Field registryField;
    private Method lookup,action,interact;
    private int acceptAction,claimAction;
    private int oldChance,ticks;
    private static UUID sharedGiver;
    private static Object sharedDefinition,sharedProgress;
    private final Set<String> observed=new HashSet<>();
    NativeSpecialistClaimFixture(ServerWorld world,BlockPos pos){this.world=world;this.pos=pos;}
    void start(){
        oldChance=MCATownsConfig.get().specialistChancePercent;
        try{
            var managerType=Class.forName("net.mebahelrpgrquest.quest.QuestManager");
            manager=managerType.getField("INSTANCE").get(null);
            registryField=managerType.getDeclaredField("registry");
            registryField.setAccessible(true);
            oldRegistry=registryField.get(manager);
            var definition=Class.forName("net.mebahelrpgrquest.quest.QuestDefinition");
            var parser=managerType.getMethod("parseQuestForValidation",Identifier.class,com.google.gson.JsonObject.class);
            var insert=managerType.getMethod("putSyncedQuest",definition);
            lookup=managerType.getMethod("getQuest",Identifier.class);
            for(var choice:SpecialistIntroductionCatalog.choices()){
                var id=new Identifier(choice.questId());
                require(lookup.invoke(manager,id)==null,"Expected inactive live catalogue "+id);
                try(var input=SpecialistIntroductionCatalog.class.getClassLoader().getResourceAsStream(SpecialistIntroductionCatalog.RESOURCE_ROOT+id.getPath()+".json")){
                    require(input!=null,"Missing definition "+id);
                    var json=com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(input,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                    insert.invoke(manager,parser.invoke(manager,id,json));
                    require(lookup.invoke(manager,id)!=null,"Native definition not installed for fixture "+id);
                }
            }
            var dialogue=Class.forName("net.mebahelrpgrquest.network.QuestDialogueNetworking");
            action=dialogue.getDeclaredMethod("handleDialogueAction",ServerPlayerEntity.class,UUID.class,Identifier.class,int.class);
            action.setAccessible(true);
            acceptAction=dialogue.getField("ACTION_ACCEPT").getInt(null);
            claimAction=dialogue.getField("ACTION_CLAIM_REWARD").getInt(null);
            var events=Class.forName("net.mebahelrpgrquest.quest.QuestEvents");
            interact=events.getDeclaredMethod("lambda$registerQuestInteraction$1",PlayerEntity.class,World.class,Hand.class,Entity.class,EntityHitResult.class);
            interact.setAccessible(true);
            MCATownsConfig.get().specialistChancePercent=100;
            // One actual natural conversion per role. Fixed UUIDs only choose the
            // deterministic fixture input; role assignment still runs natively.
            int salt=1;
            for(var role:List.of(com.example.mcatowns.town.SpecialistType.ARCHITECT,
                    com.example.mcatowns.town.SpecialistType.BLACKSMITH,com.example.mcatowns.town.SpecialistType.SCHOLAR)){
                UUID id;
                do{id=new UUID(0x4d4341544f574e53L,salt++);}
                while(SpecialistIntroductionCatalog.choose(SpecialistIntroductionCatalog.Origin.WILD,id,100).orElseThrow().role()!=role);
                spawn(id,SpawnReason.NATURAL,SpecialistIntroductionCatalog.Origin.WILD);
            }
            spawn(new UUID(0x4d4341544f574e53L,salt++),SpawnReason.BREEDING,SpecialistIntroductionCatalog.Origin.BORN);
            spawn(new UUID(0x4d4341544f574e53L,salt),SpawnReason.COMMAND,SpecialistIntroductionCatalog.Origin.UNKNOWN);
            spawnChild();
            spawn(new UUID(0x4d4341544f574e53L,salt+1),SpawnReason.NATURAL,SpecialistIntroductionCatalog.Origin.JUVENILE);
        }catch(Exception ex){restore();throw new IllegalStateException("Native specialist fixture setup",ex);}
    }
    private void spawn(UUID id,SpawnReason reason,SpecialistIntroductionCatalog.Origin expected){
        var villager=EntityType.VILLAGER.create(world);
        require(villager!=null,"Source creation");
        villager.setUuid(id);
        int index=sources.size();
        var tag=PREFIX+index;
        var spawn=pos.add(index%3,0,index/3);
        villager.refreshPositionAndAngles(spawn.getX()+.5,spawn.getY(),spawn.getZ()+.5,0,0);
        villager.initialize(world,world.getLocalDifficulty(spawn),reason,null,null);
        villager.setBreedingAge(expected==SpecialistIntroductionCatalog.Origin.JUVENILE?-24000:0);
        villager.setAiDisabled(true);
        villager.setPersistent();
        villager.addCommandTag(tag);
        boolean accepted=world.spawnEntity(villager);
        var evidence=SpecialistOrigin.get(villager);
        require(expected==SpecialistIntroductionCatalog.Origin.UNKNOWN?evidence==null:
                evidence!=null&&expected==evidence.origin()&&id.equals(evidence.sourceId()),"Source origin "+expected+" got "+evidence);
        sources.add(new Source(tag,id,expected,accepted));
        System.out.println("TOWN_NATIVE_SPECIALIST_SOURCE "+tag+" reason="+reason+" expected="+expected+" id="+id+" spawnReturn="+accepted);
        if(expected==SpecialistIntroductionCatalog.Origin.WILD)require(!accepted,"Pinned MCA did not enqueue wild source "+tag);
    }
    /** Real vanilla parent factory, not a synthetic BREEDING initialization. */
    private void spawnChild(){
        var parent=EntityType.VILLAGER.create(world);
        var partner=EntityType.VILLAGER.create(world);
        require(parent!=null&&partner!=null,"Native parent creation");
        var birth=pos.add(2,0,2);
        parent.refreshPositionAndAngles(birth.getX()+.5,birth.getY(),birth.getZ()+.5,0,0);
        partner.refreshPositionAndAngles(birth.getX()+.5,birth.getY(),birth.getZ()+.5,0,0);
        var child=parent.createChild(world,partner);
        require(child!=null,"Native child creation");
        var origin=SpecialistOrigin.get(child);
        require(origin!=null&&origin.origin()==SpecialistIntroductionCatalog.Origin.BORN
                &&child.getUuid().equals(origin.sourceId()),"Native child origin missing "+origin);
        child.setBreedingAge(-24000);
        child.setAiDisabled(true);
        child.setPersistent();
        child.refreshPositionAndAngles(birth.getX()+.5,birth.getY(),birth.getZ()+.5,0,0);
        var tag=PREFIX+sources.size();
        child.addCommandTag(tag);
        var id=child.getUuid();
        boolean accepted=world.spawnEntity(child);
        sources.add(new Source(tag,id,SpecialistIntroductionCatalog.Origin.BORN,accepted));
        parent.discard();
        partner.discard();
        System.out.println("TOWN_NATIVE_PARENT_CHILD_SOURCE "+id+" spawnReturn="+accepted);
    }
    boolean tick(ServerPlayerEntity player){
        var converted=new LinkedHashMap<Source,VillagerEntity>();
        boolean retained=false;
        try{
            ++ticks;
            var missing=new ArrayList<String>();
            for(var source:sources){
                var matches=world.getEntitiesByClass(VillagerEntity.class,new Box(pos).expand(16),e->e.getCommandTags().contains(source.tag()));
                require(matches.size()<=1,"Duplicate source "+source.tag());
                if(matches.isEmpty()){missing.add(source.tag()+":absent");continue;}
                var villager=matches.get(0);
                boolean same=source.id().equals(villager.getUuid());
                boolean mca=Registries.ENTITY_TYPE.getId(villager.getType()).getNamespace().equals("mca");
                // MCA's allowedSpawnReasons may intentionally leave BREEDING or
                // COMMAND villagers vanilla. Test the actual resulting identity,
                // not a replacement the installed config never requested.
                if(same&&source.vanillaAccepted()&&!mca&&source.origin()!=SpecialistIntroductionCatalog.Origin.WILD){
                    converted.put(source,villager);
                }else if(!same&&mca){
                    converted.put(source,villager);
                }else{
                    missing.add(source.tag()+":id="+villager.getUuid()+",mca="+mca);
                    continue;
                }
                if(observed.add(source.tag()))System.out.println("TOWN_NATIVE_SPECIALIST_RESULT "+source.tag()+" id="+villager.getUuid()+" converted="+!same+" origin="+SpecialistOrigin.get(villager));
            }
            if(!missing.isEmpty()){
                if(ticks>=200)throw new IllegalStateException("Native specialist conversion timeout; missing="+missing+" sources="+sources);
                if(ticks%40==0)System.out.println("TOWN_NATIVE_SPECIALIST_WAIT "+ticks+" missing="+missing);
                return false;
            }
            // Every real conversion has finished. Do not leave the forced
            // fixture selection chance active during the remainder of the suite.
            MCATownsConfig.get().specialistChancePercent=oldChance;
            for(var entry:converted.entrySet()){
                var source=entry.getKey();
                var villager=entry.getValue();
                var evidence=SpecialistOrigin.get(villager);
                var decision=SpecialistCandidate.get(villager);
                Object offered=villager.getClass().getMethod("mebahelrpgrquest$getQuestId").invoke(villager);
                if(source.origin()!=SpecialistIntroductionCatalog.Origin.WILD){
                    require(decision==null,"Excluded source selected "+source);
                    require(offered==null||!SpecialistIntroductionCatalog.contains(offered.toString()),"Reserved quest leaked "+source);
                    require(source.origin()==SpecialistIntroductionCatalog.Origin.UNKNOWN?evidence==null:
                            evidence!=null&&source.origin()==evidence.origin()&&source.id().equals(evidence.sourceId()),"Excluded origin lost "+source);
                    continue;
                }
                require(evidence!=null&&source.id().equals(evidence.sourceId()),"Concurrent conversion mixed sources "+source);
                var expected=SpecialistIntroductionCatalog.choose(source.origin(),source.id(),100).orElseThrow();
                require(decision!=null&&expected.equals(decision.choice())&&decision.claimant()==null,"Native decision missing/mismatched "+source+" "+decision);
                require(new Identifier(expected.questId()).equals(offered),"Native offer overwritten "+offered);
                if(expected.role()==com.example.mcatowns.town.SpecialistType.SCHOLAR){
                    // Exact 2.0.5 config field and getter inspected in the
                    // pinned runner JAR. Only this native claim uses shared mode.
                    try(var mode=new SharedMode()){
                        verifyClaim(player,villager,expected,converted);
                        sharedGiver=villager.getUuid();
                        sharedDefinition=lookup.invoke(manager,new Identifier(expected.questId()));
                        sharedProgress=sharedProgress(player,sharedGiver);
                        require(sharedProgress!=null
                                &&(boolean)sharedProgress.getClass().getMethod("isClaimed").invoke(sharedProgress),
                                "Native claim not stored in shared world progress");
                        require(player.getClass().getMethod("mebahelrpgrquest$getQuestFromGiver",UUID.class)
                                .invoke(player,sharedGiver)==sharedProgress,"Owner did not read actual shared state");
                        System.out.println("TOWN_SPECIALIST_SHARED_OWNER_CLAIM_OK");
                    }
                }else verifyClaim(player,villager,expected,converted);
            }
            var juvenile=converted.entrySet().stream().filter(entry->entry.getKey().origin()==SpecialistIntroductionCatalog.Origin.JUVENILE).findFirst().orElseThrow().getValue();
            var juvenileClone=juvenile.getType().create(world);
            require(juvenileClone instanceof VillagerEntity,"Juvenile NBT clone");
            juvenileClone.readNbt(juvenile.writeNbt(new NbtCompound()));
            ((VillagerEntity)juvenileClone).setBreedingAge(0);
            require(SpecialistOrigin.get(juvenile).equals(SpecialistOrigin.get(juvenileClone))
                    &&SpecialistCandidate.chooseOnce(juvenileClone,100)==null,"Originally juvenile villager became eligible after adulthood");
            juvenileClone.discard();
            System.out.println("TOWN_NATIVE_JUVENILE_EXCLUSION_OK");
            var childEntry=converted.entrySet().stream().filter(entry->entry.getKey().tag().equals(PREFIX+5)).findFirst().orElseThrow();
            var child=childEntry.getValue();
            var childClone=child.getType().create(world);
            require(childClone instanceof VillagerEntity,"Native child NBT clone");
            childClone.readNbt(child.writeNbt(new NbtCompound()));
            ((VillagerEntity)childClone).setBreedingAge(0);
            require(SpecialistOrigin.get(child).equals(SpecialistOrigin.get(childClone))
                    &&SpecialistCandidate.get(childClone)==null,"Born origin lost after NBT reopen/adulthood");
            childClone.discard();
            System.out.println("TOWN_NATIVE_PARENT_CHILD_ORIGIN_OK");
            long convertedControls=converted.entrySet().stream().filter(entry->entry.getKey().origin()!=SpecialistIntroductionCatalog.Origin.WILD&&!entry.getKey().id().equals(entry.getValue().getUuid())).count();
            System.out.println("TOWN_NATIVE_SPECIALIST_ASSIGN_AND_CLAIM_OK roles=3 negative_controls=4 converted_controls="+convertedControls);
            restore();
            SpecialistClaimRestartFixture.retain(world,converted.entrySet().stream()
                    .filter(entry->entry.getKey().origin()==SpecialistIntroductionCatalog.Origin.WILD
                            ||entry.getKey().tag().equals(PREFIX+5))
                    .map(Map.Entry::getValue).toList());
            retained=true;
            return true;
        }catch(Exception ex){restore();throw new IllegalStateException("Native specialist assignment/claim witness",ex);}
        finally{
            if(converted.size()==sources.size())for(var villager:converted.values())
                if(!retained||!villager.getCommandTags().contains(SpecialistClaimRestartFixture.TAG))villager.discard();
        }
    }
    private void verifyClaim(ServerPlayerEntity player,VillagerEntity giver,SpecialistIntroductionCatalog.Choice expected,
                             Map<Source,VillagerEntity> all)throws Exception{
        var id=new Identifier(expected.questId());
        var definition=lookup.invoke(manager,id);
        require(definition!=null,"Missing live definition");
        var saved=new ArrayList<ItemStack>();
        var inventory=player.getInventory();
        for(int i=0;i<inventory.size();i++)saved.add(inventory.getStack(i).copy());
        int selected=inventory.selectedSlot;
        var position=player.getPos();
        float yaw=player.getYaw(),pitch=player.getPitch();
        try{
            inventory.clear();
            player.teleport(world,giver.getX()+1,giver.getY(),giver.getZ(),yaw,pitch);
            action.invoke(null,player,giver.getUuid(),id,claimAction); // native early-claim reject
            require(!QuestIntegration.introductionsComplete(player,giver.getUuid()),"Claim before accept");
            interact.invoke(null,player,world,Hand.MAIN_HAND,giver,new EntityHitResult(giver)); // actual native offer handler
            action.invoke(null,player,giver.getUuid(),id,acceptAction); // native accept action
            var progress=player.getClass().getMethod("mebahelrpgrquest$getQuestFromGiver",UUID.class).invoke(player,giver.getUuid());
            require(progress!=null&&id.equals(progress.getClass().getMethod("getQuestId").invoke(progress)),"Native acceptance failed "+id);
            action.invoke(null,player,giver.getUuid(),id,claimAction);
            require(!QuestIntegration.introductionsComplete(player,giver.getUuid()),"Claim without supplies");
            var items=new LinkedHashMap<Item,Integer>();
            for(var objective:(List<?>)definition.getClass().getMethod("allObjectives").invoke(definition)){
                var cls=objective.getClass();
                if(!(boolean)cls.getMethod("isCollectItemObjective").invoke(objective))continue;
                var item=Registries.ITEM.get((Identifier)cls.getMethod("getItemId").invoke(objective));
                int amount=(int)cls.getMethod("getAmount").invoke(objective);
                items.merge(item,amount,Integer::sum);
            }
            int slot=0;
            for(var item:items.entrySet())inventory.setStack(slot++,new ItemStack(item.getKey(),item.getValue()));
            var wrong=all.values().stream().filter(other->other!=giver).findFirst().orElseThrow();
            action.invoke(null,player,wrong.getUuid(),id,claimAction);
            require(!QuestIntegration.introductionsComplete(player,giver.getUuid()),"Wrong-giver claim");
            interact.invoke(null,player,world,Hand.MAIN_HAND,giver,new EntityHitResult(giver)); // native return recomputes objectives
            require((boolean)progress.getClass().getMethod("isCompleted").invoke(progress),"Native return incomplete "+id);
            require(!(boolean)progress.getClass().getMethod("isClaimed").invoke(progress)&&!QuestIntegration.introductionsComplete(player,giver.getUuid()),"Return alone granted admission");
            action.invoke(null,player,giver.getUuid(),id,claimAction);
            require((boolean)progress.getClass().getMethod("isClaimed").invoke(progress),"Native claim failed "+id);
            require(QuestIntegration.introductionsComplete(player,giver.getUuid()),"Successful native claim receipt absent "+id);
            for(var item:items.keySet())require(com.example.mcatowns.util.InventoryHelper.count(inventory,item)==0,"Native claim did not consume item "+item);
            var receipt=SpecialistCandidate.get(giver);
            require(player.getUuid().equals(receipt.claimant()),"Wrong claimant");
            slot=0;
            for(var item:items.entrySet())inventory.setStack(slot++,new ItemStack(item.getKey(),item.getValue()));
            action.invoke(null,player,giver.getUuid(),id,claimAction);
            for(var item:items.entrySet())require(com.example.mcatowns.util.InventoryHelper.count(inventory,item.getKey())==item.getValue(),"Replay consumed supplies");
            require(receipt.equals(SpecialistCandidate.get(giver)),"Replay changed receipt");
            var clone=giver.getType().create(world);
            require(clone!=null,"Receipt NBT clone");
            clone.readNbt(giver.writeNbt(new NbtCompound()));
            require(receipt.equals(SpecialistCandidate.get(clone)),"Claim receipt lost on NBT reopen");
            clone.discard();
            System.out.println("TOWN_NATIVE_SPECIALIST_CLAIM_OK "+expected.role()+" "+id);
        }finally{
            Class.forName("net.mebahelrpgrquest.network.QuestDialogueNetworking")
                    .getMethod("closeDialogueForEntity",ServerPlayerEntity.class,Entity.class).invoke(null,player,giver);
            inventory.clear();
            for(int i=0;i<saved.size();i++)inventory.setStack(i,saved.get(i));
            inventory.selectedSlot=selected;
            player.teleport(world,position.x,position.y,position.z,yaw,pitch);
        }
    }
    private static final class SharedMode implements AutoCloseable {
        private final Object config;
        private final Field field;
        private final boolean old;
        SharedMode()throws Exception{
            var type=Class.forName("net.mebahelrpgrquest.config.QuestConfig");
            config=type.getField("INSTANCE").get(null);
            field=type.getDeclaredField("shareQuestsBetweenPlayers");
            field.setAccessible(true);
            old=field.getBoolean(config);
            field.setBoolean(config,true);
            if(!(boolean)type.getMethod("areQuestsSharedBetweenPlayers").invoke(config)){
                field.setBoolean(config,old);
                throw new IllegalStateException("Native shared mode did not activate");
            }
        }
        @Override public void close()throws IllegalAccessException{field.setBoolean(config,old);}
    }
    private static Object sharedProgress(ServerPlayerEntity player,UUID giver)throws Exception{
        var type=Class.forName("net.mebahelrpgrquest.quest.QuestSharedState");
        var state=type.getMethod("get",ServerPlayerEntity.class).invoke(null,player);
        return type.getMethod("getQuestFromGiver",UUID.class).invoke(state,giver);
    }

    /** A second actual connected player, not a fabricated player/progress.
     * Re-enter the verified native claim method directly to test provider
     * shared progress independently of Towns' outer dialogue trade guard. */
    static void verifySharedVisitor(ServerPlayerEntity visitor)throws Exception{
        require(sharedGiver!=null&&sharedDefinition!=null&&sharedProgress!=null,"Missing native shared claim witness");
        var world=visitor.getServerWorld();
        require(world.getEntity(sharedGiver) instanceof VillagerEntity,"Shared claimant NPC absent");
        var giver=(VillagerEntity)world.getEntity(sharedGiver);
        var receipt=SpecialistCandidate.get(giver);
        require(receipt!=null&&receipt.claimant()!=null&&!receipt.claimant().equals(visitor.getUuid()),"Shared visitor is claimant");
        var inv=visitor.getInventory();
        var saved=new ArrayList<ItemStack>();
        for(int i=0;i<inv.size();i++)saved.add(inv.getStack(i).copy());
        int selected=inv.selectedSlot;
        var pos=visitor.getPos();
        float yaw=visitor.getYaw(),pitch=visitor.getPitch();
        try(var mode=new SharedMode()){
            visitor.teleport(world,giver.getX()+1,giver.getY(),giver.getZ(),yaw,pitch);
            var nativeProgress=visitor.getClass().getMethod("mebahelrpgrquest$getQuestFromGiver",UUID.class).invoke(visitor,sharedGiver);
            require(nativeProgress==sharedProgress&&sharedProgress(visitor,sharedGiver)==sharedProgress
                    &&(boolean)nativeProgress.getClass().getMethod("isClaimed").invoke(nativeProgress),
                    "Second player did not observe the same claimed shared progress");
            require(!QuestIntegration.introductionsComplete(visitor,sharedGiver),"Shared progress leaked invitation entitlement");
            inv.clear();
            var supplies=new LinkedHashMap<Item,Integer>();
            for(var objective:(List<?>)sharedDefinition.getClass().getMethod("allObjectives").invoke(sharedDefinition)){
                var type=objective.getClass();
                if(!(boolean)type.getMethod("isCollectItemObjective").invoke(objective))continue;
                var item=Registries.ITEM.get((Identifier)type.getMethod("getItemId").invoke(objective));
                supplies.merge(item,(int)type.getMethod("getAmount").invoke(objective),Integer::sum);
            }
            int slot=0;
            for(var entry:supplies.entrySet())inv.setStack(slot++,new ItemStack(entry.getKey(),entry.getValue()));
            var dialogue=Class.forName("net.mebahelrpgrquest.network.QuestDialogueNetworking");
            var claim=dialogue.getDeclaredMethod("handleClaimReward",ServerPlayerEntity.class,
                    net.minecraft.entity.LivingEntity.class,Identifier.class,sharedDefinition.getClass());
            claim.setAccessible(true);
            claim.invoke(null,visitor,giver,new Identifier(receipt.choice().questId()),sharedDefinition);
            for(var entry:supplies.entrySet())require(com.example.mcatowns.util.InventoryHelper.count(inv,entry.getKey())==entry.getValue(),
                    "Shared replay consumed second player's supplies");
            require(receipt.equals(SpecialistCandidate.get(giver))&&!QuestIntegration.introductionsComplete(visitor,sharedGiver),
                    "Shared replay changed claimant");
            require(!com.example.mcatowns.town.SpecialistInvitationService.invite(visitor,giver),"Shared visitor stole invitation");
            System.out.println("TOWN_SPECIALIST_SHARED_VISITOR_DENIED_OK");
        }finally{
            inv.clear();
            for(int i=0;i<saved.size();i++)inv.setStack(i,saved.get(i));
            inv.selectedSlot=selected;
            visitor.teleport(world,pos.x,pos.y,pos.z,yaw,pitch);
        }
    }

    private void restore(){
        MCATownsConfig.get().specialistChancePercent=oldChance;
        if(registryField!=null&&oldRegistry!=null)try{registryField.set(manager,oldRegistry);}
        catch(ReflectiveOperationException e){throw new IllegalStateException("Cannot restore disposable quest registry",e);}
    }
    private static void require(boolean value,String message){if(!value)throw new IllegalStateException(message);}
}
