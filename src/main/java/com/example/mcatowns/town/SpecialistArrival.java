package com.example.mcatowns.town;

import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.UUID;

/** An entity-local observation of a confirmed same-UUID arrival. Saved with
 * position, not in a second entity or an independent global file. The queue
 * still owns permission, capacity and expiry. A witness alone grants nothing. */
public record SpecialistArrival(UUID owner,String town,String quest,BlockPos recruitment,
                                Vec3d departure,BlockPos landing,long time) {
    private static final String KEY="McatownsArrivalV1";
    public SpecialistArrival {
        recruitment=recruitment.toImmutable();
        landing=landing.toImmutable();
        if(owner==null||town==null||town.isBlank()||quest==null||quest.isBlank()||time<0
                ||!Double.isFinite(departure.x)||!Double.isFinite(departure.y)||!Double.isFinite(departure.z))
            throw new IllegalArgumentException("Invalid specialist arrival");
    }
    public interface Access {
        SpecialistArrival mcatowns$getArrival();
        void mcatowns$setArrival(SpecialistArrival arrival);
    }
    public static SpecialistArrival get(Entity entity){return entity instanceof Access a?a.mcatowns$getArrival():null;}
    static SpecialistArrival of(SpecialistInvitations.Invitation entry,BlockPos landing,long time){
        return new SpecialistArrival(entry.owner(),entry.townId(),entry.choice().questId(),
                entry.recruitmentPosition(),entry.departure(),landing,time);
    }
    boolean matches(SpecialistInvitations.Invitation entry){
        return owner.equals(entry.owner())&&town.equals(entry.townId())&&quest.equals(entry.choice().questId())
                &&recruitment.equals(entry.recruitmentPosition())&&departure.equals(entry.departure())
                &&(entry.landing()==null||landing.equals(entry.landing()));
    }
    static boolean record(Entity entity,SpecialistArrival arrival){
        if(!(entity instanceof Access a))return false;
        a.mcatowns$setArrival(arrival);
        return true;
    }
    public static void write(NbtCompound nbt,SpecialistArrival value){
        if(value==null){nbt.remove(KEY);return;}
        var tag=new NbtCompound();
        tag.putUuid("Owner",value.owner);
        tag.putString("Town",value.town);
        tag.putString("Quest",value.quest);
        tag.putLong("Recruitment",value.recruitment.asLong());
        tag.putDouble("X",value.departure.x);
        tag.putDouble("Y",value.departure.y);
        tag.putDouble("Z",value.departure.z);
        tag.putLong("Landing",value.landing.asLong());
        tag.putLong("Time",value.time);
        nbt.put(KEY,tag);
    }
    public static SpecialistArrival read(NbtCompound nbt,SpecialistCandidate.Decision decision){
        if(decision==null||decision.choice()==null||decision.claimant()==null
                ||!nbt.contains(KEY,NbtElement.COMPOUND_TYPE))return null;
        var tag=nbt.getCompound(KEY);
        if(!tag.containsUuid("Owner")||!decision.claimant().equals(tag.getUuid("Owner"))
                ||!decision.choice().questId().equals(tag.getString("Quest"))
                ||!tag.contains("Recruitment",NbtElement.LONG_TYPE)||!tag.contains("Landing",NbtElement.LONG_TYPE)
                ||!tag.contains("Time",NbtElement.LONG_TYPE)||!tag.contains("X",NbtElement.DOUBLE_TYPE)
                ||!tag.contains("Y",NbtElement.DOUBLE_TYPE)||!tag.contains("Z",NbtElement.DOUBLE_TYPE))return null;
        try{
            return new SpecialistArrival(tag.getUuid("Owner"),tag.getString("Town"),tag.getString("Quest"),
                    BlockPos.fromLong(tag.getLong("Recruitment")),new Vec3d(tag.getDouble("X"),tag.getDouble("Y"),tag.getDouble("Z")),
                    BlockPos.fromLong(tag.getLong("Landing")),tag.getLong("Time"));
        }catch(IllegalArgumentException ex){return null;}
    }
}
