package com.example.mcatowns.mixin.compat;

import com.example.mcatowns.integration.BountifulIntegration;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Native 1.20.1 BoardBlock override (named dev / intermediary production). */
@Pseudo
@Mixin(targets = "io.ejekta.bountiful.content.board.BoardBlock", remap = false)
public abstract class BountifulBoardUseMixin {
    @Inject(method = {"onUse", "method_9534"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcatowns$checkTownBinding(BlockState state, World world, BlockPos pos, PlayerEntity player,
                                           Hand hand, BlockHitResult hit, CallbackInfoReturnable<ActionResult> cir) {
        if (player instanceof ServerPlayerEntity serverPlayer && !world.isClient && !player.isSneaking()
                && !BountifulIntegration.beginRedemption(serverPlayer, pos, player.getStackInHand(hand)))
            cir.setReturnValue(ActionResult.FAIL);
    }
    @Inject(method = {"onUse", "method_9534"}, at = @At("RETURN"), remap = false, require = 0)
    private void mcatowns$clearTownBinding(BlockState state, World world, BlockPos pos, PlayerEntity player,
                                           Hand hand, BlockHitResult hit, CallbackInfoReturnable<ActionResult> cir) {
        if (!world.isClient) BountifulIntegration.endRedemption();
    }
}
