package com.example.mcatowns.gametest;

import com.example.mcatowns.integration.MCAIntegration;
import com.example.mcatowns.town.*;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import java.util.UUID;

/** Shared real MCA bell/house fixture for connected and two-launch restart probes. */
final class NativeVillageFarmFixture {
    private NativeVillageFarmFixture() { }

    static TownContext create(ServerWorld world, BlockPos farmPos, UUID id, UUID worker) {
        BlockPos bell = farmPos.add(14, 0, 0);
        require(world.isChunkLoaded(bell), "Native village fixture chunk must already be loaded");
        world.setBlockState(bell.down(), Blocks.STONE.getDefaultState());
        world.setBlockState(bell, Blocks.BELL.getDefaultState());
        MCAIntegration.registerBuilding(world, bell);
        for (int offset : new int[]{20, 28, 36}) {
            BlockPos house = farmPos.add(offset, 0, 0);
            require(world.isChunkLoaded(house) && world.isChunkLoaded(house.add(4, 0, 4)),
                    "Native village house chunk must already be loaded");
            for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++) {
                world.setBlockState(house.add(x, -1, z), Blocks.STONE.getDefaultState());
                world.setBlockState(house.add(x, 2, z), Blocks.OAK_PLANKS.getDefaultState());
                if (x == 0 || x == 4 || z == 0 || z == 4) {
                    world.setBlockState(house.add(x, 0, z), Blocks.STONE_BRICKS.getDefaultState());
                    world.setBlockState(house.add(x, 1, z), Blocks.STONE_BRICKS.getDefaultState());
                }
            }
            var door = Blocks.OAK_DOOR.getDefaultState()
                    .with(net.minecraft.block.DoorBlock.FACING, net.minecraft.util.math.Direction.EAST);
            BlockPos entry = house.add(0, 0, 2);
            world.setBlockState(entry, door);
            world.setBlockState(entry.up(), door.with(net.minecraft.block.DoorBlock.HALF,
                    net.minecraft.block.enums.DoubleBlockHalf.UPPER));
            var bed = Blocks.RED_BED.getDefaultState()
                    .with(net.minecraft.block.BedBlock.FACING, net.minecraft.util.math.Direction.SOUTH);
            world.setBlockState(house.add(1, 0, 1), bed);
            world.setBlockState(house.add(1, 0, 2), bed.with(net.minecraft.block.BedBlock.PART,
                    net.minecraft.block.enums.BedPart.HEAD));
            var seed = house.add(2, 0, 2);
            MCAIntegration.registerBuilding(world, seed);
            require(MCAIntegration.getBuildingTypeAt(world, seed).isPresent(),
                    "Native MCA did not register enclosed house at " + seed);
        }
        var nativeTown = MCAIntegration.findNearestTown(world, bell, 16).orElseThrow();
        require(MCAIntegration.getAllKnownTowns(world).stream().anyMatch(t -> t.townId().equals(nativeTown.townId())),
                "Native fixture must qualify as a mature MCA village");
        require(PlayerTownRegistry.get(world).getTownByMcaId(nativeTown.townId()).isEmpty(),
                "Fixture must be an independent native village");
        var data = TownSavedData.get(world, nativeTown.townId());
        data.setProgressionCapacities(4, 0);
        require(data.addResident(worker), "Native village resident");
        require(data.registerBuilding(new RegisteredTownBuilding(id, "farm", 1, farmPos,
                farmPos, farmPos.add(5, 1, 2), BuildingStatus.ACTIVE, 50, java.util.List.of(worker), 0, 18)),
                "Native village farm");
        var tiles = new java.util.ArrayList<BlockPos>();
        for (int x = 0; x < 6; x++) for (int z = 0; z < 3; z++) tiles.add(farmPos.add(x, 0, z));
        data.setBuildingFootprint(id, tiles);
        return nativeTown;
    }

    static void verifyScope(ServerWorld world, BlockPos farmPos, UUID worker) {
        require(com.example.mcatowns.integration.FarmWeedMaintenanceService.canWorkerWeed(world, worker, farmPos),
                "Native village worker lost allowed farm soil");
        require(!com.example.mcatowns.integration.FarmWeedMaintenanceService.canWorkerWeed(world, worker, farmPos.south(3)),
                "Native worker cache bootstrap failed: neighbouring soil was allowed");
        require(com.example.mcatowns.integration.FarmWeedMaintenanceService.staffedFarmsForChunk(world,
                        new net.minecraft.util.math.ChunkPos(farmPos)).stream()
                .anyMatch(area -> area.containsSoil(farmPos) && !area.containsSoil(farmPos.south(3))),
                "Native farm missing from UA cache on first query");
    }

    private static void require(boolean value, String reason) {
        if (!value) throw new IllegalStateException(reason);
    }
}
