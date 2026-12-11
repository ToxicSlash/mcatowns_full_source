package com.example.mcatowns.mixin.compat;

import com.example.mcatowns.town.SpecialistTradeGuard;
import com.example.mcatowns.town.VillagerRecruitmentService;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.UUID;

/** Pinned provider dialogue dispatch. An invited/employed specialist's
 * previous native dialogue is stale, including its Trade action. */
@Pseudo
@Mixin(targets="net.mebahelrpgrquest.network.QuestDialogueNetworking",remap=false)
abstract class MebahelSpecialistTradeMixin {
    @Inject(method="handleDialogueAction",at=@At("HEAD"),cancellable=true,require=0,remap=false)
    private static void mcatowns$guard(ServerPlayerEntity player,UUID id,Identifier quest,int action,CallbackInfo ci){
        if(player.getServerWorld().getEntity(id) instanceof VillagerEntity villager
                &&SpecialistTradeGuard.blocked(villager)){
            ci.cancel();
            VillagerRecruitmentService.open(player,villager);
        }
    }
}
