package com.example.mcatowns.gametest;

import com.example.mcatowns.town.BuildingFootprint;
import com.example.mcatowns.town.FarmFieldScanner;
import com.example.mcatowns.town.TownBuildingService;
import com.example.mcatowns.town.TownSavedData;
import com.example.mcatowns.town.RegisteredTownBuilding;
import com.example.mcatowns.town.BuildingStatus;
import net.minecraft.nbt.NbtCompound;
import java.util.UUID;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.block.CropBlock;
import com.example.mcatowns.integration.MCAIntegration;
import net.minecraft.block.Blocks;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.HashSet;
import java.util.Set;

/** Real server-world fixtures. The test mod is not included in the production jar. */
public final class TownWorldGameTests implements FabricGameTest {
    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void specialistFeedbackSurvivesSnapshot(TestContext context) {
        var view = new com.example.mcatowns.network.VillagerTownView(UUID.randomUUID(),"Witness",2,"Blacksmith",
                true,false,false,0,List.of(),0,0,0,"",0,0,false,"","",0,false,"OFFER","",0,
                "Invitation unavailable.","Requires currency.","Make room in inventory.");
        var buf = new net.minecraft.network.PacketByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            view.write(buf);
            context.assertTrue(view.equals(com.example.mcatowns.network.VillagerTownView.read(buf))&&!buf.isReadable(),
                    "Specialist feedback must survive the snapshot exactly");
        } finally { buf.release(); }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void barracksPendingHireSurvivesSaveAndRefundsOnce(TestContext context) {
        var world = context.getWorld();
        var pos = context.getAbsolutePos(new BlockPos(2, 2, 2));
        var block = com.example.mcatowns.registry.ModBlocks.BARRACKS;
        world.setBlockState(pos, block.getDefaultState());
        var original = (com.example.mcatowns.blockentity.BarracksBlockEntity) world.getBlockEntity(pos);
        UUID owner = UUID.randomUUID();
        original.startSearch(world.getTime() + 1200L, owner, "fixture_missing_town", "minecraft:emerald", 7);
        var restored = new com.example.mcatowns.blockentity.BarracksBlockEntity(pos, block.getDefaultState());
        // Both calls must resolve against the mapped vanilla declaring type,
        // not an inherited/overridden method on a separately remapped addon class.
        ((net.minecraft.block.entity.BlockEntity) restored).readNbt(
                ((net.minecraft.block.entity.BlockEntity) original).createNbt());
        context.assertTrue(restored.isSearching() && restored.getHiringPlayer().equals(owner)
                && restored.getHiringTownId().equals("fixture_missing_town")
                && restored.getChargedCost() == 7 && restored.getHireReadyTick() == original.getHireReadyTick(),
                "Pending hire data must survive NBT");
        var box = new net.minecraft.util.math.Box(pos).expand(2);
        int before = world.getEntitiesByClass(net.minecraft.entity.ItemEntity.class, box,
                e -> e.getStack().isOf(net.minecraft.item.Items.EMERALD)).stream().mapToInt(e -> e.getStack().getCount()).sum();
        world.setBlockState(pos, Blocks.AIR.getDefaultState());
        context.assertTrue(!original.isSearching(), "Removed barracks must cancel pending hire");
        com.example.mcatowns.town.BarracksHireService.cancelSearch(world, pos, original);
        int after = world.getEntitiesByClass(net.minecraft.entity.ItemEntity.class, box,
                e -> e.getStack().isOf(net.minecraft.item.Items.EMERALD)).stream().mapToInt(e -> e.getStack().getCount()).sum();
        context.assertTrue(after - before == 7, "Offline refund must happen exactly once");
        context.assertTrue(com.example.mcatowns.town.TownResidentDetails.status(null, null).equals("Unloaded"),
                "Unloaded residents must not be shown as actively working");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void guardAffiliationAndNativeAttributes(TestContext context) {
        var roster = new com.example.mcatowns.town.TownGuardRosterSavedData();
        var id = UUID.randomUUID();
        context.assertTrue(roster.add("home", id) && !roster.add("other", id), "Guard cannot belong to two towns");
        var restored = com.example.mcatowns.town.TownGuardRosterSavedData.fromNbt(
                ((net.minecraft.world.PersistentState) roster).writeNbt(new NbtCompound()));
        context.assertTrue(restored.townOf(id).orElseThrow().equals("home") && restored.count("home") == 1,
                "Guard affiliation must survive persistence");
        restored.removeTown("home");
        context.assertTrue(restored.townOf(id).isEmpty() && restored.add("other", id), "Town removal must clear reverse roster");
        if (Boolean.getBoolean("town.test.mca")) {
            var guardId = new Identifier("guardvillagers", "guard");
            context.assertTrue(Registries.ENTITY_TYPE.containsId(guardId), "Installed Guard Villagers guard missing");
            var world = context.getWorld();
            var entity = Registries.ENTITY_TYPE.get(guardId).create(world);
            context.assertTrue(entity instanceof net.minecraft.entity.LivingEntity, "Native guard must be living");
            var guard = (net.minecraft.entity.LivingEntity) entity;
            context.assertTrue(com.example.mcatowns.integration.GuardVillagersIntegration.isGuardEntity(guard),
                    "Native guard identification failed");
            var data = TownSavedData.create();
            data.setProgressionCapacities(4, 0);
            context.assertTrue(data.addResident(guard.getUuid()), "Register native guard");
            var pos = context.getAbsolutePos(new BlockPos(2, 2, 2));
            context.assertTrue(data.registerBuilding("guard_post", pos), "Fixture guard post");
            guard.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
            context.assertTrue(world.spawnEntity(guard), "Spawn actual guard");
            try {
                var armour = net.minecraft.entity.attribute.EntityAttributes.GENERIC_ARMOR;
                double before = guard.getAttributeValue(armour);
                com.example.mcatowns.integration.GuardStatIntegration.applyTownDefenceBonuses(world, pos, data, 8);
                double after = guard.getAttributeValue(armour);
                context.assertTrue(Math.abs(after - before - 1.5) < 0.001, "Native guard defence bonus missing");
                com.example.mcatowns.integration.GuardStatIntegration.applyTownDefenceBonuses(world, pos, data, 8);
                context.assertTrue(guard.getAttributeValue(armour) == after, "Guard defence bonus stacked");
                com.example.mcatowns.integration.GuardStatIntegration.clearTownBonuses(guard);
                context.assertTrue(guard.getAttributeValue(armour) == before, "Guard bonus removal failed");
                System.out.println("TOWN_NATIVE_GUARD_OK base=" + before + " buff=" + after);
            } finally {
                guard.discard();
            }
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void banditReservationsAreSingleUse(TestContext context) {
        var saved = new com.example.mcatowns.town.TownBanditSavedData();
        var encounter = saved.reserveEncounter("town", com.example.mcatowns.town.BanditEncounterType.CAMP,
                context.getAbsolutePos(new BlockPos(2, 2, 2)), 1L, 1);
        context.assertTrue(encounter != null, "Reserve camp");
        context.assertTrue(!saved.recordEncounterMemberDeath("town", encounter.id()), "Unspawned reservation cannot be cleared by death");
        context.assertTrue(saved.markEncounterSpawned("town", encounter.id(), 2L, 2), "First materialisation");
        context.assertTrue(!saved.markEncounterSpawned("town", encounter.id(), 3L, 4), "Cannot materialise twice");
        var restored = com.example.mcatowns.town.TownBanditSavedData.fromNbt(
                ((net.minecraft.world.PersistentState) saved).writeNbt(new NbtCompound()));
        context.assertTrue(restored.getEncounter("town", encounter.id()).orElseThrow().remainingMembers() == 2,
                "Remaining members must persist");
        context.assertTrue(!restored.recordEncounterMemberDeath("town", encounter.id()), "First member not final");
        context.assertTrue(restored.recordEncounterMemberDeath("town", encounter.id()), "Second member clears camp");
        context.assertTrue(!restored.recordEncounterMemberDeath("town", encounter.id()), "Cleared reservation cannot be consumed twice");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void installedUnloadedActivityCatchUp(TestContext context) {
        if (!Boolean.getBoolean("town.test.mca")) { context.complete(); return; }
        var world = context.getWorld();
        var pos = context.getAbsolutePos(new BlockPos(2, 2, 2));
        context.assertTrue(com.example.mcatowns.integration.UnloadedActivityCompat.isUnloadedActivityLoaded(),
                "Real installed Unloaded Activity required");
        context.assertTrue(com.example.mcatowns.integration.UnloadedActivityCompat.isChunkSimulationEnabled(),
                "Installed UA simulation API and config must be available");
        int randomTickSpeed = world.getGameRules().getInt(net.minecraft.world.GameRules.RANDOM_TICK_SPEED);
        context.assertTrue(randomTickSpeed > 0, "Random ticks must be enabled for compatibility test");
        var chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        context.assertTrue(chunk != null, "Fixture chunk must be loaded");
        long before = com.example.mcatowns.integration.UnloadedActivityCompat.compatibilityProbeCallbacks();
        long beforeAttempts = com.example.mcatowns.integration.UnloadedActivityCompat.compatibilityProbeAttempts();
        context.assertTrue(com.example.mcatowns.integration.UnloadedActivityCompat.simulateChunkNow(24000L, world, chunk),
                "Call actual UA TimeMachine");
        long calls = com.example.mcatowns.integration.UnloadedActivityCompat.compatibilityProbeCallbacks() - before;
        long attempts = com.example.mcatowns.integration.UnloadedActivityCompat.compatibilityProbeAttempts() - beforeAttempts;
        context.assertTrue(calls == 1 && attempts > 0 && attempts <= 256,
                "UA hook must run exactly once with bounded work: " + calls + " / " + attempts);
        System.out.println("TOWN_UA_CATCHUP_OK callbacks=" + calls + " attempts=" + attempts);
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void standaloneFarmMaintenanceRespectsMobGriefing(TestContext context) {
        var weeds = Registries.BLOCK.getOrEmpty(new Identifier("immersive_weathering", "weeds"));
        if (weeds.isEmpty()) {
            context.assertTrue(!Boolean.getBoolean("town.test.mca"), "Installed weeds missing");
            context.complete();
            return;
        }
        var world = context.getWorld();
        var soil = context.getAbsolutePos(new BlockPos(2, 2, 2));
        var worker = UUID.randomUUID();
        String prefix = "fixture_standalone_weeding_" + worker + "_";
        long phase = Math.floorDiv(world.getTime(), 200L);
        String townId = java.util.stream.IntStream.range(0, 10).mapToObj(i -> prefix + i)
                .filter(id -> Math.floorMod(phase + id.hashCode(), 6L) == 0L).findFirst().orElseThrow();
        var town = new com.example.mcatowns.town.TownContext(townId, soil, soil, "player_created", false);
        var data = TownSavedData.create();
        data.setProgressionCapacities(4, 0);
        context.assertTrue(data.addResident(worker), "Fixture worker");
        var farm = new RegisteredTownBuilding(UUID.randomUUID(), "farm", 1, soil, soil, soil.east(),
                BuildingStatus.ACTIVE, 0, List.of(worker), 0, 12);
        context.assertTrue(data.registerBuilding(farm), "Fixture farm");
        data.setBuildingFootprint(farm.id(), List.of(soil));
        var rule = world.getGameRules().get(net.minecraft.world.GameRules.DO_MOB_GRIEFING);
        boolean previous = rule.get();
        try {
            context.setBlockState(new BlockPos(2, 2, 2), Blocks.FARMLAND);
            context.setBlockState(new BlockPos(3, 2, 2), Blocks.FARMLAND);
            world.setBlockState(soil.up(), weeds.get().getDefaultState());
            world.setBlockState(soil.east().up(), weeds.get().getDefaultState());
            context.assertTrue(!com.example.mcatowns.integration.FarmWeedMaintenanceService.usesPhysicalCozyWeeding(),
                    "Standalone fixture must retain fallback");
            rule.set(false, world.getServer());
            com.example.mcatowns.integration.FarmWeedMaintenanceService.maintainLoadedFarms(world, town, data);
            context.assertTrue(world.getBlockState(soil.up()).isOf(weeds.get()), "Mob griefing disabled must protect weeds");
            rule.set(true, world.getServer());
            com.example.mcatowns.integration.FarmWeedMaintenanceService.maintainLoadedFarms(world, town, data);
            context.assertTrue(world.getBlockState(soil.up()).isAir(), "Standalone fallback must maintain staffed field");
            context.assertTrue(world.getBlockState(soil.east().up()).isOf(weeds.get()), "Unregistered neighbouring soil must be untouched");
            // The excluded neighbour is inside the saved bounds, not merely outside the field.
            world.setBlockState(soil.up(), weeds.get().getDefaultState());
            data.replaceBuilding(farm.withStatus(BuildingStatus.INFRASTRUCTURE_BLOCKED));
            com.example.mcatowns.integration.FarmWeedMaintenanceService.maintainLoadedFarms(world, town, data);
            context.assertTrue(world.getBlockState(soil.up()).isOf(weeds.get()), "Blocked farm must not perform fallback maintenance");
            data.replaceBuilding(farm.withWorkers(List.of(), BuildingStatus.UNDERSTAFFED));
            com.example.mcatowns.integration.FarmWeedMaintenanceService.maintainLoadedFarms(world, town, data);
            context.assertTrue(world.getBlockState(soil.up()).isOf(weeds.get()), "Unstaffed farm must not perform fallback maintenance");
            System.out.println("TOWN_STANDALONE_WEED_OK");
        } finally {
            rule.set(previous, world.getServer());
            com.example.mcatowns.integration.FarmWeedMaintenanceService.removeTown(world, townId);
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void cozyWorkerAssignmentScope(TestContext context) {
        var world = context.getWorld();
        var soil = context.getAbsolutePos(new BlockPos(2, 2, 2));
        var worker = UUID.randomUUID();
        var outsider = UUID.randomUUID();
        var town = new com.example.mcatowns.town.TownContext("fixture_cozy_scope_" + worker, soil, soil, "player_created", false);
        var data = TownSavedData.create();
        data.setProgressionCapacities(4, 0);
        context.assertTrue(data.addResident(worker), "Fixture worker");
        var farm = new RegisteredTownBuilding(UUID.randomUUID(), "farm", 1, soil, soil, soil.add(2, 1, 2),
                BuildingStatus.ACTIVE, 0, List.of(worker), 0, 12);
        context.assertTrue(data.registerBuilding(farm), "Fixture farm");
        data.setBuildingFootprint(farm.id(), List.of(soil, soil.east(), soil.south().up()));
        try {
            com.example.mcatowns.integration.FarmWeedMaintenanceService.refreshTown(world, town, data);
            context.assertTrue(com.example.mcatowns.integration.FarmWeedMaintenanceService.canWorkerWeed(world, worker, soil),
                    "Assigned worker may weed registered soil");
            context.assertTrue(!com.example.mcatowns.integration.FarmWeedMaintenanceService.canWorkerWeed(world, worker, soil.add(2, 0, 2)),
                    "Assigned worker must not weed bounding rectangle or neighbouring fields");
            context.assertTrue(com.example.mcatowns.integration.FarmWeedMaintenanceService.canWorkerWeed(world, outsider, soil.add(2, 0, 2)),
                    "Unassigned natural farmer must retain native behaviour");
            var restored = TownSavedData.fromNbt(((net.minecraft.world.PersistentState) data).writeNbt(new NbtCompound()));
            com.example.mcatowns.integration.FarmWeedMaintenanceService.removeTown(world, town.townId());
            com.example.mcatowns.integration.FarmWeedMaintenanceService.refreshTown(world, town, restored);
            context.assertTrue(com.example.mcatowns.integration.FarmWeedMaintenanceService.canWorkerWeed(world, worker, soil.south().up())
                    && !com.example.mcatowns.integration.FarmWeedMaintenanceService.canWorkerWeed(world, worker, soil.south()),
                    "Saved worker scope must preserve exact vertical geometry after cache rebuild");
            var chunk = new net.minecraft.util.math.ChunkPos(soil);
            context.assertTrue(com.example.mcatowns.integration.FarmWeedMaintenanceService.staffedFarmsForChunk(world, chunk)
                    .stream().anyMatch(area -> area.containsSoil(soil) && !area.containsSoil(soil.south())),
                    "Unloaded Activity must receive the rebuilt exact staffed footprint");
            restored.setBuildingFootprint(farm.id(), List.of());
            com.example.mcatowns.integration.FarmWeedMaintenanceService.refreshTown(world, town, restored);
            context.assertTrue(!com.example.mcatowns.integration.FarmWeedMaintenanceService.canWorkerWeed(world, worker, soil),
                    "Unknown legacy geometry must not authorise physical worker AI");
            restored.setBuildingFootprint(farm.id(), List.of(soil, soil.east(), soil.south().up()));
            restored.replaceBuilding(farm.withStatus(BuildingStatus.UNDERSTAFFED));
            com.example.mcatowns.integration.FarmWeedMaintenanceService.refreshTown(world, town, restored);
            context.assertTrue(com.example.mcatowns.integration.FarmWeedMaintenanceService.canWorkerWeed(world, worker, soil),
                    "An assigned worker on an understaffed farm still has its exact physical scope");
            restored.replaceBuilding(farm.withStatus(BuildingStatus.INFRASTRUCTURE_BLOCKED));
            com.example.mcatowns.integration.FarmWeedMaintenanceService.refreshTown(world, town, restored);
            context.assertTrue(!com.example.mcatowns.integration.FarmWeedMaintenanceService.canWorkerWeed(world, worker, soil),
                    "Blocked farm cannot supply physical work");
            com.example.mcatowns.integration.FarmWeedMaintenanceService.refreshTown(world, town, data);
            data.replaceBuilding(farm.withWorkers(List.of(), BuildingStatus.UNDERSTAFFED));
            com.example.mcatowns.integration.FarmWeedMaintenanceService.refreshTown(world, town, data);
            context.assertTrue(com.example.mcatowns.integration.FarmWeedMaintenanceService.canWorkerWeed(world, worker, soil.add(2, 0, 2)),
                    "Unassignment must remove scope immediately");
            data.replaceBuilding(farm);
            com.example.mcatowns.integration.FarmWeedMaintenanceService.refreshTown(world, town, data);
            data.removeResident(worker);
            com.example.mcatowns.integration.FarmWeedMaintenanceService.refreshTown(world, town, data);
            context.assertTrue(com.example.mcatowns.integration.FarmWeedMaintenanceService.canWorkerWeed(world, worker, soil.add(2, 0, 2)),
                    "Departed resident must not retain a worker scope");
            com.example.mcatowns.integration.FarmWeedMaintenanceService.removeTown(world, town.townId());
            context.assertTrue(com.example.mcatowns.integration.FarmWeedMaintenanceService.canWorkerWeed(world, worker, soil.add(2, 0, 2)),
                    "Deleted town must not retain a worker scope");
            System.out.println("TOWN_FARM_SCOPE_LIFECYCLE_OK");
        } finally {
            com.example.mcatowns.integration.FarmWeedMaintenanceService.removeTown(world, town.townId());
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void weedMaintenanceUsesRealFarmTiles(TestContext context) {
        var soil = context.getAbsolutePos(new BlockPos(2, 2, 2));
        var area = new com.example.mcatowns.integration.FarmWeedMaintenanceService.FarmArea(
                soil.getX(), soil.getY(), soil.getZ(), soil.getX() + 2, soil.getY() + 2, soil.getZ() + 2,
                List.of(soil, soil.east(), soil.south().up()));
        context.assertTrue(area.containsSoil(soil) && area.containsSoil(soil.south().up()), "Real stepped farm tiles");
        context.assertTrue(!area.containsSoil(soil.east(2).south(2)) && !area.containsSoil(soil.up()),
                "Exclude courtyard and other elevations within bounding rectangle");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void compactFootprintPacketRoundTrip(TestContext context) {
        var origin = new BlockPos(-29000000, -50, 29000000);
        var cells = new java.util.ArrayList<BlockPos>();
        for (int x = 0; x < 64; x++) for (int z = 0; z < 32; z++)
            cells.add(origin.add(x, (x + z) % 3, z));
        var compact = new net.minecraft.network.PacketByteBuf(io.netty.buffer.Unpooled.buffer());
        var legacy = new net.minecraft.network.PacketByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            com.example.mcatowns.network.FootprintPacketCodec.write(compact, cells);
            legacy.writeCollection(cells, net.minecraft.network.PacketByteBuf::writeBlockPos);
            int compactBytes = compact.readableBytes(), legacyBytes = legacy.readableBytes();
            context.assertTrue(compactBytes < legacyBytes / 2, "Dense footprint packet not compact");
            var restored = com.example.mcatowns.network.FootprintPacketCodec.read(compact);
            context.assertTrue(restored.equals(cells) && !compact.isReadable(), "Compact footprint changed coordinates");
            var geometry = BuildingFootprint.geometry(restored);
            context.assertTrue(geometry.edges().equals(BuildingFootprint.boundary(cells))
                    && geometry.contains(origin.getX(), origin.getZ())
                    && !geometry.contains(origin.getX() - 1, origin.getZ()), "Cached boundary or hit detection differs");
            for (var sample : List.of(List.<BlockPos>of(), List.of(origin),
                    List.of(origin, origin.add(-300, 20, 250)),
                    List.of(origin, new BlockPos(29000000, 300, -29000000)))) {
                compact.clear();
                com.example.mcatowns.network.FootprintPacketCodec.write(compact, sample);
                context.assertTrue(com.example.mcatowns.network.FootprintPacketCodec.read(compact).equals(sample)
                        && !compact.isReadable(), "Wide/empty footprint failed round trip");
            }
            compact.clear();
            compact.writeVarInt(2049);
            boolean rejected = false;
            try { com.example.mcatowns.network.FootprintPacketCodec.read(compact); }
            catch (IllegalArgumentException expected) { rejected = true; }
            context.assertTrue(rejected, "Oversized footprint must be rejected");
            System.out.println("TOWN_FOOTPRINT_PACKET_SCALE cells=2048 legacy_bytes=" + legacyBytes + " compact_bytes=" + compactBytes);
        } finally {
            compact.release();
            legacy.release();
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void townSchedulingCoversEveryTownExactlyOnce(TestContext context) {
        for (int count : new int[]{0, 1, 2, 19, 20, 21, 67, 1024, 10000}) {
            int next = 0;
            int peak = 0;
            for (int phase = 0; phase < com.example.mcatowns.town.TownTickSchedule.SLICES; phase++) {
                var slice = com.example.mcatowns.town.TownTickSchedule.slice(count, phase);
                context.assertTrue(slice.from() == next && slice.to() >= next, "Slice overlaps or misses towns");
                peak = Math.max(peak, slice.to() - slice.from());
                next = slice.to();
            }
            context.assertTrue(next == count && peak == (count + 19) / 20, "Unbalanced schedule for " + count);
            if (count == 1024) System.out.println("TOWN_SCHEDULE_SCALE towns=" + count + " peak_towns_per_tick=" + peak);
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void tradeLinkScaleAndParity(TestContext context) {
        var towns = new java.util.ArrayList<com.example.mcatowns.town.TownContext>();
        var data = new java.util.HashMap<String, TownSavedData>();
        // Sparse 32 x 32 towns with no link inside 256 blocks: worst-case
        // reference scan visits every eligible town, index visits neighbors.
        for (int i = 0; i < 1024; i++) {
            var p = new BlockPos((i % 32 - 16) * 400, 64, (i / 32 - 16) * 400);
            String id = "scale_" + i;
            towns.add(new com.example.mcatowns.town.TownContext(id, p, p, "player_created", false));
            var saved = TownSavedData.create();
            saved.setDetectedTradingPostBuildings(1);
            data.put(id, saved);
        }
        boolean[] expected = new boolean[towns.size()];
        long start = System.nanoTime();
        for (int i = 0; i < towns.size(); i++) {
            var town = towns.get(i);
            expected[i] = com.example.mcatowns.town.TownTradeSystem.hasLinkedTradingPost(town, data.get(town.townId()), towns, data, 256);
        }
        long reference = System.nanoTime() - start;
        start = System.nanoTime();
        var index = new com.example.mcatowns.town.TownTradeSystem.LinkIndex(towns, data, 256);
        for (int i = 0; i < towns.size(); i++) {
            var town = towns.get(i);
            context.assertTrue(expected[i] == index.hasLink(town, data.get(town.townId())), "Indexed trading links must match reference");
        }
        long indexed = System.nanoTime() - start;
        System.out.println("TOWN_TRADE_SCALE towns=1024 reference_ns=" + reference + " index_build_and_query_ns=" + indexed);
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void installedMcaAndFarmRegistry(TestContext context) {
        if (Boolean.getBoolean("town.test.mca")) {
            context.assertTrue(MCAIntegration.isMcaLoaded(), "MCA must be installed for the integration suite");
            context.assertTrue(Registries.ITEM.containsId(new Identifier("mca", "blueprint")),
                    "MCA blueprint must be registered");
            for (var id : Registries.BLOCK.getIds()) {
                var block = Registries.BLOCK.get(id);
                if (!id.getNamespace().equals("minecraft") && (block instanceof FarmlandBlock || block instanceof CropBlock)) {
                    System.out.println("TOWN_INSTALLED_FARM_BLOCK " + id);
                }
            }
            // Check installed CropBlock implementations using the same scanner as registration.
            BlockPos soil = new BlockPos(2, 2, 2);
            context.setBlockState(soil.down(), Blocks.DIRT);
            context.setBlockState(soil, Blocks.FARMLAND);
            int verified = 0;
            for (var id : Registries.BLOCK.getIds()) {
                var block = Registries.BLOCK.get(id);
                if (id.getNamespace().equals("minecraft") || !(block instanceof CropBlock)) continue;
                var state = block.getDefaultState();
                BlockPos absolute = context.getAbsolutePos(soil.up());
                if (!state.canPlaceAt(context.getWorld(), absolute)) continue;
                context.setBlockState(soil.up(), state);
                var result = FarmFieldScanner.scan(context.getWorld(), context.getAbsolutePos(soil));
                boolean weed = id.equals(new Identifier("immersive_weathering", "weeds"));
                context.assertTrue(result.crops() == (weed ? 0 : 1), "Incorrect crop contribution: " + id);
                context.setBlockState(soil.up(), Blocks.AIR);
                if (!weed) verified++;
                System.out.println((weed ? "TOWN_WEED_EXCLUDED " : "TOWN_INSTALLED_CROP_OK ") + id);
            }
            context.assertTrue(verified > 0, "No installed farmland-compatible crop was exercised");
            int soilTypes = 0;
            for (var id : Registries.BLOCK.getIds()) {
                var block = Registries.BLOCK.get(id);
                if (id.getNamespace().equals("minecraft") || !(block instanceof FarmlandBlock)) continue;
                context.setBlockState(soil, block.getDefaultState());
                context.setBlockState(soil.up(), Blocks.WHEAT);
                var result = FarmFieldScanner.scan(context.getWorld(), context.getAbsolutePos(soil));
                context.assertTrue(result.tiles().size() == 1 && result.crops() == 1,
                        "Installed farmland not detected: " + id);
                context.setBlockState(soil.up(), Blocks.AIR);
                soilTypes++;
                System.out.println("TOWN_INSTALLED_SOIL_OK " + id);
            }
            context.assertTrue(soilTypes > 0, "No installed farmland variants exercised");
            System.out.println("TOWN_MCA_WORLD_OK " + verified);
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void irrigatedAndPathedFarm(TestContext context) {
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= 6; z++) {
                context.setBlockState(new BlockPos(x, 1, z), Blocks.DIRT);
                if (x == 2) {
                    context.setBlockState(new BlockPos(x, 2, z), Blocks.WATER);
                } else if (x == 4) {
                    context.setBlockState(new BlockPos(x, 2, z), Blocks.DIRT_PATH);
                } else {
                    context.setBlockState(new BlockPos(x, 2, z), Blocks.FARMLAND);
                    context.setBlockState(new BlockPos(x, 3, z), Blocks.WHEAT);
                }
            }
        }
        for (BlockPos seed : Set.of(new BlockPos(1, 3, 1), new BlockPos(5, 2, 6))) {
            var field = FarmFieldScanner.scan(context.getWorld(), context.getAbsolutePos(seed));
            context.assertTrue(field.valid(), "Field should meet the 12 crop minimum");
            context.assertTrue(field.crops() == 18, "Expected all 18 planted tiles, got " + field.crops());
            context.assertTrue(field.tiles().size() == 18, "Expected all 18 farmland positions");
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void fenceSeparatesFields(TestContext context) {
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 6; z++) {
                context.setBlockState(new BlockPos(x, 1, z), Blocks.DIRT);
                if (x == 2) {
                    context.setBlockState(new BlockPos(x, 2, z), Blocks.WATER);
                    context.setBlockState(new BlockPos(x, 3, z), Blocks.OAK_FENCE);
                } else {
                    context.setBlockState(new BlockPos(x, 2, z), Blocks.FARMLAND);
                    context.setBlockState(new BlockPos(x, 3, z), Blocks.WHEAT);
                }
            }
        }
        var field = FarmFieldScanner.scan(context.getWorld(), context.getAbsolutePos(new BlockPos(1, 3, 1)));
        context.assertTrue(field.crops() == 6, "Fence must prevent joining adjacent fields");
        context.assertFalse(field.valid(), "Six planted tiles cannot register a farm");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void rectangleWallsIgnoreRoofOverhang(TestContext context) {
        Set<BlockPos> interior = new HashSet<>();
        for (int x = 2; x <= 4; x++) for (int z = 2; z <= 4; z++) interior.add(new BlockPos(x, 2, z));
        assertRoom(context, interior, new BlockPos(3, 2, 3), 12);
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void concaveWallsIgnoreRoofOverhang(TestContext context) {
        Set<BlockPos> interior = new HashSet<>();
        for (int x = 2; x <= 5; x++) {
            for (int z = 2; z <= 5; z++) {
                if (x < 4 || z > 3) interior.add(new BlockPos(x, 2, z));
            }
        }
        assertRoom(context, interior, new BlockPos(2, 2, 4), 16);
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void uShapeWithCourtyard(TestContext context) {
        Set<BlockPos> interior = new HashSet<>();
        for (int x = 2; x <= 6; x++) for (int z = 2; z <= 5; z++) {
            if (x < 4 || x > 5 || z == 5) interior.add(new BlockPos(x, 2, z));
        }
        assertRoom(context, interior, new BlockPos(2, 2, 3), 24);
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void doorAndWindowDoNotExtendOutline(TestContext context) {
        Set<BlockPos> interior = new HashSet<>();
        for (int x = 2; x <= 4; x++) for (int z = 2; z <= 4; z++) interior.add(new BlockPos(x, 2, z));
        assertRoom(context, interior, new BlockPos(3, 2, 3), 12, true);
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void staircaseConnectsSplitLevelRooms(TestContext context) {
        stairHouse(context, 1, false);
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void staircaseConnectsMultipleSteps(TestContext context) {
        stairHouse(context, 3, false);
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void openStaircaseDoesNotInventExteriorWalls(TestContext context) {
        stairHouse(context, 1, true);
    }

    private static void stairHouse(TestContext context, int rise, boolean open) {
        int high = 2 + rise;
        int end = 7 + rise;
        int roof = high + 2;
        var stair = Blocks.OAK_STAIRS.getDefaultState()
                .with(net.minecraft.block.StairsBlock.FACING, Direction.EAST);
        Set<BlockPos> expected = new HashSet<>();
        for (int x = -1; x <= end + 1; x++) for (int z = -1; z <= 5; z++) {
            context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            context.setBlockState(new BlockPos(x, roof, z), Blocks.OAK_PLANKS);
        }
        for (int x = 0; x <= end; x++) for (int z = 0; z <= 4; z++) {
            if (x == 0 || x == end || z == 0 || z == 4) {
                if (open && x == end && z == 2) continue;
                for (int y = 2; y < roof; y++) context.setBlockState(new BlockPos(x, y, z), Blocks.STONE_BRICKS);
            } else {
                int floorY = 2 + Math.min(rise, Math.max(0, x - 3));
                for (int y = 2; y < floorY; y++) {
                    if (x >= 4 && x < 4 + rise && y == floorY - 1)
                        context.setBlockState(new BlockPos(x, y, z), stair);
                    else context.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
                }
                expected.add(context.getAbsolutePos(new BlockPos(x, floorY, z)));
            }
        }
        var world = context.getWorld();
        BlockPos lower = context.getAbsolutePos(new BlockPos(2, 2, 2));
        BlockPos upper = context.getAbsolutePos(new BlockPos(end - 1, high, 2));
        var a = TownBuildingService.describeDetectedStructure(world, lower);
        var b = TownBuildingService.describeDetectedStructure(world, upper);
        if (open) {
            context.assertTrue(a.isEmpty() || a.get().footprint().isEmpty(), "Open stairs invented a closed lower outline");
            context.assertTrue(b.isEmpty() || b.get().footprint().isEmpty(), "Open stairs invented a closed upper outline");
        } else {
            var first = a.orElseThrow();
            var second = b.orElseThrow();
            context.assertTrue(first.enclosed() && second.enclosed(), "Stair-linked rooms must be enclosed");
            context.assertTrue(new HashSet<>(first.footprint()).equals(expected), "Lower seed missed steps or included roof: " + first.footprint());
            context.assertTrue(new HashSet<>(second.footprint()).equals(expected), "Upper seed differs from lower seed: " + second.footprint());
            context.assertTrue(first.max().getY() - first.min().getY() == rise, "Wrong stair bounds");
            context.assertTrue(BuildingFootprint.boundary(first.footprint()).size() == 2 * (end - 1 + 3),
                    "Wrong outer wall perimeter");
            var saved = TownSavedData.create();
            var home = RegisteredTownBuilding.legacy("residence", first.anchor());
            context.assertTrue(saved.registerBuilding(home), "Register stair-linked home");
            saved.setBuildingFootprint(home.id(), first.footprint());
            context.assertTrue(TownBuildingService.overlapsRegisteredStructure(world, saved, second.footprint(), null),
                    "Other stair landing must not register a duplicate");
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void ladderConnectedFloorsShareOneOutline(TestContext context) {
        verticalHouse(context, true);
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void stackedSeparateRoomsDoNotMerge(TestContext context) {
        verticalHouse(context, false);
    }

    private static void verticalHouse(TestContext context, boolean connected) {
        // Lower 3x3 room; upper 4x3 room with its own wider wall line.
        // Both have floor/roof overhangs that are not interior cells.
        for (int x = -1; x <= 6; x++) for (int z = -1; z <= 5; z++) {
            context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            context.setBlockState(new BlockPos(x, 4, z), Blocks.OAK_PLANKS);
            context.setBlockState(new BlockPos(x, 7, z), Blocks.OAK_PLANKS);
        }
        for (int y : new int[]{2, 5}) {
            int maxX = y == 2 ? 4 : 5;
            for (int x = 0; x <= maxX; x++) for (int z = 0; z <= 4; z++) {
                if (x == 0 || x == maxX || z == 0 || z == 4) {
                    context.setBlockState(new BlockPos(x, y, z), Blocks.STONE_BRICKS);
                    context.setBlockState(new BlockPos(x, y + 1, z), Blocks.STONE_BRICKS);
                }
            }
        }
        if (connected) {
            // Ladder facing east is supported by the west wall. The floor
            // hole at y=4 contains the same continuous ladder.
            context.setBlockState(new BlockPos(0, 4, 2), Blocks.STONE_BRICKS);
            var ladder = Blocks.LADDER.getDefaultState().with(net.minecraft.block.LadderBlock.FACING, Direction.EAST);
            for (int y = 2; y <= 5; y++) context.setBlockState(new BlockPos(1, y, 2), ladder);
        }
        var world = context.getWorld();
        Set<BlockPos> lower = new HashSet<>();
        Set<BlockPos> upper = new HashSet<>();
        for (int x = 1; x <= 3; x++) for (int z = 1; z <= 3; z++)
            lower.add(context.getAbsolutePos(new BlockPos(x, 2, z)));
        for (int x = 1; x <= 4; x++) for (int z = 1; z <= 3; z++)
            upper.add(context.getAbsolutePos(new BlockPos(x, 5, z)));
        Set<BlockPos> both = new HashSet<>(lower);
        both.addAll(upper);
        var first = TownBuildingService.describeDetectedStructure(world,
                context.getAbsolutePos(new BlockPos(2, 2, 2))).orElseThrow();
        var second = TownBuildingService.describeDetectedStructure(world,
                context.getAbsolutePos(new BlockPos(2, 5, 2))).orElseThrow();
        context.assertTrue(first.enclosed() && second.enclosed(), "Both floors must be enclosed");
        context.assertTrue(new HashSet<>(first.footprint()).equals(connected ? both : lower),
                "Wrong lower floor geometry: " + first.footprint());
        context.assertTrue(new HashSet<>(second.footprint()).equals(connected ? both : upper),
                "Wrong upper floor geometry: " + second.footprint());
        context.assertTrue(BuildingFootprint.boundary(first.footprint()).size() == (connected ? 14 : 12),
                "Projected wall outline must exclude overhangs");
        context.assertTrue(first.max().getY() - first.min().getY() == (connected ? 3 : 0), "Incorrect vertical bounds");
        var saved = TownSavedData.create();
        var home = RegisteredTownBuilding.legacy("residence", first.anchor());
        context.assertTrue(saved.registerBuilding(home), "Register lower room");
        saved.setBuildingFootprint(home.id(), first.footprint());
        context.assertTrue(TownBuildingService.overlapsRegisteredStructure(world, saved, second.footprint(), null) == connected,
                "Only ladder-connected floors should be the same registered building");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void residenceRequiresBedInsideItsOwnWalls(TestContext context) {
        for (int x = 0; x <= 8; x++) for (int z = 0; z <= 4; z++) {
            context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            context.setBlockState(new BlockPos(x, 4, z), Blocks.OAK_PLANKS);
            if (x == 0 || x == 4 || x == 8 || z == 0 || z == 4) {
                context.setBlockState(new BlockPos(x, 2, z), Blocks.STONE_BRICKS);
                context.setBlockState(new BlockPos(x, 3, z), Blocks.STONE_BRICKS);
            }
        }
        var bed = Blocks.RED_BED.getDefaultState().with(net.minecraft.block.BedBlock.FACING, Direction.SOUTH);
        context.setBlockState(new BlockPos(1, 2, 1), bed);
        context.setBlockState(new BlockPos(1, 2, 2), bed.with(net.minecraft.block.BedBlock.PART, net.minecraft.block.enums.BedPart.HEAD));
        var world = context.getWorld();
        var left = context.getAbsolutePos(new BlockPos(2, 2, 2));
        var right = context.getAbsolutePos(new BlockPos(6, 2, 2));
        context.assertTrue(TownBuildingService.residenceFootprint(world, left).size() == 9, "Bed-owning room must qualify");
        context.assertTrue(TownBuildingService.residenceFootprint(world, right).isEmpty(), "Neighbouring bed must not qualify");
        var residence = com.example.mcatowns.town.TownBuildingDefinition.get("residence");
        var unmet = TownBuildingService.furnitureRequirementLines(world, right, residence, false);
        context.assertTrue(unmet.get(0).state() == 1 && unmet.get(1).state() == 1 && unmet.get(2).state() == -1,
                "Inspection must explain missing bed in its own room: " + unmet);
        placeDoor(context, new BlockPos(4, 2, 2), false);
        context.assertTrue(TownBuildingService.residenceFootprint(world, right).size() == 21, "Connected room shares the bed");
        context.assertTrue(TownBuildingService.furnitureRequirementLines(world, right, residence, true).stream()
                .allMatch(line -> line.state() == 1), "Connected bed must satisfy feedback too");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void connectedRoomsIgnoreExteriorDoorAndRoof(TestContext context) {
        partitionedHouse(context, true);
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void unconnectedRoomsRemainSeparate(TestContext context) {
        partitionedHouse(context, false);
    }

    private static void partitionedHouse(TestContext context, boolean connected) {
        for (int x = -1; x <= 9; x++) for (int z = -1; z <= 5; z++) {
            context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            context.setBlockState(new BlockPos(x, 4, z), Blocks.OAK_PLANKS);
        }
        for (int x = 0; x <= 8; x++) for (int z = 0; z <= 4; z++) {
            if (x == 0 || x == 4 || x == 8 || z == 0 || z == 4) {
                context.setBlockState(new BlockPos(x, 2, z), Blocks.STONE_BRICKS);
                context.setBlockState(new BlockPos(x, 3, z), Blocks.STONE_BRICKS);
            }
        }
        placeDoor(context, new BlockPos(0, 2, 2), true);
        if (connected) placeDoor(context, new BlockPos(4, 2, 2), false);
        var world = context.getWorld();
        for (int startX : new int[]{2, 6}) {
            var structure = TownBuildingService.describeDetectedStructure(world,
                    context.getAbsolutePos(new BlockPos(startX, 2, 2))).orElseThrow();
            Set<BlockPos> expected = new HashSet<>();
            int min = connected ? 1 : startX - 1;
            int max = connected ? 7 : startX + 1;
            for (int x = min; x <= max; x++) for (int z = 1; z <= 3; z++) {
                expected.add(context.getAbsolutePos(new BlockPos(x, 2, z)));
            }
            context.assertTrue(structure.enclosed(), "Room must be enclosed");
            context.assertTrue(expected.equals(new HashSet<>(structure.footprint())),
                    "Room grouping or exterior roof boundary incorrect: " + structure.footprint().size());
            context.assertTrue(BuildingFootprint.boundary(structure.footprint()).size() == (connected ? 20 : 12),
                    "Incorrect external wall perimeter");
            if (startX == 2) {
                var saved = TownSavedData.create();
                var home = RegisteredTownBuilding.legacy("residence", context.getAbsolutePos(new BlockPos(2, 2, 2)));
                context.assertTrue(saved.registerBuilding(home), "Fixture home registration");
                saved.setBuildingFootprint(home.id(), structure.footprint());
                var other = TownBuildingService.describeDetectedStructure(world,
                        context.getAbsolutePos(new BlockPos(6, 2, 2))).orElseThrow();
                context.assertTrue(TownBuildingService.overlapsRegisteredStructure(world, saved, other.footprint(), null) == connected,
                        "Only the same connected residence should overlap");
            }
        }
        context.complete();
    }

    private static void placeDoor(TestContext context, BlockPos pos, boolean open) {
        var state = Blocks.OAK_DOOR.getDefaultState()
                .with(net.minecraft.block.DoorBlock.FACING, Direction.EAST)
                .with(net.minecraft.block.DoorBlock.OPEN, open);
        context.setBlockState(pos, state);
        context.setBlockState(pos.up(), state.with(net.minecraft.block.DoorBlock.HALF,
                net.minecraft.block.enums.DoubleBlockHalf.UPPER));
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void furnishedRoomKeepsWallFootprint(TestContext context) {
        Set<BlockPos> interior = new HashSet<>();
        for (int x = 2; x <= 5; x++) for (int z = 2; z <= 5; z++) interior.add(new BlockPos(x, 2, z));
        assertRoom(context, interior, new BlockPos(3, 2, 3), 16, false, true);
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void registeredFarmSaveDataAndDuplicateGuard(TestContext context) {
        for (int x = 1; x <= 6; x++) for (int z = 1; z <= 3; z++) {
            context.setBlockState(new BlockPos(x, 1, z), Blocks.DIRT);
            context.setBlockState(new BlockPos(x, 2, z), Blocks.FARMLAND);
            context.setBlockState(new BlockPos(x, 3, z), Blocks.WHEAT);
        }
        var world = context.getWorld();
        var field = FarmFieldScanner.scan(world, context.getAbsolutePos(new BlockPos(1, 3, 1)));
        var otherEnd = FarmFieldScanner.scan(world, context.getAbsolutePos(new BlockPos(6, 3, 3)));
        context.assertTrue(field.valid(), "Farm should be eligible");
        var data = TownSavedData.create();
        var farm = new RegisteredTownBuilding(UUID.randomUUID(), "farm", field.tier(), field.anchor(),
                field.min(), field.max(), BuildingStatus.ACTIVE, 50, List.of(), 1L, field.contributingCrops());
        context.assertTrue(!TownBuildingService.isFarmAlreadyRegistered(data, field), "New farm must not be duplicate");
        context.assertTrue(data.registerBuilding(farm), "Farm must register in town save");
        data.setBuildingFootprint(farm.id(), field.tiles());
        context.assertTrue(TownBuildingService.isFarmAlreadyRegistered(data, otherEnd), "Other end of same field must be duplicate");
        var restored = TownSavedData.fromNbt(((net.minecraft.world.PersistentState) data).writeNbt(new NbtCompound()));
        context.assertTrue(restored.getRegisteredBuildings().size() == 1, "Exactly one farm must persist");
        context.assertTrue(farm.equals(restored.getRegisteredBuildings().get(0)), "Saved farm properties must round-trip");
        context.assertTrue(TownBuildingService.isFarmAlreadyRegistered(restored, otherEnd), "Duplicate guard must survive save/load");
        context.assertTrue(new HashSet<>(restored.getBuildingFootprint(farm.id())).equals(new HashSet<>(field.tiles())),
                "Verified shape must survive save/load");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void openStructureHasNoEnclosedFootprint(TestContext context) {
        var world = context.getWorld();
        BlockPos anchor = context.getAbsolutePos(new BlockPos(3, 2, 3));
        var data = TownSavedData.create();
        var campfire = RegisteredTownBuilding.legacy("campfire", anchor);
        context.assertTrue(data.registerBuilding(campfire), "Campfire fixture registration");
        // Even a stale saved shape must not make an open structure draw walls.
        data.setBuildingFootprint(campfire.id(), List.of(anchor, anchor.east()));
        context.assertTrue(TownBuildingService.mapFootprint(world, data, campfire).isEmpty(),
                "Open campfire must use a marker, not an enclosed outline");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void damagedFarmAnchorRecoversWithinKnownField(TestContext context) {
        for (int x = 1; x <= 6; x++) for (int z = 1; z <= 3; z++) {
            context.setBlockState(new BlockPos(x, 1, z), Blocks.DIRT);
            context.setBlockState(new BlockPos(x, 2, z), Blocks.FARMLAND);
            context.setBlockState(new BlockPos(x, 3, z), Blocks.WHEAT);
        }
        var world = context.getWorld();
        var field = FarmFieldScanner.scan(world, context.getAbsolutePos(new BlockPos(1, 2, 1)));
        var data = TownSavedData.create();
        var farm = new RegisteredTownBuilding(UUID.randomUUID(), "farm", field.tier(), field.anchor(),
                field.min(), field.max(), BuildingStatus.ACTIVE, 50, List.of(), 1L, field.contributingCrops());
        context.assertTrue(data.registerBuilding(farm), "Fixture must register");
        data.setBuildingFootprint(farm.id(), field.tiles());
        context.setBlockState(new BlockPos(1, 3, 1), Blocks.AIR);
        context.setBlockState(new BlockPos(1, 2, 1), Blocks.STONE);
        TownBuildingService.refreshInspectionState(world, data, 2L);
        var repaired = data.getRegisteredBuildings().get(0);
        context.assertTrue(repaired.id().equals(farm.id()), "Recovery must keep identity");
        context.assertTrue(!repaired.anchor().equals(farm.anchor()), "Broken anchor must move");
        context.assertTrue(repaired.cropState() == 17 && data.getBuildingFootprint(farm.id()).size() == 17,
                "Recovery must preserve the other 17 field tiles");
        context.assertTrue(TownBuildingService.isFarmAlreadyRegistered(data, FarmFieldScanner.scan(world, repaired.anchor())),
                "Recovered farm must still reject duplicate registration");
        context.complete();
    }

    private static void assertRoom(TestContext context, Set<BlockPos> interior, BlockPos start, int perimeter) {
        assertRoom(context, interior, start, perimeter, false);
    }

    private static void assertRoom(TestContext context, Set<BlockPos> interior, BlockPos start, int perimeter, boolean openings) {
        assertRoom(context, interior, start, perimeter, openings, false);
    }

    private static void assertRoom(TestContext context, Set<BlockPos> interior, BlockPos start, int perimeter, boolean openings, boolean furniture) {
        // Floor and roof deliberately extend outside the actual wall boundary.
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
                context.setBlockState(new BlockPos(x, 4, z), Blocks.OAK_PLANKS);
            }
        }
        for (BlockPos cell : interior) {
            for (Direction direction : Direction.Type.HORIZONTAL) {
                BlockPos wall = cell.offset(direction);
                if (!interior.contains(wall)) {
                    context.setBlockState(wall, Blocks.STONE_BRICKS);
                    context.setBlockState(wall.up(), Blocks.STONE_BRICKS);
                }
            }
        }
        if (openings) {
            var door = Blocks.OAK_DOOR.getDefaultState().with(net.minecraft.block.DoorBlock.OPEN, true);
            context.setBlockState(new BlockPos(1, 2, 3), door);
            context.setBlockState(new BlockPos(1, 3, 3), door.with(net.minecraft.block.DoorBlock.HALF,
                    net.minecraft.block.enums.DoubleBlockHalf.UPPER));
            context.setBlockState(new BlockPos(3, 3, 1), Blocks.GLASS_PANE);
            for (int x = 0; x < 8; x++) context.setBlockState(new BlockPos(x, 4, 0), Blocks.OAK_SLAB);
        }
        if (furniture) {
            context.setBlockState(new BlockPos(2, 2, 2), Blocks.CRAFTING_TABLE);
            context.setBlockState(new BlockPos(3, 2, 2), Blocks.BARREL);
            context.setBlockState(new BlockPos(4, 2, 2), Blocks.FURNACE);
            context.setBlockState(new BlockPos(5, 2, 4), Blocks.BOOKSHELF);
        }
        var detected = TownBuildingService.describeDetectedStructure(context.getWorld(), context.getAbsolutePos(start));
        context.assertTrue(detected.isPresent(), "Enclosed building must be detected");
        var structure = detected.orElseThrow();
        Set<BlockPos> expected = new HashSet<>();
        for (BlockPos cell : interior) expected.add(context.getAbsolutePos(cell));
        context.assertTrue(structure.enclosed(), "Structure must be enclosed");
        context.assertTrue(expected.equals(new HashSet<>(structure.footprint())), "Floor footprint must match the walls, not the roof");
        context.assertTrue(BuildingFootprint.boundary(structure.footprint()).size() == perimeter,
                "Unexpected wall perimeter");
        context.complete();
    }
}
