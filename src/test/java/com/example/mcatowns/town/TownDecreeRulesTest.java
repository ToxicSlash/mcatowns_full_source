package com.example.mcatowns.town;

import com.example.mcatowns.integration.TownDecreeService;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TownDecreeRulesTest {
    @Test void progressionAndOneTimeClaimsSurviveSave() {
        var data = TownSavedData.create();
        data.initializeFoundedTown(10);
        assertFalse(TownDecreeService.eligible(data, "mcatowns_community"));
        assertTrue(data.registerBuilding("bounty_board", new BlockPos(1,64,1)));
        assertTrue(TownDecreeService.eligible(data, "mcatowns_community"));
        assertFalse(TownDecreeService.eligible(data, "mcatowns_huntsman"));
        assertTrue(data.recordDecreeClaim("mcatowns_community"));
        assertFalse(data.recordDecreeClaim("mcatowns_community"));
        assertFalse(data.recordDecreeClaim("unknown"));
        assertTrue(data.registerBuilding("farm", new BlockPos(10,64,1)));
        assertTrue(TownDecreeService.eligible(data, "mcatowns_agriculture"));
        assertTrue(data.advanceTo(TownRank.CAMP));
        assertTrue(TownDecreeService.eligible(data, "mcatowns_huntsman"));
        assertFalse(TownDecreeService.eligible(data, "mcatowns_expedition"));
        assertTrue(data.advanceTo(TownRank.HAMLET));
        assertTrue(TownDecreeService.eligible(data, "mcatowns_expedition"));
        assertFalse(TownDecreeService.eligible(data, "mcatowns_militia"));
        assertFalse(TownDecreeService.eligible(data, "mcatowns_scholar"));
        assertTrue(data.registerBuilding("guard_post", new BlockPos(20,64,1)));
        assertTrue(data.registerBuilding("scholar", new BlockPos(30,64,1)));
        assertTrue(TownDecreeService.eligible(data, "mcatowns_militia"));
        assertTrue(TownDecreeService.eligible(data, "mcatowns_scholar"));
        var loaded = TownSavedData.fromNbt(data.writeNbt(new NbtCompound()));
        assertTrue(loaded.hasClaimedDecree("mcatowns_community"));
        assertFalse(loaded.recordDecreeClaim("mcatowns_community"));
        loaded.initializeFoundedTown(10);
        assertFalse(loaded.hasClaimedDecree("mcatowns_community"));
    }
}
