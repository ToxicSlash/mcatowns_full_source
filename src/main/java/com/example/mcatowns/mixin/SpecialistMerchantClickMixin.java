package com.example.mcatowns.mixin;

import com.example.mcatowns.town.SpecialistTradeGuard;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Reject stale merchant clicks before any input, output or shift-click mutation. */
@Mixin(ScreenHandler.class)
abstract class SpecialistMerchantClickMixin {
    @Inject(method="onSlotClick",at=@At("HEAD"),cancellable=true)
    private void mcatowns$guard(int slotIndex,int button,SlotActionType action,PlayerEntity player,CallbackInfo ci){
        if(player instanceof ServerPlayerEntity serverPlayer
                &&(Object)this instanceof MerchantScreenAccessor access
                &&access.mcatowns$getMerchant() instanceof Entity merchant
                &&SpecialistTradeGuard.blocked(merchant)){
            ci.cancel();
            serverPlayer.closeHandledScreen();
        }
    }
}
