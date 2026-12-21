package com.example.mcatowns.town;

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
        if (town == null || !PlayerTownRegistry.get(player.getServerWorld()).isOwner(town.townId(), player)) return;
        if (!player.getServerWorld().isChunkLoaded(bellPos)
                || player.squaredDistanceTo(bellPos.toCenterPos()) > 64.0) {
            player.sendMessage(Text.literal("Stand within 8 blocks of your loaded town bell to advance."), true);
            return;
        }
        TownSavedData data = TownSavedData.get(player.getServerWorld(), town.townId());
        TownBuildingService.refreshDerivedValues(data);
        TownRank next = nextReleaseRank(data.getTownRank());
        if (next == null) {
            player.sendMessage(Text.literal("Highest rank available in this release reached."), true);
            return;
        }
        var missing = objectives(data, next).stream().filter(objective -> !objective.complete()).findFirst();
        if (missing.isPresent()) {
            player.sendMessage(Text.literal("Next rank requires: " + missing.get().label()), true);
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
        return next != null && next == nextReleaseRank(data.getTownRank())
                && objectives(data, next).stream().allMatch(Objective::complete);
    }

    private record Objective(String label, boolean complete) {
        String displayed() { return (complete ? "✓ " : "✗ ") + label; }
    }

    private static Objective target(String label, int count, int needed) {
        return new Objective(label + " " + count + " / " + needed, count >= needed);
    }

    /** Shared non-payment requirements: checklist and advancement use identical predicates. */
    private static List<Objective> objectives(TownSavedData data, TownRank next) {
        List<Objective> objectives = new ArrayList<>();
        if (next == TownRank.CAMP) {
            objectives.add(target("Residences", usableCount(data, "residence"), 2));
            objectives.add(target("Civic Office", usableCount(data, "civic_office"), 1));
            objectives.add(target("Bounty Board", usableCount(data, "bounty_board"), 1));
            objectives.add(target("Campfire", usableCount(data, "campfire"), 1));
            objectives.add(target("Farm", usableCount(data, "farm"), 1));
        } else {
            objectives.add(target("Usable buildings", usableCount(data, null), next.requiredBuildings()));
            objectives.add(target("Residents", populationForRank(data), next.requiredPopulation()));
        }
        objectives.add(target("Prosperity", data.getProsperity(), next.requiredProsperity()));
        // Camp has no required population today; preserve the existing rank definition gate.
        if (next == TownRank.CAMP && next.requiredPopulation() > 0)
            objectives.add(target("Residents", populationForRank(data), next.requiredPopulation()));
        return List.copyOf(objectives);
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
        if (next == null) return List.of("Highest rank available in this release");
        List<String> lines = new ArrayList<>(objectives(data, next).stream().map(Objective::displayed).toList());
        int tokens = upgradeTokenCost(next);
        if (tokens > 0) lines.add(target("Town Tokens", inventoryTokens, tokens).displayed());
        return List.copyOf(lines);
    }

    public static boolean checklistComplete(List<String> lines) {
        return !lines.isEmpty() && lines.stream().allMatch(line -> line.startsWith("✓ "));
    }

    public static String advancementTooltip(TownRank current, List<String> checklist) {
        TownRank next = nextReleaseRank(current);
        if (next == null) return "Highest rank available in this release.";
        String pending = checklist.stream().filter(line -> line.startsWith("✗ ")).findFirst().orElse("");
        String state = checklistComplete(checklist) ? "Ready at the town bell."
                : pending.isEmpty() ? "Refresh town requirements." : "Missing: " + pending.substring(2);
        return state + "\nOnly the owner may advance within 8 blocks of the bell.\n"
                + "New caps: " + next.maxBuildings() + " buildings, " + next.maxOccupancy() + " residents, "
                + next.maxSpecialists() + " specialists, " + next.maxProsperity() + " prosperity, "
                + next.maxBountyBoards() + " bounty boards.\n"
                + (next == TownRank.CAMP ? "Huntsman decree eligibility with usable bounty board."
                    : "Expedition decree eligibility with usable bounty board; Hamlet-tier research becomes available when its other requirements are met.")
                + "\nHousing capacity still depends on registered residences.";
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

}
