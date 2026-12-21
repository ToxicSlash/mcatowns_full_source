package com.example.mcatowns.town;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TownRequestPresentationTest {
    private static long count(TownSavedData data,String id){
        return TownRequestService.requestPool(data).stream().filter(template -> template.id().equals(id)).count();
    }
    @Test void contextualNeedsReflectUsableBuildingsAndPressure(){
        var data=TownSavedData.create();
        data.initializeFoundedTown(0);
        assertEquals(2,count(data,"timber"));
        assertEquals(2,count(data,"wool"));
        assertEquals(0,count(data,"harvest"));
        data.setProgressionCapacities(4,20);
        assertEquals(1,count(data,"timber"));
        assertTrue(data.registerBuilding("farm",new BlockPos(1,64,1)));
        assertEquals(1,count(data,"harvest"));
        assertEquals(0,count(data,"pantry"));
        assertTrue(data.registerBuilding("storehouse",new BlockPos(5,64,1)));
        data.setFoodReserves(0);
        assertEquals(1,count(data,"pantry"));
        data.setFoodReserves(5);
        assertEquals(0,count(data,"pantry"));
        var farm=data.getBuildingAt(new BlockPos(1,64,1));
        assertTrue(data.replaceBuilding(farm.withStatus(BuildingStatus.NEEDS_INSPECTION)));
        assertEquals(0,count(data,"harvest"));
        assertTrue(data.registerBuilding("blacksmith",new BlockPos(9,64,1)));
        assertEquals(1,count(data,"smithy"));
        var smith=data.getBuildingAt(new BlockPos(9,64,1));
        assertTrue(data.replaceBuilding(smith.withStatus(BuildingStatus.INFRASTRUCTURE_BLOCKED)));
        assertEquals(0,count(data,"smithy"));
        assertEquals(1,count(data,"coal"));
    }
    @Test void previewOnlyCompletesWithAllKnownMaterials(){
        assertFalse(TownRequestService.materialsReady(java.util.List.of()));
        assertFalse(TownRequestService.materialsReady(java.util.List.of("Oak log: ? / 5 (storage unavailable)")));
        assertFalse(TownRequestService.materialsReady(java.util.List.of("✓ Oak log: 5 / 5","✗ Coal: 3 / 4")));
        assertTrue(TownRequestService.materialsReady(java.util.List.of("✓ Oak log: 5 / 5")));
    }
}
