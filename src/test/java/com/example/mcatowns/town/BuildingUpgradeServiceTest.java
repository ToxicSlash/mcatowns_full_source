package com.example.mcatowns.town;
import org.junit.jupiter.api.Test;
import net.minecraft.util.math.BlockPos;
import static org.junit.jupiter.api.Assertions.*;
class BuildingUpgradeServiceTest {
    @Test void paidTierSurvivesSuspensionAndSave(){
        var data=TownSavedData.create();
        data.initializeFoundedTown(10);
        var home=RegisteredTownBuilding.legacy("residence",new BlockPos(2,64,2));
        assertTrue(data.registerBuilding(home));
        assertTrue(data.recordPurchasedTier(home,2));
        assertFalse(data.recordPurchasedTier(home,2));
        assertEquals(1,home.tier());
        assertEquals(2,data.purchasedTier(home));
        assertEquals(1,BuildingUpgradeService.effectiveTier(2,5,6,9,true));
        assertEquals(2,BuildingUpgradeService.effectiveTier(2,6,6,9,true));
        assertEquals(1,BuildingUpgradeService.effectiveTier(2,9,6,9,false));
        var loaded=TownSavedData.fromNbt(data.snapshotNbt());
        assertEquals(2,loaded.purchasedTier(loaded.getBuildingAt(home.anchor())));
        assertTrue(loaded.unregisterBuilding(home.anchor()));
        assertTrue(loaded.registerBuilding("residence",home.anchor()));
        assertEquals(1,loaded.purchasedTier(loaded.getBuildingAt(home.anchor())));
        assertFalse(BuildingUpgradeService.supported("farm"));
    }
}
