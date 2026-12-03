package com.example.mcatowns.mixin.compat;

import com.example.mcatowns.integration.TownDecreeService;
import net.minecraft.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Set;

@Pseudo
@Mixin(targets = "io.ejekta.bountiful.content.board.BoardBlockEntity", remap = false)
public abstract class BountifulDecreeAvailabilityMixin {
    @Inject(method = "getBoardDecrees", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void mcatowns$eligibleDecrees(CallbackInfoReturnable<Set<?>> cir) {
        cir.setReturnValue(TownDecreeService.filterBoardDecrees((BlockEntity) (Object) this, cir.getReturnValue()));
    }
}
