package com.example.mcatowns.mixin;

import com.example.mcatowns.town.SpecialistOrigin;
import net.minecraft.entity.Entity;
import net.minecraft.world.ChunkRegion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=ChunkRegion.class,priority=1200)
abstract class ChunkRegionOriginMixin {
    @Inject(method="spawnEntity",at=@At("HEAD"))
    private void mcatowns$origin(Entity entity,CallbackInfoReturnable<Boolean> cir){SpecialistOrigin.captureStructureSpawn(entity);}
}
