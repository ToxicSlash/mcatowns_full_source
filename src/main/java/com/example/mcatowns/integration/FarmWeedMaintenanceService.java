package com.example.mcatowns.integration;

import com.example.mcatowns.town.BuildingStatus;
import com.example.mcatowns.town.PlayerTownRegistry;
import com.example.mcatowns.town.RegisteredTownBuilding;
import com.example.mcatowns.town.TownContext;
import com.example.mcatowns.town.TownSavedData;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight town-side maintenance for Immersive Weathering weeds.
 *
 * <p>This does not track unloaded time. The unloaded simulation belongs to Unloaded Activity.
 * We only cache which registered farm footprints are currently staffed and periodically remove
 * a very small number of weeds while those farms are loaded.</p>
 */
public final class FarmWeedMaintenanceService {
    private static final Identifier WEEDS_ID = new Identifier("immersive_weathering", "weeds");
    private static final long TOWN_TICK_INTERVAL = 200L;
    private static final long MAINTENANCE_INTERVAL_TICKS = 1_200L;
    private static final int SAMPLES_PER_FARM = 24;
    private static final int MAX_REMOVALS_PER_FARM = 2;
    private static final int MAX_VERTICAL_SAMPLE = 16;

    // Dimension identifiers repeat between integrated-server saves.
    // World identity keeps cached farms isolated across sessions.
    private static final Map<ServerWorld, Map<String, List<FarmArea>>> STAFFED_FARMS = new ConcurrentHashMap<>();
    private static final Set<ServerWorld> BOOTSTRAPPED_TOWNS = ConcurrentHashMap.newKeySet();
    private static final Map<ServerWorld, Map<java.util.UUID, WorkerFarm>> WORKER_FARMS = new ConcurrentHashMap<>();
    private static final Map<ServerWorld, Map<String, Set<java.util.UUID>>> TOWN_WORKERS = new ConcurrentHashMap<>();

    private record WorkerFarm(String townId, Set<BlockPos> soil) { }
    private record FarmStamp(TownSavedData data, long revision) { }
    private static final Map<ServerWorld, Map<String, FarmStamp>> FARM_STAMPS = new ConcurrentHashMap<>();

    // Preserve the old last-refreshed-town precedence for duplicated worker IDs
    // in malformed or transitional saves. The normal unique-worker case is cheap.
    private static boolean ownsCachedWorkerScopes(ServerWorld world, String townId) {
        var byTown = TOWN_WORKERS.get(world);
        var ids = byTown == null ? null : byTown.get(townId);
        if (ids == null || ids.isEmpty()) return true;
        var workers = WORKER_FARMS.get(world);
        if (workers == null) return false;
        for (var id : ids) {
            var current = workers.get(id);
            if (current == null || !townId.equals(current.townId())) return false;
        }
        return true;
    }

    /** Optional cross-mod API. The query never loads terrain or walks entities.
     * Unassigned farmers retain native MCA behaviour. Assigned farm workers
     * may weed only exact saved soil tiles, not the bounding rectangle. */
    public static boolean canWorkerWeed(ServerWorld world, java.util.UUID workerId, BlockPos soil) {
        bootstrapTowns(world);
        var workers = WORKER_FARMS.get(world);
        WorkerFarm assignment = workers == null ? null : workers.get(workerId);
        return assignment == null || assignment.soil().contains(soil);
    }

    private static void removeWorkerScopes(ServerWorld world, String townId) {
        var byTown = TOWN_WORKERS.get(world);
        var workers = WORKER_FARMS.get(world);
        if (byTown == null || workers == null) return;
        var previous = byTown.remove(townId);
        if (previous != null) for (var id : previous) {
            workers.computeIfPresent(id, (key, value) -> value.townId().equals(townId) ? null : value);
        }
    }

    private static void refreshWorkerScopes(ServerWorld world, String townId, TownSavedData data) {
        removeWorkerScopes(world, townId);
        var workers = WORKER_FARMS.computeIfAbsent(world, ignored -> new ConcurrentHashMap<>());
        Set<java.util.UUID> current = new java.util.HashSet<>();
        for (var building : data.getRegisteredBuildings()) {
            if (!"farm".equals(building.type())) continue;
            // No inferred rectangle for physical AI on legacy or invalid farms.
            Set<BlockPos> allowed = building.status() == BuildingStatus.ACTIVE || building.status() == BuildingStatus.UNDERSTAFFED
                    ? Set.copyOf(data.getBuildingFootprint(building.id())) : Set.of();
            for (var worker : building.workers()) if (data.getResidents().contains(worker)) {
                workers.put(worker, new WorkerFarm(townId, allowed));
                current.add(worker);
            }
        }
        if (!current.isEmpty()) TOWN_WORKERS.computeIfAbsent(world, ignored -> new ConcurrentHashMap<>())
                .put(townId, Set.copyOf(current));
    }

    /** New Cozy versions explicitly negotiate responsibility. Older versions
     * or disabled farming leave the standalone Towns fallback intact. */
    public static boolean usesPhysicalCozyWeeding() {
        return CozyCapability.active();
    }

    private static final class CozyCapability {
        private static final java.lang.reflect.Method METHOD = find();
        private static java.lang.reflect.Method find() {
            if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("adadv_cozy_addons")) return null;
            try {
                return Class.forName("dev.adadv.cozy.farming.TownFarmBridge").getMethod("ownsTownFarmWeeding");
            } catch (ReflectiveOperationException | LinkageError ignored) { return null; }
        }
        static boolean active() {
            if (METHOD == null) return false;
            try { return Boolean.TRUE.equals(METHOD.invoke(null)); }
            catch (ReflectiveOperationException | LinkageError ignored) { return false; }
        }
    }

    public static void clearWorld(ServerWorld world) {
        STAFFED_FARMS.remove(world);
        BOOTSTRAPPED_TOWNS.remove(world);
        WORKER_FARMS.remove(world);
        TOWN_WORKERS.remove(world);
        FARM_STAMPS.remove(world);
    }

    public static void removeTown(ServerWorld world, String townId) {
        var towns = STAFFED_FARMS.get(world);
        if (towns != null) towns.remove(townId);
        var stamps = FARM_STAMPS.get(world);
        if (stamps != null) stamps.remove(townId);
        removeWorkerScopes(world, townId);
    }

    private FarmWeedMaintenanceService() { }

    public static void refreshTown(ServerWorld world, TownContext context, TownSavedData data) {
        if (world == null || context == null || data == null) return;
        var stamps = FARM_STAMPS.computeIfAbsent(world, ignored -> new ConcurrentHashMap<>());
        var stamp = stamps.get(context.townId());
        long revision = data.farmCacheRevision();
        if (stamp != null && stamp.data() == data && stamp.revision() == revision) {
            if (!ownsCachedWorkerScopes(world, context.townId())) {
                refreshWorkerScopes(world, context.townId(), data);
            }
            return;
        }
        refreshWorkerScopes(world, context.townId(), data);
        List<FarmArea> farms = staffedFarms(data);
        Map<String, List<FarmArea>> byTown = STAFFED_FARMS.computeIfAbsent(world, ignored -> new ConcurrentHashMap<>());
        if (farms.isEmpty()) {
            byTown.remove(context.townId());
        } else {
            byTown.put(context.townId(), farms);
        }
        stamps.put(context.townId(), new FarmStamp(data, revision));
    }

    /** Returns only cached, already-known staffed farms intersecting this chunk. */
    public static List<FarmArea> staffedFarmsForChunk(ServerWorld world, ChunkPos chunkPos) {
        if (world == null || chunkPos == null) return List.of();
        bootstrapTowns(world);

        Map<String, List<FarmArea>> byTown = STAFFED_FARMS.get(world);
        if (byTown == null || byTown.isEmpty()) return List.of();

        int minX = chunkPos.getStartX();
        int maxX = minX + 15;
        int minZ = chunkPos.getStartZ();
        int maxZ = minZ + 15;
        List<FarmArea> result = new ArrayList<>();
        for (List<FarmArea> farms : byTown.values()) {
            for (FarmArea farm : farms) {
                if (farm.intersects(minX, maxX, minZ, maxZ)) result.add(farm);
            }
        }
        return List.copyOf(result);
    }

    public static void maintainLoadedFarms(ServerWorld world, TownContext context, TownSavedData data) {
        refreshTown(world, context, data);
        if (usesPhysicalCozyWeeding() || !world.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_MOB_GRIEFING)
                || !isMaintenanceTick(world, context)) return;

        Random random = world.random;
        Map<String, List<FarmArea>> byTown = STAFFED_FARMS.get(world);
        List<FarmArea> maintained = byTown == null ? List.of() : byTown.getOrDefault(context.townId(), List.of());
        for (FarmArea farm : maintained) {
            int removed = 0;
            for (int sample = 0; sample < SAMPLES_PER_FARM && removed < MAX_REMOVALS_PER_FARM; sample++) {
                BlockPos soil = farm.tiles().isEmpty() ? null : farm.tiles().get(random.nextInt(farm.tiles().size()));
                int x = soil == null ? randomCoordinate(random, farm.minX(), farm.maxX()) : soil.getX();
                int z = soil == null ? randomCoordinate(random, farm.minZ(), farm.maxZ()) : soil.getZ();
                int minY = Math.max(world.getBottomY(), farm.minY() - 1);
                int maxY = Math.min(world.getTopY() - 1, farm.maxY() + 2);
                maxY = Math.min(maxY, minY + MAX_VERTICAL_SAMPLE - 1);
                if (soil != null) {
                    minY = Math.max(world.getBottomY(), soil.getY() + 1);
                    maxY = minY;
                }

                for (int y = minY; y <= maxY; y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!world.isChunkLoaded(pos)) continue;
                    if (WEEDS_ID.equals(Registries.BLOCK.getId(world.getBlockState(pos).getBlock()))) {
                        world.setBlockState(pos, Blocks.AIR.getDefaultState(), 3);
                        removed++;
                        break;
                    }
                }
            }
        }
    }

    private static void bootstrapTowns(ServerWorld world) {
        if (!BOOTSTRAPPED_TOWNS.add(world)) return;
        PlayerTownRegistry registry = PlayerTownRegistry.get(world);
        for (TownContext context : registry.getAllContexts()) {
            refreshTown(world, context, TownSavedData.get(world, context.townId()));
        }
        // Native MCA villages also persist farm assignments. Their first UA
        // callback or farmer task can arrive before the periodic town tick.
        // Use the same eligibility and alias rules as TownManager.getTickContexts.
        // Do not load terrain or resurrect the saved state of a bound MCA alias.
        for (TownContext context : MCAIntegration.getAllKnownTowns(world)) {
            if (registry.getTownByMcaId(context.townId()).isEmpty()) {
                refreshTown(world, context, TownSavedData.get(world, context.townId()));
            }
        }
    }

    private static List<FarmArea> staffedFarms(TownSavedData data) {
        List<FarmArea> result = new ArrayList<>();
        for (RegisteredTownBuilding building : data.getRegisteredBuildings()) {
            if (!"farm".equals(building.type())) continue;
            if (building.status() != BuildingStatus.ACTIVE || building.workers().isEmpty()) continue;
            result.add(FarmArea.from(building, data.getBuildingFootprint(building.id())));
        }
        return List.copyOf(result);
    }

    private static boolean isMaintenanceTick(ServerWorld world, TownContext context) {
        long townTick = Math.floorDiv(world.getTime(), TOWN_TICK_INTERVAL);
        int maintenanceTownTicks = Math.max(1, (int) (MAINTENANCE_INTERVAL_TICKS / TOWN_TICK_INTERVAL));
        int phase = Math.floorMod(context.townId().hashCode(), maintenanceTownTicks);
        return Math.floorMod(townTick + phase, maintenanceTownTicks) == 0;
    }

    private static int randomCoordinate(Random random, int min, int max) {
        if (max <= min) return min;
        long span = (long) max - min + 1L;
        if (span <= Integer.MAX_VALUE) return min + random.nextInt((int) span);
        return min + random.nextInt(256);
    }

    public record FarmArea(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, List<BlockPos> tiles) {
        public FarmArea {
            tiles = List.copyOf(tiles);
        }

        public FarmArea(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
            this(minX, minY, minZ, maxX, maxY, maxZ, List.of());
        }

        static FarmArea from(RegisteredTownBuilding building, List<BlockPos> tiles) {
            return new FarmArea(
                    building.minPos().getX(), building.minPos().getY(), building.minPos().getZ(),
                    building.maxPos().getX(), building.maxPos().getY(), building.maxPos().getZ(), tiles);
        }

        public boolean containsSoil(BlockPos pos) {
            // Older saves have no geometry. Preserve bounded legacy behavior
            // until the next successful inspection supplies the real tiles.
            return tiles.isEmpty()
                    ? containsXZ(pos) && pos.getY() >= minY && pos.getY() <= maxY
                    : tiles.contains(pos);
        }

        public boolean containsXZ(BlockPos pos) {
            return pos.getX() >= minX && pos.getX() <= maxX && pos.getZ() >= minZ && pos.getZ() <= maxZ;
        }

        boolean intersects(int otherMinX, int otherMaxX, int otherMinZ, int otherMaxZ) {
            return maxX >= otherMinX && minX <= otherMaxX && maxZ >= otherMinZ && minZ <= otherMaxZ;
        }
    }
}
