package com.example.mcatowns.mixin.compat;

import com.example.mcatowns.integration.BountifulIntegration;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "io.ejekta.bountiful.content.board.BoardBlockEntity", remap = false)
public abstract class BountifulBoardGenerationMixin {
    @Inject(method = "addBounty", at = @At("HEAD"), remap = false, require = 0)
    private void mcatowns$bindGeneratedOffer(int slot, ItemStack stack, CallbackInfo ci) {
        BountifulIntegration.onGenerated((BlockEntity) (Object) this, stack);
    }
}
