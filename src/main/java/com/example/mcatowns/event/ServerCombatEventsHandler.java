package com.example.mcatowns.event;

import com.example.mcatowns.config.MCATownsConfig;
import com.example.mcatowns.integration.GuardVillagersIntegration;
import com.example.mcatowns.integration.MCAIntegration;
import com.example.mcatowns.town.PlayerTownRegistry;
import com.example.mcatowns.town.TownBanditSystem;
import com.example.mcatowns.town.TownBuildingSnapshot;
import com.example.mcatowns.town.TownContext;
import com.example.mcatowns.town.TownDefenseSystem;
import com.example.mcatowns.town.TownGuardRosterSavedData;
import com.example.mcatowns.town.TownManager;
import com.example.mcatowns.town.TownSavedData;
import com.example.mcatowns.town.TownSpecialistRegistry;
import com.example.mcatowns.town.TownStatsRefresher;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;

/** Server-side combat/death hooks. Bounties are intentionally handled by Bountiful's Bounty Board, not mob-kill counters. */
public final class ServerCombatEventsHandler {
    private ServerCombatEventsHandler() { }

    public static void register() {
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!(entity.getWorld() instanceof ServerWorld world)) return;

            // Only MCA Towns-tagged bandits affect Bandit Activity; unrelated Pillagers never count.
            if (TownBanditSystem.handleBanditDeath(world, entity)) return;

            boolean guard = GuardVillagersIntegration.isGuardEntity(entity);
            if (!guard && !isVillagerLike(entity)) return;

            TownContext context;
            TownSavedData data;
            if (guard) {
                // Patrols and escorts can cross towns; use saved affiliation,
                // never the location of the death, to identify the home town.
                var roster = TownGuardRosterSavedData.get(world);
                String townId = roster.townOf(entity.getUuid()).orElse(null);
                if (townId == null) return;
                roster.remove(townId, entity.getUuid());
                context = PlayerTownRegistry.get(world).getTownById(townId)
                        .or(() -> MCAIntegration.getTownById(world, townId)).orElse(null);
                if (context == null) return;
                data = TownSavedData.get(world, townId);
                if (!data.getResidents().contains(entity.getUuid())) return;
            } else {
                TownSpecialistRegistry.get(world).remove(entity.getUuid());
                context = TownManager.findExistingTown(world, entity.getBlockPos(), TownManager.getTownSearchMargin()).orElse(null);
                if (context == null) return;
                data = TownSavedData.get(world, context.townId());
            }

            if ("player_created".equals(context.source()) && !data.getResidents().contains(entity.getUuid())) return;
            if (guard || "player_created".equals(context.source())) data.removeResident(entity.getUuid());
            // A distant patrol death must not scan/load its home town.
            int graveyardMitigation = 0;
            if (world.isChunkLoaded(context.center())) {
                TownBuildingSnapshot snapshot = MCAIntegration.scanBuildings(world, context.center());
                TownStatsRefresher.refresh(world, context.center(), data, snapshot);
                graveyardMitigation = Math.min(5, snapshot.graveyards() * 2);
            } else {
                com.example.mcatowns.town.TownBuildingService.refreshDerivedValues(data);
            }
            int penalty = TownDefenseSystem.mitigateVillagerDeathPenalty(
                    data,
                    Math.max(1, MCATownsConfig.get().deathHappinessPenalty - graveyardMitigation)
            );
            data.setHappiness(Math.max(0, data.getHappiness() - penalty));
        });
    }

    private static boolean isVillagerLike(LivingEntity entity) {
        if (entity instanceof VillagerEntity) return true;
        Identifier id = Registries.ENTITY_TYPE.getId(entity.getType());
        return "mca".equals(id.getNamespace())
                || "net.mca.entity.VillagerEntityMCA".equals(entity.getClass().getName());
    }
}
