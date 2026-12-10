package com.example.mcatowns.town;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.StructureTags;
import net.minecraft.structure.StructureStart;
import net.minecraft.world.gen.StructureAccessor;
import java.util.UUID;

/** Origin evidence is immutable on the entity, independent of profession,
 * present coordinates and MCA replacement UUID. No world scans. */
public final class SpecialistOrigin {
    private SpecialistOrigin(){}
    private static final String KEY="McatownsOriginV1";
    public record Evidence(SpecialistIntroductionCatalog.Origin origin, UUID sourceId, String structureId){}
    public interface Access {
        Evidence mcatowns$getOrigin();
        void mcatowns$setOrigin(Evidence evidence);
    }
    public record Context(SpecialistIntroductionCatalog.Origin origin,String structureId){}
    private static final ThreadLocal<Context> STRUCTURE=new ThreadLocal<>();
    public static Evidence get(Entity e){return e instanceof Access a?a.mcatowns$getOrigin():null;}
    public static void transfer(Entity target,Evidence evidence){
        if(evidence!=null&&target instanceof Access a&&a.mcatowns$getOrigin()==null)a.mcatowns$setOrigin(evidence);
    }
    public static Context context(StructureStart start,StructureAccessor accessor){
        var registry=accessor.getRegistryManager().get(RegistryKeys.STRUCTURE);
        var key=registry.getKey(start.getStructure()).orElse(null);
        if(key==null)return new Context(SpecialistIntroductionCatalog.Origin.UNKNOWN,"");
        var entry=registry.getEntry(key).orElse(null);
        if(entry==null)return new Context(SpecialistIntroductionCatalog.Origin.UNKNOWN,"");
        var id=key.getValue();
        boolean village=entry.isIn(StructureTags.VILLAGE)
                ||id.getNamespace().equals("minecraft")&&id.getPath().startsWith("village_");
        return new Context(village?SpecialistIntroductionCatalog.Origin.VILLAGE:SpecialistIntroductionCatalog.Origin.WILD,id.toString());
    }
    public static Context enter(Context next){var old=STRUCTURE.get();STRUCTURE.set(next);return old;}
    public static void leave(Context old){if(old==null)STRUCTURE.remove();else STRUCTURE.set(old);}
    private static void captureStructureSpawn(Entity e){
        if(e.getType()!=EntityType.VILLAGER||get(e)!=null)return;
        var context=STRUCTURE.get();
        if(context!=null&&context.origin()!=SpecialistIntroductionCatalog.Origin.UNKNOWN)
            transfer(e,new Evidence(context.origin(),e.getUuid(),context.structureId()));
    }
    /** Final source-age check at vanilla insertion, before MCA can replace it.
     * A non-adult source never becomes WILD later, even after growing up. */
    public static void captureSpawn(Entity e){
        if(e.getType()!=EntityType.VILLAGER)return;
        captureStructureSpawn(e);
        var evidence=get(e);
        if(evidence!=null&&evidence.origin()==SpecialistIntroductionCatalog.Origin.WILD
                &&e instanceof net.minecraft.entity.passive.VillagerEntity villager&&villager.isBaby()
                &&e instanceof Access access)
            access.mcatowns$setOrigin(new Evidence(SpecialistIntroductionCatalog.Origin.JUVENILE,
                    evidence.sourceId(),evidence.structureId()));
    }
    public static void initialize(Entity e,SpawnReason reason){
        if(e.getType()!=EntityType.VILLAGER||get(e)!=null)return;
        if(reason==SpawnReason.BREEDING){
            transfer(e,new Evidence(SpecialistIntroductionCatalog.Origin.BORN,e.getUuid(),""));
            return;
        }
        captureStructureSpawn(e);
        // Native natural spawn is distinct from STRUCTURE; other unclassified
        // sources (including command, legacy load and conversion) stay unknown.
        if(get(e)==null&&STRUCTURE.get()==null&&reason==SpawnReason.NATURAL)
            transfer(e,new Evidence(SpecialistIntroductionCatalog.Origin.WILD,e.getUuid(),""));
    }
    public static void write(NbtCompound nbt,Evidence evidence){
        if(evidence==null){nbt.remove(KEY);return;}
        var data=new NbtCompound();
        data.putString("Origin",evidence.origin().name());
        data.putUuid("Source",evidence.sourceId());
        data.putString("Structure",evidence.structureId());
        nbt.put(KEY,data);
    }
    public static Evidence read(NbtCompound nbt){
        if(!nbt.contains(KEY,net.minecraft.nbt.NbtElement.COMPOUND_TYPE))return null;
        var data=nbt.getCompound(KEY);
        if(!data.containsUuid("Source"))return null;
        try{
            var o=SpecialistIntroductionCatalog.Origin.valueOf(data.getString("Origin"));
            return o==SpecialistIntroductionCatalog.Origin.UNKNOWN?null:new Evidence(o,data.getUuid("Source"),data.getString("Structure"));
        }catch(IllegalArgumentException ex){return null;}
    }
}
