package com.example.mcatowns.mixin;

import com.example.mcatowns.town.SpecialistOrigin;
import com.example.mcatowns.town.SpecialistCandidate;
import com.example.mcatowns.town.SpecialistArrival;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=VillagerEntity.class,priority=1100)
abstract class VillagerOriginMixin implements SpecialistOrigin.Access, SpecialistCandidate.Access, SpecialistArrival.Access {
    @Unique private SpecialistOrigin.Evidence mcatowns$origin;
    @Unique private SpecialistCandidate.Decision mcatowns$decision;
    @Unique private SpecialistArrival mcatowns$arrival;
    @Override public SpecialistArrival mcatowns$getArrival(){return mcatowns$arrival;}
    @Override public void mcatowns$setArrival(SpecialistArrival value){mcatowns$arrival=value;}
    @Override public SpecialistCandidate.Decision mcatowns$getDecision(){return mcatowns$decision;}
    @Override public void mcatowns$setDecision(SpecialistCandidate.Decision value){mcatowns$decision=value;}
    @Override public SpecialistOrigin.Evidence mcatowns$getOrigin(){return mcatowns$origin;}
    @Override public void mcatowns$setOrigin(SpecialistOrigin.Evidence value){mcatowns$origin=value;}
    @Inject(method="initialize",at=@At("HEAD"))
    private void mcatowns$initialize(ServerWorldAccess world,LocalDifficulty difficulty,SpawnReason reason,
            EntityData data,NbtCompound nbt,CallbackInfoReturnable<EntityData> cir){
        SpecialistOrigin.initialize((Entity)(Object)this,reason);
    }
    // Native parent creation is authoritative even if a caller skips initialize.
    @Inject(method="createChild(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/PassiveEntity;)Lnet/minecraft/entity/passive/VillagerEntity;",at=@At("RETURN"))
    private void mcatowns$born(ServerWorld world,PassiveEntity partner,CallbackInfoReturnable<VillagerEntity> cir){
        var child=cir.getReturnValue();
        if(child!=null)SpecialistOrigin.initialize(child,SpawnReason.BREEDING);
    }
    @Inject(method="writeCustomDataToNbt",at=@At("RETURN"))
    private void mcatowns$save(NbtCompound nbt,CallbackInfo ci){SpecialistOrigin.write(nbt,mcatowns$origin);SpecialistCandidate.write(nbt,mcatowns$decision);SpecialistArrival.write(nbt,mcatowns$arrival);}
    @Inject(method="readCustomDataFromNbt",at=@At("RETURN"))
    private void mcatowns$load(NbtCompound nbt,CallbackInfo ci){mcatowns$origin=SpecialistOrigin.read(nbt);mcatowns$decision=SpecialistCandidate.read(nbt,mcatowns$origin);mcatowns$arrival=SpecialistArrival.read(nbt,mcatowns$decision);}
}
