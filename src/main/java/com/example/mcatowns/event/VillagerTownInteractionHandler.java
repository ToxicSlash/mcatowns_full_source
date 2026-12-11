package com.example.mcatowns.event;

import com.example.mcatowns.town.VillagerRecruitmentService;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;

public final class VillagerTownInteractionHandler {
    private VillagerTownInteractionHandler() { }

    public static void register() {
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if(!(entity instanceof VillagerEntity villager))return ActionResult.PASS;
            if(!player.isSneaking()){
                if(!(player instanceof ServerPlayerEntity serverPlayer)
                        ||!com.example.mcatowns.town.SpecialistTradeGuard.blocked(villager))return ActionResult.PASS;
                VillagerRecruitmentService.open(serverPlayer,villager);
                return ActionResult.CONSUME;
            }
            if (world.isClient) return ActionResult.SUCCESS;
            if (player instanceof ServerPlayerEntity serverPlayer) VillagerRecruitmentService.open(serverPlayer, villager);
            return ActionResult.CONSUME;
        });
    }
}
