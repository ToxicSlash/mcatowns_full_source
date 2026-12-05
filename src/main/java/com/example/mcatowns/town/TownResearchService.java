package com.example.mcatowns.town;

import com.example.mcatowns.config.MCATownsConfig;
import com.example.mcatowns.registry.ModItems;
import com.example.mcatowns.util.InventoryHelper;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.UUID;

public final class TownResearchService {
    private TownResearchService() {
    }

    /**
     * Executes specialist-owned research. Current definitions are Architect-owned, but the service itself is generic.
     */
    public static void research(ServerPlayerEntity player, UUID specialistId, String researchId) {
        TownContext town = PlayerTownRegistry.get(player.getServerWorld()).getOwnedTown(player.getUuid()).orElse(null);
        TownResearchDefinition research = TownResearchDefinition.get(researchId);
        if (town == null || research == null) return;
        TownSavedData data = TownSavedData.get(player.getServerWorld(), town.townId());
        // The packet may outlive the screen. Revalidate the live NPC on the
        // server instead of allowing arbitrary remote research by UUID.
        var entity = player.getServerWorld().getEntity(specialistId);
        if (!(entity instanceof net.minecraft.entity.passive.VillagerEntity villager)
                || !VillagerRecruitmentService.canInteract(player, villager)) return;
        if (!isResearchOwner(data, specialistId, research) || data.isBuildingUnlocked(research.buildingId())) return;
        if (!research.availableAt(data.getTownRank())) {
            player.sendMessage(Text.literal("Requires " + TownBuildingDefinition.get(research.buildingId()).requiredRank().displayName() + " rank."), true);
            return;
        }
        if (!VillagerRecruitmentService.hasUsableWorkplace(data, research.specialist())) {
            player.sendMessage(Text.translatable("text.mcatowns.research_workplace_missing"), true);
            return;
        }
        String missingInfrastructure = research.infrastructureThresholds().entrySet().stream()
                .filter(entry -> data.getInfrastructureProvided(entry.getKey()) < entry.getValue())
                .map(entry -> entry.getKey().displayName() + " " + data.getInfrastructureProvided(entry.getKey())
                        + "/" + entry.getValue())
                .findFirst().orElse("");
        if (!missingInfrastructure.isBlank()) {
            player.sendMessage(Text.translatable("text.mcatowns.research_infrastructure_missing",
                    missingInfrastructure), true);
            return;
        }

        MCATownsConfig config = MCATownsConfig.get();
        Item currency = TownMoney.feeCoin();
        if (!player.getAbilities().creativeMode && research.currency() > 0 && currency == null) {
            player.sendMessage(Text.literal("Create: Numismatics currency is unavailable."), true);
            return;
        }
        Item essence = config.greatEssenceItemId.isBlank() ? null : item(config.greatEssenceItemId);
        if (!player.getAbilities().creativeMode && research.greatEssence()>0
                && (essence==null || essence==net.minecraft.item.Items.AIR)) {
            player.sendMessage(Text.literal("Great Essence is unavailable; configure the installed provider."),true);
            return;
        }
        int essenceCost = essence == null || essence==net.minecraft.item.Items.AIR ? 0 : research.greatEssence();
        // Configured currency/essence may share an item ID. Validate the
        // combined amount before unlocking anything or consuming resources.
        java.util.Map<Item, Integer> costs = new java.util.LinkedHashMap<>();
        costs.merge(ModItems.BLUEPRINT_SCRAP, research.scraps(), Integer::sum);
        if (currency != null && research.currency() > 0) costs.merge(currency, research.currency(), Integer::sum);
        if (essenceCost > 0) costs.merge(essence, essenceCost, Integer::sum);
        if (!player.getAbilities().creativeMode && (costs.entrySet().stream().anyMatch(entry ->
                InventoryHelper.count(player.getInventory(), entry.getKey()) < entry.getValue())
                || TownTokenService.count(player.getInventory(), data) < research.townTokens())) {
            player.sendMessage(Text.translatable("text.mcatowns.research_cost_missing"), true);
            return;
        }

        if (!data.unlockBuilding(research.buildingId())) return;
        if (!player.getAbilities().creativeMode) {
            costs.forEach((item, count) -> InventoryHelper.remove(player.getInventory(), item, count));
            TownTokenService.spend(player.getInventory(), data, research.townTokens());
        }
        TownBuildingDefinition building = TownBuildingDefinition.get(research.buildingId());
        player.sendMessage(Text.translatable("text.mcatowns.research_complete", building.displayName()), false);
        VillagerRecruitmentService.open(player, villager);
    }

    static boolean isResearchOwner(TownSavedData data, UUID id, TownResearchDefinition research) {
        return id != null && research != null && data.getResidents().contains(id)
                && research.specialist() == SpecialistType.fromId(data.getSpecialists().get(id));
    }

    private static Item item(String id) {
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null || !Registries.ITEM.containsId(identifier)) return null;
        return Registries.ITEM.get(identifier);
    }
}
