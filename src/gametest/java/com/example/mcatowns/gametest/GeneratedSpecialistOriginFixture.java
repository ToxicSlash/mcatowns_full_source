package com.example.mcatowns.gametest;

import com.example.mcatowns.town.SpecialistCandidate;
import com.example.mcatowns.town.SpecialistIntroductionCatalog;
import com.example.mcatowns.integration.SpecialistQuestPool;
import com.example.mcatowns.town.SpecialistIntroductionCatalog.Origin;
import com.example.mcatowns.town.SpecialistOrigin;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.structure.Structure;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Bounded natural worldgen witness: village versus a non-village structure
 * with an adult vanilla prisoner (igloo basement). No direct origin hooks.
 * Only the isolated background server runs this probe.
 */
final class GeneratedSpecialistOriginFixture {
    private final List<ChunkPos> tickets=new ArrayList<>();
    private final Set<ChunkPos> visited=new HashSet<>();
    private int attempt,wait;
    private boolean village=true,done;
    private Box bounds;
    private String structureId;
    static void register(){
        if(Boolean.getBoolean("town.test.generatedOrigin"))
            ServerTickEvents.END_SERVER_TICK.register(new GeneratedSpecialistOriginFixture()::tick);
    }
    private void tick(MinecraftServer server){
        if(done)return;
        var world=server.getOverworld();
        if(bounds==null){
            require(!SpecialistQuestPool.supported(), "Expected provider-absent background fixture");
            world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false,server);
            if(!prepare(world))return;
        }
        if(++wait<100)return;
        var villagers=world.getEntitiesByClass(VillagerEntity.class,bounds,e->true);
        var seen=new HashSet<java.util.UUID>();
        int adults=0,vanilla=0,mca=0;
        for(var villager:villagers){
            var origin=SpecialistOrigin.get(villager);
            require(origin!=null&&structureId.equals(origin.structureId()),
                    "Missing/wrong generated origin: "+structureId+" "+villager.getUuid()+" "+origin);
            require(seen.add(origin.sourceId()),"Duplicate generated source "+origin);
            var expected=village?Origin.VILLAGE:Origin.WILD;
            require(origin.origin()==expected||!village&&origin.origin()==Origin.JUVENILE,
                    "Wrong generated origin "+origin);
            require(SpecialistCandidate.get(villager)==null,"Inactive/absent provider created candidate");
            if(village)require(SpecialistCandidate.chooseOnce(villager,100)==null,"Generated village resident eligible");
            if(!villager.isBaby()&&origin.origin()==expected){
                require(SpecialistIntroductionCatalog.choose(origin.origin(),origin.sourceId(),100).isPresent()!=village,
                        "Generated adult eligibility mismatch "+origin);
                adults++;
            }
            var type=Registries.ENTITY_TYPE.getId(villager.getType());
            if(type.getNamespace().equals("minecraft"))vanilla++;
            else if(type.getNamespace().equals("mca"))mca++;
        }
        System.out.println("TOWN_GENERATED_ORIGIN_OBSERVED structure="+structureId+" villagers="+villagers.size()
                +" adults="+adults+" vanilla="+vanilla+" mca="+mca);
        release(world);
        if(adults>0){
            System.out.println(village?"TOWN_GENERATED_VILLAGE_ORIGIN_OK":"TOWN_GENERATED_IGLOO_ORIGIN_OK");
            if(!village){done=true;server.stop(false);return;}
            village=false;
            attempt=0;
            visited.clear();
        }
        // Empty village (abandoned) or igloo without a basement is not proof.
        // Move on to the next distinct native structure, up to a fixed budget.
    }
    private boolean prepare(ServerWorld world){
        require(attempt<(village?6:12),"No occupied "+(village?"village":"igloo")+" within bounded search");
        var registry=world.getRegistryManager().get(RegistryKeys.STRUCTURE);
        var key=RegistryKey.of(RegistryKeys.STRUCTURE,new Identifier(village?"minecraft:village_snowy":"minecraft:igloo"));
        var entry=registry.getEntry(key).orElseThrow();
        var center=new BlockPos(1024+attempt*2048,0,village?1024:-1024);
        attempt++;
        var generator=world.getChunkManager().getChunkGenerator();
        var found=generator.locateStructure(world,RegistryEntryList.<Structure>of(List.of(entry)),center,32,false);
        if(found==null){System.out.println("TOWN_GENERATED_ORIGIN_SEARCH_MISS "+key+" "+center);return false;}
        var pos=new ChunkPos(found.getFirst());
        if(!visited.add(pos))return false;
        var start=world.getChunk(pos.x,pos.z).getStructureStart(entry.value());
        require(start!=null&&start.hasChildren(),"Located structure missing generated start "+key+" "+pos);
        var box=start.getBoundingBox();
        int pieces=start.getChildren().size();
        // An igloo without a basement cannot supply a prisoner. Avoid
        // force-loading its surrounding chunks or treating it as a sample.
        if(!village&&pieces<=1){
            System.out.println("TOWN_GENERATED_IGLOO_NO_BASEMENT "+pos+" pieces="+pieces);
            return false;
        }
        int minX=(box.getMinX()>>4)-1,maxX=(box.getMaxX()>>4)+1;
        int minZ=(box.getMinZ()>>4)-1,maxZ=(box.getMaxZ()>>4)+1;
        require((maxX-minX+1)*(maxZ-minZ+1)<=196,"Structure fixture exceeds bounded chunk budget");
        for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++){
            world.setChunkForced(x,z,true);
            tickets.add(new ChunkPos(x,z));
        }
        // Igloo templates are vertically aligned to the surface during
        // placement; the start's cached box need not describe final entity Y.
        // Restrict the witness horizontally, but sample the full column.
        bounds=new Box(box.getMinX()-4,village?box.getMinY()-4:world.getBottomY(),box.getMinZ()-4,
                box.getMaxX()+5,village?box.getMaxY()+5:world.getTopY(),box.getMaxZ()+5);
        structureId=key.getValue().toString();
        wait=0;
        System.out.println("TOWN_GENERATED_ORIGIN_SEARCH "+structureId+" "+pos+" pieces="+pieces
                +" nominalBox="+box+" sampleBox="+bounds+" chunks="+tickets.size());
        return true;
    }
    private void release(ServerWorld world){
        for(var chunk:tickets)world.setChunkForced(chunk.x,chunk.z,false);
        tickets.clear();bounds=null;
    }
    private static void require(boolean value,String message){if(!value)throw new IllegalStateException(message);}
}
