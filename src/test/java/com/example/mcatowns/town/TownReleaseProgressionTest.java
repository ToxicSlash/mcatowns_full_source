package com.example.mcatowns.town;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class TownReleaseProgressionTest {
    @Test void militaryAndRepairResearchHaveNoDefenceBootstrapDeadlock() {
        for (String id : new String[]{"guard_post", "blacksmith"}) {
            var research = TownResearchDefinition.get(id);
            assertFalse(research.infrastructureThresholds().containsKey(InfrastructureType.DEFENCE));
            assertFalse(research.availableAt(TownRank.CAMP));
            assertTrue(research.availableAt(TownRank.HAMLET));
        }
        assertTrue(TownResearchDefinition.get("park").availableAt(TownRank.UNRANKED));
        assertFalse(TownResearchDefinition.get("inn").availableAt(TownRank.HAMLET));
        assertFalse(TownResearchDefinition.get("jeweler").availableAt(TownRank.HAMLET));
        assertTrue(TownResearchDefinition.get("jeweler").availableAt(TownRank.TOWNSHIP));
    }

    @Test void progressionCountsUsableBuildingsAndAffiliatedResidentsOnly() {
        var data = TownSavedData.create();
        data.initializeFoundedTown(30);
        String[] types = {"residence", "residence", "civic_office", "bounty_board", "campfire", "farm"};
        for (int i = 0; i < types.length; i++)
            assertTrue(data.registerBuilding(types[i], new BlockPos(i * 4 + 1, 64, 1)));
        assertTrue(TownProgressionService.requirementsMet(data, TownRank.CAMP));
        var camp = TownProgressionService.checklist(data, 0);
        assertEquals(6, camp.size());
        assertTrue(camp.get(5).contains("Prosperity"));
        assertTrue(TownProgressionService.checklistComplete(camp));
        int savedProsperity = data.getProsperity();
        data.addProsperity(-savedProsperity);
        assertFalse(TownProgressionService.requirementsMet(data, TownRank.CAMP));
        var lowProsperity = TownProgressionService.checklist(data, 0);
        assertEquals(1, lowProsperity.stream().filter(line -> line.startsWith("✗ ")).count());
        assertTrue(lowProsperity.get(5).startsWith("✗ Prosperity"));
        data.addProsperity(savedProsperity);
        var farm = data.getBuildingAt(new BlockPos(21,64,1));
        assertTrue(data.replaceBuilding(farm.withStatus(BuildingStatus.NEEDS_INSPECTION)));
        assertFalse(TownProgressionService.requirementsMet(data, TownRank.CAMP));
        assertFalse(TownProgressionService.checklistComplete(TownProgressionService.checklist(data, 0)));
        assertTrue(TownProgressionService.checklist(data, 0).stream().anyMatch(line -> line.startsWith("✗ Farm 0 / 1")));
        assertTrue(data.replaceBuilding(farm));
        assertTrue(data.advanceTo(TownRank.CAMP));
        assertTrue(data.registerBuilding("storehouse", new BlockPos(30,64,1)));
        assertTrue(data.registerBuilding("bounty_board", new BlockPos(34,64,1)));
        data.setPopulation(100); // nearby MCA population is not affiliated residents
        assertFalse(TownProgressionService.requirementsMet(data, TownRank.HAMLET));
        data.setProgressionCapacities(8,20);
        for (int i = 0; i < 4; i++) assertTrue(data.addResident(UUID.randomUUID()));
        assertTrue(TownProgressionService.requirementsMet(data, TownRank.HAMLET));
        assertFalse(TownProgressionService.requirementsMet(data, TownRank.VILLAGE));
        assertEquals(8, TownProgressionService.upgradeTokenCost(TownRank.HAMLET));
        assertFalse(TownProgressionService.checklistComplete(TownProgressionService.checklist(data, 7)));
        assertTrue(TownProgressionService.checklistComplete(TownProgressionService.checklist(data, 8)));
        assertTrue(TownProgressionService.advancementTooltip(TownRank.CAMP, TownProgressionService.checklist(data, 7)).contains("Town Tokens 7 / 8"));
        assertTrue(data.advanceTo(TownRank.HAMLET));
        assertNull(TownProgressionService.nextReleaseRank(data.getTownRank()));
        assertFalse(TownProgressionService.checklistComplete(TownProgressionService.checklist(data, 100)));
    }
}
