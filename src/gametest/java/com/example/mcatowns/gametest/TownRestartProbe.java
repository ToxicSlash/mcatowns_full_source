package com.example.mcatowns.gametest;

import com.example.mcatowns.town.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.block.Blocks;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameRules;
import java.util.List;
import java.util.UUID;

/** Isolated production server start/stop probe, never active in normal gameplay. */
public final class TownRestartProbe implements ModInitializer {
    private static final BlockPos SOIL = new BlockPos(2, 240, 2);
    private static final BlockPos REMOTE = new BlockPos(16002, 240, 16002);
    private static final UUID REMOTE_ID = UUID.fromString("c7159acf-3243-4b78-8b65-1de530779b12");
    private static final UUID FARM_ID = UUID.fromString("c7159acf-3243-4b78-8b65-1de530779b11");
    // A second independent native village, well outside the spawn region.
    private static final BlockPos NATIVE = new BlockPos(18001, 240, 18001);
    private static final UUID NATIVE_ID = UUID.fromString("c7159acf-3243-4b78-8b65-1de530779b13");
    private static final UUID NATIVE_WORKER = UUID.fromString("c7159acf-3243-4b78-8b65-1de530779b14");
    @Override public void onInitialize() {
        SpecialistClaimRestartFixture.registerVerification();
        GeneratedSpecialistOriginFixture.register();
        String phase = System.getProperty("town.test.restart", "");
        if (!phase.equals("create") && !phase.equals("verify")) return;
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            var world = server.getOverworld();
            world.getChunk(SOIL);
            var data = TownSavedData.get(world, "ci_farm_restart");
            var remote = TownSavedData.get(world, "ci_remote_farm_restart");
            if (phase.equals("create")) {
                if (!data.getRegisteredBuildings().isEmpty()) throw new IllegalStateException("Restart fixture was not fresh");
                world.getGameRules().get(GameRules.RANDOM_TICK_SPEED).set(0, server);
                for (int x = 0; x < 6; x++) for (int z = 0; z < 3; z++) {
                    BlockPos p = SOIL.add(x, 0, z);
                    world.setBlockState(p.down(), Blocks.DIRT.getDefaultState());
                    world.setBlockState(p, Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7));
                    world.setBlockState(p.up(), Blocks.WHEAT.getDefaultState());
                }
                var field = FarmFieldScanner.scan(world, SOIL);
                if (field.crops() != 18) throw new IllegalStateException("Expected 18 planted crops");
                if (!data.registerBuilding(new RegisteredTownBuilding(FARM_ID, "farm", field.tier(), field.anchor(),
                        field.min(), field.max(), BuildingStatus.ACTIVE, 50, List.of(), 1L, field.contributingCrops()))) {
                    throw new IllegalStateException("Could not register restart farm");
                }
                data.setBuildingFootprint(FARM_ID, field.tiles());
                // A real field outside spawn tickets. Save it, then verify its
                // shape before loading its chunk on the next server launch.
                world.getChunk(REMOTE);
                for (int x = 0; x < 6; x++) for (int z = 0; z < 3; z++) {
                    BlockPos p = REMOTE.add(x, 0, z);
                    world.setBlockState(p.down(), Blocks.DIRT.getDefaultState());
                    world.setBlockState(p, Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7));
                    world.setBlockState(p.up(), Blocks.WHEAT.getDefaultState());
                }
                var distant = FarmFieldScanner.scan(world, REMOTE);
                if (distant.crops() != 18 || !remote.registerBuilding(new RegisteredTownBuilding(
                        REMOTE_ID, "farm", distant.tier(), distant.anchor(), distant.min(), distant.max(),
                        BuildingStatus.ACTIVE, 50, List.of(), 1L, distant.contributingCrops()))) {
                    throw new IllegalStateException("Could not create distant saved field");
                }
                remote.setBuildingFootprint(REMOTE_ID, distant.tiles());
                // Match the normal registration workflow: derive workforce
                // and infrastructure state before recording the saved fixture.
                TownBuildingService.refreshDerivedValues(remote);
                if (remote.getRegisteredBuildings().get(0).status() != BuildingStatus.INFRASTRUCTURE_BLOCKED) {
                    throw new IllegalStateException("Missing community infrastructure should block the remote farm");
                }
                // Explicit generation is confined to the create launch. The verification
                // launch must discover the persisted native village without loading it.
                for (int cx = -1; cx <= 3; cx++) for (int cz = -1; cz <= 1; cz++) {
                    world.getChunk(NATIVE.add(cx * 16, 0, cz * 16));
                }
                for (int x = 0; x < 6; x++) for (int z = 0; z < 3; z++) {
                    BlockPos soil = NATIVE.add(x, 0, z);
                    world.setBlockState(soil.down(), Blocks.DIRT.getDefaultState());
                    world.setBlockState(soil, Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7));
                    world.setBlockState(soil.up(), Blocks.WHEAT.getDefaultState());
                }
                var nativeTown = NativeVillageFarmFixture.create(world, NATIVE, NATIVE_ID, NATIVE_WORKER);
                System.out.println("TOWN_RESTART_NATIVE_CREATED_OK " + nativeTown.townId());
                System.out.println("TOWN_RESTART_CREATE_OK");
            } else {
                if (world.isChunkLoaded(NATIVE)) throw new IllegalStateException("Native farm was already loaded at startup");
                var nativeTown = com.example.mcatowns.integration.MCAIntegration.getAllKnownTowns(world).stream()
                        .filter(ctx -> TownSavedData.get(world, ctx.townId()).getRegisteredBuildings().stream()
                                .anyMatch(b -> b.id().equals(NATIVE_ID)))
                        .findFirst().orElseThrow(() -> new IllegalStateException("Native MCA village or farm did not persist"));
                var nativeData = TownSavedData.get(world, nativeTown.townId());
                if (!nativeData.getResidents().contains(NATIVE_WORKER)
                        || nativeData.getBuildingFootprint(NATIVE_ID).size() != 18
                        || nativeData.getRegisteredBuildings().stream().noneMatch(b -> b.id().equals(NATIVE_ID)
                                && b.workers().contains(NATIVE_WORKER) && b.status() == BuildingStatus.ACTIVE)) {
                    throw new IllegalStateException("Native village worker assignment did not persist");
                }
                // No explicit cache clear or refresh on this genuinely new JVM.
                NativeVillageFarmFixture.verifyScope(world, NATIVE, NATIVE_WORKER);
                if (world.isChunkLoaded(NATIVE)) throw new IllegalStateException("Native bootstrap loaded remote farmland");
                System.out.println("TOWN_RESTART_NATIVE_SCOPE_OK " + nativeTown.townId());
                if (data.getRegisteredBuildings().size() != 1) throw new IllegalStateException("Missing saved farm");
                var farm = data.getRegisteredBuildings().get(0);
                var field = FarmFieldScanner.scan(world, SOIL.add(5, 0, 2));
                if (!farm.id().equals(FARM_ID) || farm.cropState() != 18 || !farm.anchor().equals(SOIL)
                        || !farm.minPos().equals(SOIL) || !farm.maxPos().equals(SOIL.add(5, 1, 2))
                        || field.crops() != 18 || !TownBuildingService.isFarmAlreadyRegistered(data, field)
                        || !new java.util.HashSet<>(data.getBuildingFootprint(FARM_ID)).equals(new java.util.HashSet<>(field.tiles()))) {
                    throw new IllegalStateException("Restart changed farm state or duplicate protection: " + farm);
                }
                if (world.isChunkLoaded(REMOTE)) throw new IllegalStateException("Distant field was unexpectedly loaded");
                var distant = remote.getRegisteredBuildings().get(0);
                var stored = remote.getBuildingFootprint(REMOTE_ID);
                if (!distant.id().equals(REMOTE_ID) || stored.size() != 18
                        || !TownBuildingService.mapFootprint(world, remote, distant).equals(stored)
                        || world.isChunkLoaded(REMOTE)) {
                    throw new IllegalStateException("Unloaded map footprint lost or loaded its chunk");
                }
                TownBuildingService.refreshInspectionState(world, remote, 2L);
                var unchanged = remote.getRegisteredBuildings().get(0);
                if (!distant.equals(unchanged) || !remote.getBuildingFootprint(REMOTE_ID).equals(stored)
                        || world.isChunkLoaded(REMOTE)) {
                    throw new IllegalStateException("Inspection changed unloaded building or loaded its chunk: before="
                            + distant + " after=" + unchanged + " loaded=" + world.isChunkLoaded(REMOTE));
                }
                // A legitimate town-wide infrastructure change still applies to
                // unloaded buildings, without reading or altering their world.
                if (!remote.registerBuilding("campfire", REMOTE.add(0, 0, 8))) {
                    throw new IllegalStateException("Could not add community infrastructure");
                }
                TownBuildingService.refreshDerivedValues(remote);
                var unblocked = remote.getRegisteredBuildings().stream().filter(b -> b.id().equals(REMOTE_ID)).findFirst().orElseThrow();
                if (unblocked.status() != BuildingStatus.UNDERSTAFFED
                        || !unblocked.equals(distant.withStatus(BuildingStatus.UNDERSTAFFED))
                        || !remote.getBuildingFootprint(REMOTE_ID).equals(stored)
                        || world.isChunkLoaded(REMOTE)) {
                    throw new IllegalStateException("Offline infrastructure update changed physical inspection: " + unblocked);
                }
                System.out.println("TOWN_RESTART_UNLOADED_DERIVED_OK");
                world.getChunk(REMOTE);
                var live = FarmFieldScanner.scan(world, REMOTE);
                if (live.crops() != 18 || !new java.util.HashSet<>(live.tiles()).equals(new java.util.HashSet<>(stored))) {
                    throw new IllegalStateException("Remote field did not survive restart");
                }
                System.out.println("TOWN_RESTART_UNLOADED_FOOTPRINT_OK");
                System.out.println("TOWN_RESTART_VERIFY_OK");
            }
            server.stop(false);
        });
    }
}
