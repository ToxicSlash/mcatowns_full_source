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
        restored.initializeFoundedTown(10);
        assertNotEquals(id, restored.getTokenIdentity());
    }
}
