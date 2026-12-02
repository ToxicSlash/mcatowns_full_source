package com.example.mcatowns.town;

import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TownTokenMigrationTest {
    @Test
    void legacyBalanceBecomesPendingAndIdentitySurvivesRenameButNotRefounding() {
        var nbt = new NbtCompound();
        nbt.putInt("TownTokens", 20);
        var data = TownSavedData.fromNbt(nbt);
        assertEquals(20, data.getPendingTownTokens());
        var id = data.getTokenIdentity();
        data.setTownName("Renamed");
        assertEquals(id, data.getTokenIdentity());
        data.acknowledgeTokenDelivery(7);
        var saved = data.writeNbt(new NbtCompound());
        assertFalse(saved.contains("TownTokens"));
        var restored = TownSavedData.fromNbt(saved);
        assertEquals(13, restored.getPendingTownTokens());
        assertEquals(id, restored.getTokenIdentity());
        restored.acknowledgeTokenDelivery(13);
        assertEquals(0, TownSavedData.fromNbt(restored.writeNbt(new NbtCompound())).getPendingTownTokens());
        restored.addBevelRewards(9);
        restored.acknowledgeBevelDelivery(3);
        restored.setActiveRequest(new TownRequest("timber", "Timber", TownRequest.Type.ROUTINE,
                java.util.Map.of("minecraft:oak_log", 12), 5, 2, 2, 1));
        restored = TownSavedData.fromNbt(restored.writeNbt(new NbtCompound()));
        assertEquals(6, restored.getPendingBevelRewards());
        assertEquals(1, restored.getActiveRequest().bevelReward());
        restored.initializeFoundedTown(10);
        assertEquals(0, restored.getPendingBevelRewards());
        assertNotEquals(id, restored.getTokenIdentity());
    }
}
