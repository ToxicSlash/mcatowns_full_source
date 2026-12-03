package com.example.mcatowns.integration;

import com.example.mcatowns.MCATowns;
import com.example.mcatowns.town.BuildingStatus;
import com.example.mcatowns.town.PlayerTownRegistry;
import com.example.mcatowns.town.TownSavedData;
import com.example.mcatowns.town.TownTokenService;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

/** Optional native Bountiful 6.x integration. No polling or independent bounty engine. */
public final class BountifulIntegration {
    private static final Identifier BOARD = new Identifier("bountiful", "bountyboard");
    private static final Identifier BOUNTY = new Identifier("bountiful", "bounty");
    private static final String BINDING = "McaTownsBounty";
    // Scoped to one synchronous native board interaction, contains no world/player references.
    private static final ThreadLocal<Redemption> REDEMPTION = new ThreadLocal<>();
    private record Redemption(UUID player, UUID town, long time, String dimension, long board) {}
    private BountifulIntegration() { }

    private static boolean validBoard(ServerWorld world, BlockPos pos, TownSavedData data) {
        if (!world.isChunkLoaded(pos) || !BOARD.equals(Registries.BLOCK.getId(world.getBlockState(pos).getBlock()))) return false;
        var building = data.getBuildingAt(pos);
        return building != null && "bounty_board".equals(building.type())
                && building.status() != BuildingStatus.NEEDS_INSPECTION
                && building.status() != BuildingStatus.INFRASTRUCTURE_BLOCKED;
    }

    /** Invoked before native board copies the new offer to tracked GUIs. Only
     * selected town-pool entries qualify, not the board or its decree slots alone. */
    public static void onGenerated(BlockEntity board, ItemStack bounty) {
        if (!(board.getWorld() instanceof ServerWorld world) || bounty.isEmpty()
                || !BOUNTY.equals(Registries.ITEM.getId(bounty.getItem()))) return;
        var town = PlayerTownRegistry.get(world).findNearest(board.getPos(), 64).orElse(null);
        if (town == null) return;
        var data = TownSavedData.get(world, town.townId());
        if (!validBoard(world, board.getPos(), data) || !NativeData.isTownOffer(bounty)) return;
        var tag = bounty.getOrCreateNbt();
        // Preserve existing immutable identity if a provider ever re-adds an offer.
        if (tag.contains(BINDING)) return;
        var binding = new NbtCompound();
        binding.putUuid("Town", data.getTokenIdentity());
        binding.putString("Name", data.getTownName());
        tag.put(BINDING, binding);
        var display = bounty.getOrCreateSubNbt("display");
        NbtList lore = display.getList("Lore", 8);
        lore.add(NbtString.of(Text.Serializer.toJson(Text.literal("Town bounty: " + data.getTownName()))));
        lore.add(NbtString.of(Text.Serializer.toJson(Text.literal("Town reward: +1 Token, +1 Prosperity"))));
        display.put("Lore", lore);
    }

    /** Returns false only for a bound bounty at the wrong board/owner. Ordinary
     * bounties remain entirely native. Clear before each interaction and after it. */
    public static boolean beginRedemption(ServerPlayerEntity player, BlockPos pos, ItemStack stack) {
        endRedemption();
        var tag = stack.getNbt();
        if (!BOUNTY.equals(Registries.ITEM.getId(stack.getItem())) || tag == null || !tag.contains(BINDING)) return true;
        var binding = tag.getCompound(BINDING);
        var world = player.getServerWorld();
        var town = PlayerTownRegistry.get(world).getOwnedTown(player.getUuid()).orElse(null);
        var data = town == null ? null : TownSavedData.get(world, town.townId());
        if (data == null || !binding.containsUuid("Town") || !data.getTokenIdentity().equals(binding.getUuid("Town"))
                || !validBoard(world, pos, data) || player.squaredDistanceTo(pos.toCenterPos()) > 64.0) {
            player.sendMessage(Text.literal("Redeem this bounty at a registered board in its issuing town."), true);
            return false;
        }
        if (!player.getAbilities().creativeMode)
            REDEMPTION.set(new Redemption(player.getUuid(), data.getTokenIdentity(), world.getTime(),
                    world.getRegistryKey().getValue().toString(), pos.asLong()));
        return true;
    }

    public static void endRedemption() { REDEMPTION.remove(); }

    /** Native BoardBlock calls completion only after tryCashIn succeeds. */
    public static void onRedeemed(ServerPlayerEntity player, BlockEntity board) {
        var context = REDEMPTION.get();
        endRedemption();
        var world = player.getServerWorld();
        if (context == null || !context.player().equals(player.getUuid()) || context.time() != world.getTime()
                || !context.dimension().equals(world.getRegistryKey().getValue().toString())
                || context.board() != board.getPos().asLong() || board.getWorld() != world) return;
        var town = PlayerTownRegistry.get(world).getOwnedTown(player.getUuid()).orElse(null);
        if (town == null) return;
        var data = TownSavedData.get(world, town.townId());
        if (!context.town().equals(data.getTokenIdentity()) || !validBoard(world, board.getPos(), data)) return;
        data.addProsperity(1);
        data.addTownTokens(1);
        TownTokenService.claimPending(player, data);
        player.sendMessage(Text.literal("Town bounty bonus: +1 Prosperity, +1 Town Token."), true);
    }

    /** Lazy, bounded adapter to the installed provider's public Kotlin data
     * accessors. Never parse arbitrary NBT text or resolve classes per offer. */
    private static final class NativeData {
        private static final Access ACCESS = load();
        private record Access(Object companion, Method get, Method objectives, Method rewards, Method id) {}
        private static boolean warned;
        private static Access load() {
            try {
                Class<?> type = Class.forName("io.ejekta.bountiful.bounty.BountyData");
                Object companion = type.getField("Companion").get(null);
                Method get = companion.getClass().getMethod("get", ItemStack.class);
                Class<?> entry = Class.forName("io.ejekta.bountiful.bounty.BountyDataEntry");
                return new Access(companion, get, type.getMethod("getObjectives"), type.getMethod("getRewards"), entry.getMethod("getId"));
            } catch (ReflectiveOperationException | LinkageError e) {
                MCATowns.LOGGER.warn("Bountiful town-offer adapter unavailable", e);
                return null;
            }
        }
        static boolean isTownOffer(ItemStack stack) {
            if (ACCESS == null) return false;
            try {
                Object data = ACCESS.get().invoke(ACCESS.companion(), stack);
                var objectives = (List<?>) ACCESS.objectives().invoke(data);
                var rewards = (List<?>) ACCESS.rewards().invoke(data);
                if (objectives.isEmpty() || rewards.isEmpty()) return false;
                for (Object entry : rewards)
                    if (((String) ACCESS.id().invoke(entry)).startsWith("mcatowns_town_rew_")) return true;
                return false;
            } catch (ReflectiveOperationException | RuntimeException e) {
                if (!warned) { warned = true; MCATowns.LOGGER.warn("Could not inspect native town bounty", e); }
                return false;
            }
        }
    }
}
