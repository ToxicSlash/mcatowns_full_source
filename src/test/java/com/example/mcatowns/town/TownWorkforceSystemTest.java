package com.example.mcatowns.town;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TownWorkforceSystemTest {
    @Test
    void workplaceCompatibilityMatchesServerSpecialistRules() {
        assertEquals(true, TownWorkforceSystem.matchesWorkplace("", "farm"));
        assertEquals(true, TownWorkforceSystem.matchesWorkplace("Architect", "civic_office"));
        assertEquals(false, TownWorkforceSystem.matchesWorkplace("architect", "farm"));
        assertEquals(false, TownWorkforceSystem.matchesWorkplace("unknown", "farm"));
    }

    @Test
    void aFailedMoveToAFullWorkplaceKeepsTheExistingAssignment() {
        TownSavedData data = TownSavedData.create();
        data.setProgressionCapacities(2, 0);
        UUID firstResident = UUID.randomUUID();
        UUID secondResident = UUID.randomUUID();
        data.addResident(firstResident);
        data.addResident(secondResident);

        RegisteredTownBuilding firstFarm = building("farm", new BlockPos(1, 64, 1));
        RegisteredTownBuilding secondFarm = building("farm", new BlockPos(20, 64, 20));
        data.registerBuilding(firstFarm);
        data.registerBuilding(secondFarm);
        assertEquals(TownWorkforceSystem.AssignmentResult.ASSIGNED,
                TownWorkforceSystem.assign(data, firstResident, firstFarm.id()));
        assertEquals(TownWorkforceSystem.AssignmentResult.ASSIGNED,
                TownWorkforceSystem.assign(data, secondResident, secondFarm.id()));

        assertEquals(TownWorkforceSystem.AssignmentResult.BUILDING_FULL,
                TownWorkforceSystem.assign(data, firstResident, secondFarm.id()));
        assertEquals(firstFarm.id(), TownWorkforceSystem.assignedBuilding(data, firstResident).id());
    }

    @Test
    void separateTownStatesDoNotLeakWorkerAssignments() {
        TownSavedData firstTown = TownSavedData.create();
        TownSavedData secondTown = TownSavedData.create();
        firstTown.setProgressionCapacities(2, 0);
        secondTown.setProgressionCapacities(2, 0);

        UUID firstResident = UUID.randomUUID();
        UUID secondResident = UUID.randomUUID();
        firstTown.addResident(firstResident);
        secondTown.addResident(secondResident);

        RegisteredTownBuilding firstFarm = building("farm", new BlockPos(1, 64, 1));
        RegisteredTownBuilding secondFarm = building("farm", new BlockPos(101, 64, 101));
        firstTown.registerBuilding(firstFarm);
        secondTown.registerBuilding(secondFarm);

        assertEquals(TownWorkforceSystem.AssignmentResult.ASSIGNED,
                TownWorkforceSystem.assign(firstTown, firstResident, firstFarm.id()));
        assertEquals(firstFarm.id(), TownWorkforceSystem.assignedBuilding(firstTown, firstResident).id());
        assertNull(TownWorkforceSystem.assignedBuilding(secondTown, firstResident));
        assertEquals(TownWorkforceSystem.AssignmentResult.NOT_RESIDENT,
                TownWorkforceSystem.assign(secondTown, firstResident, secondFarm.id()));
        assertNull(TownWorkforceSystem.assignedBuilding(secondTown, secondResident));
    }

    @Test
    void staffingCannotClearPhysicalOrInfrastructureRestrictions() {
        for (BuildingStatus restriction : List.of(BuildingStatus.INFRASTRUCTURE_BLOCKED, BuildingStatus.NEEDS_INSPECTION)) {
            TownSavedData data = TownSavedData.create();
            data.setProgressionCapacities(4, 0);
            UUID worker = UUID.randomUUID();
            data.addResident(worker);
            var farm = building("farm", new BlockPos(1, 64, 1)).withStatus(restriction);
            data.registerBuilding(farm);
            assertEquals(TownWorkforceSystem.AssignmentResult.ASSIGNED,
                    TownWorkforceSystem.assign(data, worker, farm.id()));
            assertEquals(restriction, data.getRegisteredBuildings().get(0).status());
            assertEquals(0, BuildingPerformance.outputPercent(data, data.getRegisteredBuildings().get(0)));
            // Reassignment to the same workplace must also preserve the restriction.
            TownWorkforceSystem.assign(data, worker, farm.id());
            assertEquals(restriction, data.getRegisteredBuildings().get(0).status());
            TownWorkforceSystem.unassign(data, worker);
            assertEquals(restriction, data.getRegisteredBuildings().get(0).status());
            TownWorkforceSystem.autoAssign(data);
            assertEquals(restriction, data.getRegisteredBuildings().get(0).status());
            assertEquals(List.of(worker), data.getRegisteredBuildings().get(0).workers());
            data.removeResident(worker);
            assertEquals(restriction, data.getRegisteredBuildings().get(0).status());
            assertEquals(List.of(), data.getRegisteredBuildings().get(0).workers());
        }
    }

    @Test
    void sameAnchorUpdatesPreserveRegistrationOrderAndAutoAssignmentPriority() {
        TownSavedData data = TownSavedData.create();
        data.setProgressionCapacities(2, 0);
        UUID resident = UUID.randomUUID();
        data.addResident(resident);
        var first = building("farm", new BlockPos(1, 64, 1));
        var second = building("farm", new BlockPos(20, 64, 20));
        data.registerBuilding(first);
        data.registerBuilding(second);
        data.replaceBuilding(first.withOutput(75));
        assertEquals(List.of(first.id(), second.id()), data.getRegisteredBuildings().stream()
                .map(RegisteredTownBuilding::id).toList());
        assertEquals(1, TownWorkforceSystem.autoAssign(data));
        assertEquals(0, TownWorkforceSystem.autoAssign(data));
        assertEquals(first.id(), TownWorkforceSystem.assignedBuilding(data, resident).id());
        assertEquals(List.of(first.id(), second.id()), data.getRegisteredBuildings().stream()
                .map(RegisteredTownBuilding::id).toList());
        // Unknown IDs and anchor collisions must not alter the existing records.
        assertEquals(false, data.replaceBuilding(building("farm", first.anchor())));
        assertEquals(false, data.replaceBuilding(new RegisteredTownBuilding(first.id(), first.type(), 1,
                second.anchor(), second.anchor(), second.anchor(), BuildingStatus.ACTIVE, 50,
                List.of(resident), 0, 12)));
        assertEquals(first.id(), TownWorkforceSystem.assignedBuilding(data, resident).id());
    }

    private static RegisteredTownBuilding building(String type, BlockPos pos) {
        return new RegisteredTownBuilding(UUID.randomUUID(), type, 1, pos, pos, pos,
                BuildingStatus.ACTIVE, 50, List.of(), -1L, 12);
    }
}
