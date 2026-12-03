package com.example.mcatowns.town;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TownBountyBoardLimitTest {
    @Test void rankCapsAndSavedRegistration() {
        var data = TownSavedData.create();
        data.initializeFoundedTown(10);
        assertEquals(1, data.getTownRank().maxBountyBoards());
        assertTrue(data.registerBuilding("bounty_board", new BlockPos(10, 64, 10)));
        assertFalse(data.registerBuilding("bounty_board", new BlockPos(20, 64, 20)));
        assertTrue(data.advanceTo(TownRank.CAMP));
        assertTrue(data.registerBuilding("bounty_board", new BlockPos(20, 64, 20)));
        assertFalse(data.registerBuilding("bounty_board", new BlockPos(30, 64, 30)));
        assertTrue(data.advanceTo(TownRank.HAMLET));
        assertTrue(data.registerBuilding("bounty_board", new BlockPos(30, 64, 30)));
        assertFalse(data.registerBuilding("bounty_board", new BlockPos(40, 64, 40)));
        var loaded = TownSavedData.fromNbt(data.writeNbt(new net.minecraft.nbt.NbtCompound()));
        assertEquals(3, loaded.countBuildings("bounty_board"));
        assertFalse(loaded.registerBuilding("bounty_board", new BlockPos(40, 64, 40)));
        assertTrue(loaded.unregisterBuilding(new BlockPos(10, 64, 10)));
        assertTrue(loaded.registerBuilding("bounty_board", new BlockPos(40, 64, 40)));
        for (TownRank rank : TownRank.values()) assertEquals(rank.ordinal() + 1, rank.maxBountyBoards());
    }
}
