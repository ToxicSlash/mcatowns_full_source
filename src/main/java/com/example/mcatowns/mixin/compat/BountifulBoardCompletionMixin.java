package com.example.mcatowns.mixin.compat;

import com.example.mcatowns.integration.BountifulIntegration;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bountiful 6.x, 1.20.1: BoardBlock calls this only after successful tryCashIn.
 * Do not hook the objective progress ping or generic entity kills. */
@Pseudo
@Mixin(targets = "io.ejekta.bountiful.content.board.BoardBlockEntity", remap = false)
public abstract class BountifulBoardCompletionMixin {
    @Inject(method = "updateCompletedBounties", at = @At("TAIL"), remap = false, require = 0)
    private void mcatowns$afterNativeBountyRedemption(PlayerEntity player, CallbackInfo ci) {
        if (player instanceof ServerPlayerEntity serverPlayer)
            BountifulIntegration.onRedeemed(serverPlayer, (BlockEntity) (Object) this);
    }
}
