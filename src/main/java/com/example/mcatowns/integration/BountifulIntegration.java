package com.example.mcatowns.integration;

import com.example.mcatowns.town.BuildingStatus;
import com.example.mcatowns.town.PlayerTownRegistry;
import com.example.mcatowns.town.TownSavedData;
import com.example.mcatowns.town.TownTokenService;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Native Bountiful redemption bonus, not a second bounty engine.
 * Only the owner's exact registered board qualifies, irrespective of the
 * origin of the native bounty. No polling, reflection or world scans. */
public final class BountifulIntegration {
    private static final Identifier BOARD = new Identifier("bountiful", "bountyboard");

    private BountifulIntegration() { }

    public static void onRedeemed(ServerPlayerEntity player, BlockEntity board) {
        var world = player.getServerWorld();
        var pos = board.getPos();
        if (board.getWorld() != world || !world.isChunkLoaded(pos)
                || world.getBlockEntity(pos) != board
                || !BOARD.equals(Registries.BLOCK.getId(board.getCachedState().getBlock()))
                || player.squaredDistanceTo(pos.toCenterPos()) > 64.0
                || player.getAbilities().creativeMode) return;
        var town = PlayerTownRegistry.get(world).getOwnedTown(player.getUuid()).orElse(null);
        if (town == null) return;
        var data = TownSavedData.get(world, town.townId());
        boolean registered = data.getRegisteredBuildings().stream().anyMatch(b ->
                b.type().equals("bounty_board") && b.anchor().equals(pos)
                && b.status() != BuildingStatus.NEEDS_INSPECTION
                && b.status() != BuildingStatus.INFRASTRUCTURE_BLOCKED);
        if (!registered) return;
        data.addProsperity(1);
        data.addTownTokens(1);
        TownTokenService.claimPending(player, data);
        player.sendMessage(Text.literal("Town bounty bonus: +1 Prosperity, +1 Town Token."), true);
    }
}
