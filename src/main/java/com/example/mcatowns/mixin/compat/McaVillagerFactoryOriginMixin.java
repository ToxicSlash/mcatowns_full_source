package com.example.mcatowns.mixin.compat;

import com.example.mcatowns.town.SpecialistOrigin;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Exact installed Fabric MCA 7.6.26 factory seam. A fresh factory carries
 * one source's evidence, consumed before the replacement is added. */
@Pseudo
@Mixin(targets="fabric.net.mca.entity.VillagerFactory",remap=false)
abstract class McaVillagerFactoryOriginMixin {
    @Unique private SpecialistOrigin.Evidence mcatowns$source;
    @Inject(method={"withPosition(Lnet/minecraft/class_1297;)Lfabric/net/mca/entity/VillagerFactory;","withPosition(Lnet/minecraft/entity/Entity;)Lfabric/net/mca/entity/VillagerFactory;"},at=@At("HEAD"),require=0,remap=false)
    private void mcatowns$capture(Entity entity,CallbackInfoReturnable<Object> cir){
        mcatowns$source=entity.getType()==EntityType.VILLAGER?SpecialistOrigin.get(entity):null;
    }
    @Inject(method="build",at=@At("RETURN"),require=0,remap=false)
    private void mcatowns$beforeSpawn(CallbackInfoReturnable<Object> cir){
        var source=mcatowns$source;
        mcatowns$source=null;
        if(cir.getReturnValue() instanceof Entity entity)SpecialistOrigin.transfer(entity,source);
    }
}
