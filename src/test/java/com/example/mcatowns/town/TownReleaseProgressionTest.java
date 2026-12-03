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
        var farm = data.getBuildingAt(new BlockPos(21,64,1));
        assertTrue(data.replaceBuilding(farm.withStatus(BuildingStatus.NEEDS_INSPECTION)));
        assertFalse(TownProgressionService.requirementsMet(data, TownRank.CAMP));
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
        assertTrue(data.advanceTo(TownRank.HAMLET));
        assertNull(TownProgressionService.nextReleaseRank(data.getTownRank()));
    }
}
