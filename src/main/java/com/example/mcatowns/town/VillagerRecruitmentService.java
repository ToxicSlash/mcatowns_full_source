package com.example.mcatowns.town;

import com.example.mcatowns.config.MCATownsConfig;
import com.example.mcatowns.integration.MCAIntegration;
import com.example.mcatowns.integration.QuestIntegration;
import com.example.mcatowns.network.ModNetworking;
import com.example.mcatowns.network.VillagerTownView;
import com.example.mcatowns.util.InventoryHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.List;
import java.util.UUID;

public final class VillagerRecruitmentService {
    private VillagerRecruitmentService() {
    }

    public static void open(ServerPlayerEntity player, VillagerEntity villager) {
        if (!canInteract(player, villager)) return;
        TownContext town = PlayerTownRegistry.get(player.getServerWorld()).getOwnedTown(player.getUuid()).orElse(null);
        if (town == null) return;
        TownSavedData data = TownSavedData.get(player.getServerWorld(), town.townId());
        UUID id = villager.getUuid();
        boolean employed = data.getResidents().contains(id);
        SpecialistType specialist = employed ? SpecialistType.fromId(data.getSpecialists().get(id))
                : TownSpecialistRegistry.get(player.getServerWorld()).get(id).orElse(null);
        boolean introduced = employed || specialist == null || QuestIntegration.introductionsComplete(player, id);
        int hearts = MCAIntegration.getHearts(player, villager);
        int cost = specialist == null ? MCATownsConfig.get().residentRecruitmentCost
                : MCATownsConfig.get().specialistRecruitmentCost;
        boolean canInvite = canRecruit(data, id, specialist, hearts, introduced)
                && recruitmentLocationReady(player, town)
                && (player.getAbilities().creativeMode || InventoryHelper.count(player.getInventory(), currencyItem()) >= cost);
        List<VillagerTownView.ResearchOption> research = employed && specialist != null
                ? TownResearchDefinition.forSpecialist(specialist).stream().map(definition -> {
                    TownBuildingDefinition building = TownBuildingDefinition.get(definition.buildingId());
                    return new VillagerTownView.ResearchOption(definition.id(), building.displayName(),
                            data.isBuildingUnlocked(definition.buildingId()), definition.scraps(), definition.greatEssence(),
                            definition.currency(), definition.townTokens());
                }).toList() : List.of();
        ModNetworking.openVillagerTown(player, new VillagerTownView(villager.getUuid(), villager.getDisplayName().getString(),
                hearts, specialist == null ? "" : specialist.displayName(), introduced, employed, canInvite, cost, research));
    }

    public static void recruit(ServerPlayerEntity player, UUID villagerId) {
        Entity entity = player.getServerWorld().getEntity(villagerId);
        if (!(entity instanceof VillagerEntity villager) || !canInteract(player, villager)) return;
        TownContext town = PlayerTownRegistry.get(player.getServerWorld()).getOwnedTown(player.getUuid()).orElse(null);
        if (town == null) return;
        TownSavedData data = TownSavedData.get(player.getServerWorld(), town.townId());
        SpecialistType specialist = TownSpecialistRegistry.get(player.getServerWorld()).get(villagerId).orElse(null);
        int hearts = MCAIntegration.getHearts(player, villager);
        int cost = specialist == null ? MCATownsConfig.get().residentRecruitmentCost
                : MCATownsConfig.get().specialistRecruitmentCost;
        Item currency = currencyItem();
        boolean introduced = specialist == null || QuestIntegration.introductionsComplete(player, villagerId);
        if (!canRecruit(data, villagerId, specialist, hearts, introduced) || !recruitmentLocationReady(player, town)
                || !player.getAbilities().creativeMode && InventoryHelper.count(player.getInventory(), currency) < cost) {
            player.sendMessage(Text.translatable("text.mcatowns.recruitment_requirements_missing"), true);
            return;
        }
        if (!MCAIntegration.recruitResident(player, villager, town.center())) {
            player.sendMessage(Text.translatable("text.mcatowns.recruitment_failed"), true);
            return;
        }
        boolean added = specialist == null ? data.addResident(villagerId) : data.addSpecialist(villagerId, specialist.id());
        if (!added) return;
        if (!player.getAbilities().creativeMode) InventoryHelper.remove(player.getInventory(), currency, cost);
        data.setPopulation(data.getResidents().size());
        TownWorkforceSystem.refresh(data);
        com.example.mcatowns.integration.FarmWeedMaintenanceService.refreshTown(player.getServerWorld(), town, data);
        player.sendMessage(Text.translatable("text.mcatowns.villager_recruited", villager.getDisplayName()), false);
    }

    static boolean canInteract(ServerPlayerEntity player, VillagerEntity villager) {
        return villager.isAlive() && !villager.isBaby() && villager.getWorld() == player.getWorld()
                && player.squaredDistanceTo(villager) <= 36.0;
    }

    private static boolean recruitmentLocationReady(ServerPlayerEntity player, TownContext town) {
        var world = player.getServerWorld();
        var target = town.center().add(1, 1, 0);
        return world.isChunkLoaded(target) && !world.isOutOfHeightLimit(target)
                && world.getWorldBorder().contains(target);
    }

    static boolean hasUsableWorkplace(TownSavedData data, SpecialistType specialist) {
        return specialist != null && data.getRegisteredBuildings().stream().anyMatch(building ->
                specialist.workplace().equals(building.type())
                && building.status() != BuildingStatus.NEEDS_INSPECTION
                && building.status() != BuildingStatus.INFRASTRUCTURE_BLOCKED);
    }

    static boolean canRecruit(TownSavedData data, UUID id, SpecialistType specialist, int hearts, boolean introduced) {
        return id != null && !data.getResidents().contains(id)
                && data.getResidents().size() < data.getPopulationCapacity()
                && hearts >= MCATownsConfig.get().residentFriendshipHearts && introduced
                && (specialist == null || data.canAddSpecialist(id, specialist) && hasUsableWorkplace(data, specialist));
    }

    private static Item currencyItem() {
        Identifier id = Identifier.tryParse(MCATownsConfig.get().currencyItemId);
        Identifier fallback = new Identifier("minecraft", "emerald");
        return id != null && Registries.ITEM.containsId(id) ? Registries.ITEM.get(id) : Registries.ITEM.get(fallback);
    }
}
