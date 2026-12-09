package com.example.mcatowns.mixin.compat;

import com.example.mcatowns.integration.QuestIntegration;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 2.0.5 successful claim only: after consume/rewards and completed/claimed
 * sync state, before giver advancement. Never at an unconditional RETURN. */
@Pseudo
@Mixin(targets="net.mebahelrpgrquest.network.QuestDialogueNetworking",remap=false)
abstract class MebahelSpecialistClaimMixin {
    @Inject(method="handleClaimReward",at=@At(value="INVOKE",
        target="Lnet/mebahelrpgrquest/quest/PlayerQuestProgress;setSyncData(IZZZ)V",
        shift=At.Shift.AFTER),require=0,remap=false)
    private static void mcatowns$claim(ServerPlayerEntity player,LivingEntity giver,Identifier id,
            @Coerce Object definition,CallbackInfo ci){
        QuestIntegration.recordSuccessfulClaim(player,giver,id);
    }
}
