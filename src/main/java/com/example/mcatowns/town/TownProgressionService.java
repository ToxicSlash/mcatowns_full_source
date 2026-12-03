package com.example.mcatowns.town;

import com.example.mcatowns.network.ModNetworking;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

public final class TownProgressionService {
    private TownProgressionService() {
    }

    public static void advance(ServerPlayerEntity player, BlockPos bellPos) {
        TownContext town = PlayerTownRegistry.get(player.getServerWorld()).getTownAt(bellPos).orElse(null);
        if (town == null || !PlayerTownRegistry.get(player.getServerWorld()).isOwner(town.townId(), player)
                || !player.getServerWorld().isChunkLoaded(bellPos)
                || player.squaredDistanceTo(bellPos.toCenterPos()) > 64.0) return;
        TownSavedData data = TownSavedData.get(player.getServerWorld(), town.townId());
        TownBuildingService.refreshDerivedValues(data);
        TownRank next = nextReleaseRank(data.getTownRank());
        if (next == null || !requirementsMet(data, next)) {
            player.sendMessage(Text.translatable("text.mcatowns.rank_requirements_missing"), true);
            return;
        }
        int tokenCost = upgradeTokenCost(next);
        if (!TownTokenService.spend(player.getInventory(), data, tokenCost)) {
            player.sendMessage(Text.translatable("text.mcatowns.need_town_tokens", tokenCost), true);
            return;
        }
        data.advanceTo(next);
        TownBuildingService.refreshDerivedValues(data);
        com.example.mcatowns.integration.TownDecreeService.claimAvailable(player, data);
        player.sendMessage(Text.translatable("text.mcatowns.town_upgraded", next.displayName()), false);
        TownManagerService.open(player, town, bellPos);
    }

    public static boolean requirementsMet(TownSavedData data, TownRank next) {
        if (next == null || next != nextReleaseRank(data.getTownRank())
                || data.getProsperity() < next.requiredProsperity()
                || populationForRank(data) < next.requiredPopulation()) return false;
        if (next == TownRank.CAMP) {
            return usableCount(data, "residence") >= 2
                    && usableCount(data, "bounty_board") >= 1
                    && usableCount(data, "civic_office") >= 1
                    && usableCount(data, "campfire") >= 1
                    && usableCount(data, "farm") >= 1;
        }
        return usableCount(data, null) >= next.requiredBuildings();
    }

    private static int populationForRank(TownSavedData data) {
        // Founder progression measures affiliated residents, not unrelated native village population.
        return data.getResidents().size();
    }

    static int usableCount(TownSavedData data, String type) {
        return (int) data.getRegisteredBuildings().stream()
                .filter(b -> TownBuildingDefinition.get(b.type()) != null)
                .filter(b -> type == null || type.equals(b.type()))
                .filter(b -> b.status() != BuildingStatus.NEEDS_INSPECTION
                        && b.status() != BuildingStatus.INFRASTRUCTURE_BLOCKED).count();
    }

    public static TownRank nextReleaseRank(TownRank rank) {
        return rank.ordinal() >= TownRank.HAMLET.ordinal() ? null : rank.next();
    }

    public static List<String> checklist(TownSavedData data, int inventoryTokens) {
        TownRank next = nextReleaseRank(data.getTownRank());
        if (next == null) return List.of("Maximum rank reached");
        List<String> lines = new ArrayList<>();
        if (next == TownRank.CAMP) {
            add(lines, usableCount(data, "residence") >= 2, "2 Residences");
            add(lines, usableCount(data, "civic_office") >= 1, "Civic Office");
            add(lines, usableCount(data, "bounty_board") >= 1, "Bounty Board");
            add(lines, usableCount(data, "campfire") >= 1, "Campfire");
            add(lines, usableCount(data, "farm") >= 1, "Basic Food infrastructure");
        } else {
            add(lines, usableCount(data, null) >= next.requiredBuildings(),
                    "Usable buildings " + usableCount(data, null) + " / " + next.requiredBuildings());
            add(lines, populationForRank(data) >= next.requiredPopulation(),
                    "Residents " + populationForRank(data) + " / " + next.requiredPopulation());
        }
        add(lines, data.getProsperity() >= next.requiredProsperity(),
                "Prosperity " + data.getProsperity() + " / " + next.requiredProsperity());
        int tokens = upgradeTokenCost(next);
        if (tokens > 0) add(lines, inventoryTokens >= tokens, "Town Tokens " + inventoryTokens + " / " + tokens);
        return lines;
    }

    public static int upgradeTokenCost(TownRank next) {
        return switch (next) {
            case UNRANKED, CAMP -> 0;
            case HAMLET -> 8;
            case VILLAGE -> 15;
            case TOWNSHIP -> 25;
            case TOWN -> 40;
        };
    }

    private static void add(List<String> lines, boolean complete, String text) {
        lines.add((complete ? "✓ " : "✗ ") + text);
    }
}
