package com.example.mcatowns.town;

import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import java.util.UUID;

/** Entity-owned immutable result, including a durable negative roll. The
 * original source ID seeds the roll; the final villager UUID owns the receipt. */
public final class SpecialistCandidate {
    private SpecialistCandidate(){}
    private static final String KEY="McatownsCandidateV1";
    public record Decision(SpecialistIntroductionCatalog.Choice choice, UUID claimant){}
    public interface Access {
        Decision mcatowns$getDecision();
        void mcatowns$setDecision(Decision value);
    }
    public static Decision get(Entity entity){return entity instanceof Access a?a.mcatowns$getDecision():null;}
    public static Decision chooseOnce(Entity entity,int chance){
        if(!(entity instanceof Access a))return null;
        var origin=SpecialistOrigin.get(entity);
        if(origin==null||origin.origin()!=SpecialistIntroductionCatalog.Origin.WILD)return null;
        var previous=a.mcatowns$getDecision();
        if(previous!=null)return previous;
        var decision=new Decision(SpecialistIntroductionCatalog.choose(origin.origin(),origin.sourceId(),chance).orElse(null),null);
        a.mcatowns$setDecision(decision);
        return decision;
    }
    public static boolean recordClaim(Entity entity,String questId,UUID claimant){
        if(!(entity instanceof Access a)||claimant==null)return false;
        var origin=SpecialistOrigin.get(entity);
        if(origin==null||origin.origin()!=SpecialistIntroductionCatalog.Origin.WILD)return false;
        var current=a.mcatowns$getDecision();
        if(current==null||current.choice()==null||!current.choice().questId().equals(questId)||current.claimant()!=null)return false;
        a.mcatowns$setDecision(new Decision(current.choice(),claimant));
        return true;
    }
    public static void write(NbtCompound nbt,Decision value){
        if(value==null){nbt.remove(KEY);return;}
        var tag=new NbtCompound();
        if(value.choice()!=null){
            tag.putString("Role",value.choice().role().id());
            tag.putString("Quest",value.choice().questId());
            if(value.claimant()!=null)tag.putUuid("Claimant",value.claimant());
        }
        nbt.put(KEY,tag);
    }
    public static Decision read(NbtCompound nbt,SpecialistOrigin.Evidence origin){
        if(origin==null||origin.origin()!=SpecialistIntroductionCatalog.Origin.WILD
                ||!nbt.contains(KEY,NbtElement.COMPOUND_TYPE))return null;
        var tag=nbt.getCompound(KEY);
        var role=SpecialistType.fromId(tag.getString("Role"));
        String quest=tag.getString("Quest");
        for(var choice:SpecialistIntroductionCatalog.choices()){
            if(choice.role()==role&&choice.questId().equals(quest)){
                return new Decision(choice,tag.containsUuid("Claimant")?tag.getUuid("Claimant"):null);
            }
        }
        // Invalid or negative decision is never silently rerolled.
        return new Decision(null,null);
    }
}
