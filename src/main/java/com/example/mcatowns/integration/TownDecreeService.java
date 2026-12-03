package com.example.mcatowns.integration;

import com.example.mcatowns.MCATowns;
import com.example.mcatowns.town.BuildingStatus;
import com.example.mcatowns.town.PlayerTownRegistry;
import com.example.mcatowns.town.TownRank;
import com.example.mcatowns.town.TownSavedData;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.server.world.ServerWorld;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

/** Native decree grants; no board themes, slot changes, or daily quotas. */
public final class TownDecreeService {
    private static final String PREFIX = "mcatowns_";
    private static final List<String> KINDS = List.of("community", "agriculture", "huntsman", "militia", "expedition", "scholar");
    private TownDecreeService() { }

    public static boolean isTownDecree(String id) {
        return id != null && id.startsWith(PREFIX) && KINDS.contains(id.substring(PREFIX.length()));
    }

    static String rewardDecree(String rewardId) {
        if (rewardId == null) return null;
        for (String kind : KINDS)
            if (rewardId.startsWith("mcatowns_town_rew_" + kind + "_")) return PREFIX + kind;
        return null;
    }

    private static boolean usable(TownSavedData data, String type) {
        return data.getRegisteredBuildings().stream().anyMatch(b -> type.equals(b.type())
                && b.status() != BuildingStatus.NEEDS_INSPECTION && b.status() != BuildingStatus.INFRASTRUCTURE_BLOCKED);
    }

    public static boolean eligible(TownSavedData data, String id) {
        if (!isTownDecree(id) || !usable(data, "bounty_board")) return false;
        return switch (id) {
            case "mcatowns_community" -> true;
            case "mcatowns_agriculture" -> usable(data, "farm");
            case "mcatowns_huntsman" -> data.getTownRank().unlocks(TownRank.CAMP);
            case "mcatowns_militia" -> usable(data, "guard_post") || usable(data, "barracks");
            case "mcatowns_expedition" -> data.getTownRank().unlocks(TownRank.HAMLET);
            case "mcatowns_scholar" -> usable(data, "scholar");
            default -> false;
        };
    }

    /** Called only when the existing blueprint snapshot opens. One physical native
     * decree per unlock per town lifetime. Full inventory defers until next opening. */
    public static void claimAvailable(ServerPlayerEntity player, TownSavedData data) {
        if (!PlayerTownRegistry.get(player.getServerWorld()).isOwner(data.getTownId(), player)
                || !FabricLoader.getInstance().isModLoaded("bountiful") || !FabricLoader.getInstance().isModLoaded("numismatics")
                || !data.hasBuilding("bounty_board")) return;
        var inventory = player.getInventory();
        for (String kind : KINDS) {
            String id = PREFIX + kind;
            if (data.hasClaimedDecree(id) || !eligible(data, id)) continue;
            int slot = -1;
            for (int i = 0; i < inventory.main.size(); i++)
                if (inventory.getStack(i).isEmpty()) { slot = i; break; }
            if (slot < 0) return;
            ItemStack decree = Native.create(id);
            if (decree == null || decree.isEmpty()) continue;
            if (!data.recordDecreeClaim(id)) continue;
            inventory.setStack(slot, decree);
            inventory.markDirty();
            player.sendMessage(Text.literal("New town decree: " + kind.substring(0, 1).toUpperCase(java.util.Locale.ROOT)
                    + kind.substring(1) + ". Place it in any of your Bounty Boards."), false);
        }
    }

    /** Filter only town-owned board generation. Ordinary decrees are never changed.
     * A custom decree found by other means cannot bypass town rank/building gates. */
    public static Set<?> filterBoardDecrees(BlockEntity board, Set<?> original) {
        if (!(board.getWorld() instanceof ServerWorld world)) return original;
        var data = BountifulIntegration.registeredBoard(world, board.getPos());
        if (data == null) return original;
        var filtered = new java.util.LinkedHashSet<Object>();
        for (Object decree : original) {
            String id = Native.id(decree);
            if (!isTownDecree(id) || eligible(data, id)) filtered.add(decree);
        }
        return filtered.size() == original.size() ? original : filtered;
    }

    private static final class Native {
        private record Access(Object content, Method list, Method id, Object creator, Method create) {}
        private static final Access ACCESS = load();
        private static boolean warned;
        private static Access load() {
            try {
                Class<?> content = Class.forName("io.ejekta.bountiful.content.BountifulContent");
                Class<?> decree = Class.forName("io.ejekta.bountiful.data.Decree");
                Class<?> item = Class.forName("io.ejekta.bountiful.content.DecreeItem");
                Object creator = item.getField("Companion").get(null);
                return new Access(content.getField("INSTANCE").get(null), content.getMethod("getDecrees"),
                        decree.getMethod("getId"), creator, creator.getClass().getMethod("create", String.class));
            } catch (ReflectiveOperationException | LinkageError e) {
                MCATowns.LOGGER.warn("Native Bountiful decree access unavailable", e);
                return null;
            }
        }
        static String id(Object decree) {
            if (ACCESS == null) return "";
            try { return (String) ACCESS.id().invoke(decree); }
            catch (ReflectiveOperationException | RuntimeException e) { warn(e); return ""; }
        }
        static ItemStack create(String id) {
            if (ACCESS == null) return null;
            try {
                // Verify actual loaded data on each rare grant, not a stale reload cache.
                var definitions = (List<?>) ACCESS.list().invoke(ACCESS.content());
                if (definitions.stream().noneMatch(d -> id.equals(id(d)))) return null;
                var stack = (ItemStack) ACCESS.create().invoke(ACCESS.creator(), id);
                return new Identifier("bountiful", "decree").equals(Registries.ITEM.getId(stack.getItem())) ? stack : null;
            } catch (ReflectiveOperationException | RuntimeException e) { warn(e); return null; }
        }
        static void warn(Exception e) {
            if (!warned) { warned = true; MCATowns.LOGGER.warn("Native decree operation failed", e); }
        }
    }
}
