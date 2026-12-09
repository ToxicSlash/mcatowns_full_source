package com.example.mcatowns.mixin.compat;

import com.example.mcatowns.integration.QuestIntegration;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pinned native ENTITY_LOAD callback, before quest/rumor/none selection. */
@Pseudo
@Mixin(targets="net.mebahelrpgrquest.quest.QuestEvents",remap=false)
abstract class MebahelSpecialistAssignmentMixin {
    @Inject(method="lambda$registerVillagerQuestRoll$0",at=@At("HEAD"),require=0,remap=false)
    private static void mcatowns$beforeAssignment(Entity entity,ServerWorld world,CallbackInfo ci){
        QuestIntegration.beforeNativeAssignment(entity,world);
    }
}
