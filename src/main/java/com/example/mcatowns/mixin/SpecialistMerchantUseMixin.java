package com.example.mcatowns.mixin;

import com.example.mcatowns.town.SpecialistTradeGuard;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MerchantEntity.class)
abstract class SpecialistMerchantUseMixin {
    @Inject(method="setCustomer",at=@At("HEAD"),cancellable=true)
    private void mcatowns$customer(PlayerEntity customer,CallbackInfo ci){
        if(customer!=null&&SpecialistTradeGuard.blocked((Entity)(Object)this))ci.cancel();
    }
}
