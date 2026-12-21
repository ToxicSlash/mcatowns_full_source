package com.example.mcatowns.town;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.util.UUID;
import java.util.List;
import net.minecraft.util.math.BlockPos;

class TownResidentDetailsTest {
    @Test
    void specialistHomeReflectsRecordedResidenceAndRemoval() {
        TownSavedData data = TownSavedData.create();
        data.setProgressionCapacities(4, 0);
        UUID resident = UUID.randomUUID();
        assertEquals("Not tracked", TownResidentDetails.homeName(data, resident));
        assertTrue(data.addSpecialist(resident, "architect"));
        assertEquals("Not assigned", TownResidentDetails.homeName(data, resident));
        var pos = new BlockPos(12, 64, 24);
        var home = RegisteredTownBuilding.legacy("residence", pos);
        assertTrue(data.registerBuilding(home));
        data.setBuildingFootprint(home.id(), List.of(pos));
        assertTrue(data.setSpecialistHome(resident, home.id(), pos));
        assertEquals("Residence (12, 64, 24)", TownResidentDetails.homeName(data, resident));
        assertTrue(data.unregisterBuilding(pos));
        assertEquals("Not assigned", TownResidentDetails.homeName(data, resident));
    }

    @Test
    void unloadedResidentDetailsStaySafeAndReadable() {
        assertFalse(TownResidentDetails.isGuard(null));
        assertEquals(-1, TownResidentDetails.happiness(null));
        assertEquals("Blacksmith", TownResidentDetails.occupation(null, "blacksmith"));
        assertEquals("Resident", TownResidentDetails.occupation(null, ""));
        assertEquals("Unloaded", TownResidentDetails.status(null, null));
    }
}
