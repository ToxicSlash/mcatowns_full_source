package com.example.mcatowns.town;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class TownSpecialistEligibilityTest {
    @Test
    void specialistMutationCannotExceedCapacityOrOverwriteAnExistingRole() {
        var data = TownSavedData.create();
        data.advanceTo(TownRank.HAMLET);
        data.setProgressionCapacities(1, 0);
        var architect = UUID.randomUUID();
        var other = UUID.randomUUID();
        assertTrue(data.addSpecialist(architect, "ARCHITECT"));
        assertEquals("architect", data.getSpecialists().get(architect));
        assertFalse(data.addSpecialist(other, "jeweler"));
        data.setProgressionCapacities(4, 0);
        assertFalse(data.addSpecialist(architect, "jeweler"));
        assertFalse(data.addSpecialist(other, "ARCHITECT"));
        assertFalse(data.addSpecialist(other, "unknown"));
        assertTrue(data.addResident(other));
        assertFalse(data.addSpecialist(other, "jeweler"));
        assertEquals(1, data.getSpecialists().size());
    }

    @Test
    void existingSpecialistResearchUsesSavedRoleAndAValidMatchingWorkplace() {
        var data = TownSavedData.create();
        data.setProgressionCapacities(4, 0);
        var architect = UUID.randomUUID();
        var outsider = UUID.randomUUID();
        assertTrue(data.addSpecialist(architect, "architect"));
        var research = TownResearchDefinition.get("park");
        assertTrue(TownResearchService.isResearchOwner(data, architect, research));
        assertFalse(TownResearchService.isResearchOwner(data, outsider, research));
        assertFalse(VillagerRecruitmentService.hasUsableWorkplace(data, SpecialistType.ARCHITECT));
        var pos = new BlockPos(1, 64, 1);
        var office = new RegisteredTownBuilding(UUID.randomUUID(), "civic_office", 1, pos, pos, pos,
                BuildingStatus.NEEDS_INSPECTION, 0, List.of(), 0, 0);
        assertTrue(data.registerBuilding(office));
        assertFalse(VillagerRecruitmentService.hasUsableWorkplace(data, SpecialistType.ARCHITECT));
        data.replaceBuilding(office.withStatus(BuildingStatus.INFRASTRUCTURE_BLOCKED));
        assertFalse(VillagerRecruitmentService.hasUsableWorkplace(data, SpecialistType.ARCHITECT));
        data.replaceBuilding(office.withStatus(BuildingStatus.UNDERSTAFFED));
        assertTrue(VillagerRecruitmentService.hasUsableWorkplace(data, SpecialistType.ARCHITECT));
        assertFalse(VillagerRecruitmentService.hasUsableWorkplace(data, SpecialistType.JEWELER));
        data.removeResident(architect);
        assertFalse(TownResearchService.isResearchOwner(data, architect, research));
    }
}
