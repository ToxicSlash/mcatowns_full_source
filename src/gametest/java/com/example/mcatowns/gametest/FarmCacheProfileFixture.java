package com.example.mcatowns.gametest;

import com.example.mcatowns.integration.FarmWeedMaintenanceService;
import com.example.mcatowns.town.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Fixed-workload cache baseline, not a full world or MSPT benchmark.
 * Synthetic saved data never enters the world registry or requests terrain.
 * Run unchanged on both candidate revisions with the same runtime pins.
 */
final class FarmCacheProfileFixture {
    private static final int TOWNS=8, FARMS=4, ROUNDS=64;
    private record Sample(TownContext context,TownSavedData data,
                          BlockPos soil,UUID worker,UUID farm) {}
    private FarmCacheProfileFixture(){}

    static void verify(ServerWorld world) {
        // Complete normal bootstrap before measuring the cache-only workload.
        FarmWeedMaintenanceService.staffedFarmsForChunk(world,new ChunkPos(BlockPos.ORIGIN));
        var samples=new ArrayList<Sample>();
        try {
            for(int t=0;t<TOWNS;t++){
                var origin=new BlockPos(100_012+t*256,100,100_000);
                var context=new TownContext("ci_farm_profile_"+t,origin,origin,"player_created",false);
                var data=TownSavedData.create();
                data.setTownId(context.townId());
                require(data.advanceTo(TownRank.HAMLET),"Hamlet fixture rank");
                data.setProgressionCapacities(12,0);
                UUID firstWorker=null,firstFarm=null;
                for(int f=0;f<FARMS;f++){
                    var anchor=origin.add(f*32,0,0);
                    var worker=new UUID(0x6d6361746f776e73L,t*FARMS+f+1);
                    var id=new UUID(0x6661726d70726f66L,t*FARMS+f+1);
                    boolean staffed=f<FARMS-1;
                    if(staffed) require(data.addResident(worker),"Profile resident");
                    require(data.registerBuilding(new RegisteredTownBuilding(id,"farm",1,anchor,
                            anchor,anchor.add(7,0,7),staffed?BuildingStatus.ACTIVE:BuildingStatus.UNDERSTAFFED,
                            50,staffed?List.of(worker):List.of(),0,64)),"Profile farm");
                    var cells=new ArrayList<BlockPos>();
                    for(int x=0;x<8;x++)for(int z=0;z<8;z++)cells.add(anchor.add(x,0,z));
                    data.setBuildingFootprint(id,cells);
                    if(f==0){firstWorker=worker;firstFarm=id;}
                }
                samples.add(new Sample(context,data,origin,firstWorker,firstFarm));
                FarmWeedMaintenanceService.refreshTown(world,context,data);
            }
            // Query one farm spanning two chunks, an empty chunk and an unstaffed farm.
            for(var sample:samples){
                require(hit(world,sample.soil())&&hit(world,sample.soil().east(7)),"Cross-chunk farm missing");
                require(!hit(world,sample.soil().east(96)),"Unstaffed farm exposed");
                require(!hit(world,sample.soil().south(48)),"Empty chunk exposed");
                require(FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),sample.soil())
                        &&!FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),sample.soil().south(8)),
                        "Exact worker footprint");
            }
            // Warm both paths; alternate measured order to reduce systematic bias.
            refresh(world,samples,16);query(world,samples,16);
            for(int trial=0;trial<3;trial++){
                long refreshNs,queryNs;
                if(trial%2==0){refreshNs=refresh(world,samples,ROUNDS);queryNs=query(world,samples,ROUNDS);}
                else{queryNs=query(world,samples,ROUNDS);refreshNs=refresh(world,samples,ROUNDS);}
                long changedNs=changed(world,samples,ROUNDS);
                System.out.println("TOWN_FARM_CACHE_PROFILE trial="+trial+" towns="+TOWNS
                        +" farms="+(TOWNS*FARMS)+" tiles_per_farm=64 refresh_calls="+(ROUNDS*TOWNS)
                        +" chunk_queries="+(ROUNDS*TOWNS*3)+" changed_calls="+(ROUNDS*TOWNS)
                        +" refresh_ns="+refreshNs+" query_ns="+queryNs+" changed_ns="+changedNs);
            }

            var sample=samples.get(0);
            var data=sample.data();
            var farm=data.getBuildingAt(sample.soil());
            // Non-scope mutations must not rebuild farm areas.
            var cached=FarmWeedMaintenanceService.staffedFarmsForChunk(world,new ChunkPos(sample.soil())).stream()
                    .filter(a->a.containsSoil(sample.soil())).findFirst().orElseThrow();
            require(data.replaceBuilding(farm.withOutput(51)),"Output-only update");
            FarmWeedMaintenanceService.refreshTown(world,sample.context(),data);
            require(FarmWeedMaintenanceService.staffedFarmsForChunk(world,new ChunkPos(sample.soil())).stream()
                    .anyMatch(a->a==cached),"Output-only refresh rebuilt farm cache");

            // A duplicate worker in a second town must keep last-refresh precedence,
            // including a refresh whose farm data did not change.
            var other=samples.get(1);
            var otherFarm=other.data().getBuildingAt(other.soil());
            require(other.data().addResident(sample.worker()),"Duplicate worker setup");
            require(other.data().replaceBuilding(otherFarm.withWorkers(List.of(sample.worker()),BuildingStatus.ACTIVE)),
                    "Duplicate worker assignment");
            FarmWeedMaintenanceService.refreshTown(world,other.context(),other.data());
            require(!FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),sample.soil())
                    &&FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),other.soil()),"Duplicate scope precedence");
            FarmWeedMaintenanceService.refreshTown(world,sample.context(),data);
            require(FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),sample.soil())
                    &&!FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),other.soil()),"Unchanged refresh lost precedence");
            require(other.data().replaceBuilding(otherFarm),"Restore duplicate assignment");
            other.data().removeResident(sample.worker());
            FarmWeedMaintenanceService.refreshTown(world,other.context(),other.data());

            // Physical scope includes UNDERSTAFFED; offline maintenance requires ACTIVE.
            require(data.replaceBuilding(farm.withStatus(BuildingStatus.UNDERSTAFFED)),"Understaffed change");
            FarmWeedMaintenanceService.refreshTown(world,sample.context(),data);
            require(!hit(world,sample.soil())&&FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),sample.soil())
                    &&!FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),sample.soil().south(8)),"Understaffed scope");
            require(data.replaceBuilding(farm.withStatus(BuildingStatus.NEEDS_INSPECTION)),"Blocked change");
            FarmWeedMaintenanceService.refreshTown(world,sample.context(),data);
            require(!hit(world,sample.soil())&&!FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),sample.soil()),"Blocked scope");
            require(data.replaceBuilding(farm),"Restore active farm");
            data.setBuildingFootprint(sample.farm(),List.of(sample.soil().east()));
            FarmWeedMaintenanceService.refreshTown(world,sample.context(),data);
            require(!hit(world,sample.soil())&&hit(world,sample.soil().east())
                    &&!FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),sample.soil()),"Changed footprint");
            // Remove resident and then re-admit an orphaned worker in existing farm metadata.
            data.removeResident(sample.worker());
            require(data.replaceBuilding(farm),"Restore orphan worker metadata");
            FarmWeedMaintenanceService.refreshTown(world,sample.context(),data);
            require(FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),sample.soil()),"Removed resident scope persisted");
            require(data.addResident(sample.worker()),"Re-add worker");
            FarmWeedMaintenanceService.refreshTown(world,sample.context(),data);
            require(!FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),sample.soil())
                    &&FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),sample.soil().east()),"Resident re-admission did not refresh scope");
            // New saved-data instance for the same town ID must replace cached state.
            var reopened=TownSavedData.fromNbt(data.snapshotNbt());
            require(reopened.unregisterBuilding(sample.soil()),"Reopened removal");
            FarmWeedMaintenanceService.refreshTown(world,sample.context(),reopened);
            require(!hit(world,sample.soil().east())&&FarmWeedMaintenanceService.canWorkerWeed(world,sample.worker(),sample.soil()),
                    "Reopened state retained stale farm or worker");
            for(var s:samples)require(!world.isChunkLoaded(s.soil()),"Profile unexpectedly loaded terrain");
            System.out.println("TOWN_FARM_CACHE_SCOPE_OK");
        }finally{
            for(var s:samples)FarmWeedMaintenanceService.removeTown(world,s.context().townId());
        }
        for(var s:samples)require(!hit(world,s.soil())&&FarmWeedMaintenanceService.canWorkerWeed(world,s.worker(),s.soil()),
                "Removed town retained cache");
        System.out.println("TOWN_FARM_CACHE_CLEANUP_OK");
    }

    private static boolean hit(ServerWorld world,BlockPos soil){
        return FarmWeedMaintenanceService.staffedFarmsForChunk(world,new ChunkPos(soil)).stream()
                .anyMatch(farm->farm.containsSoil(soil));
    }

    private static long refresh(ServerWorld world,List<Sample> samples,int rounds){
        long start=System.nanoTime();
        for(int r=0;r<rounds;r++)for(var s:samples)FarmWeedMaintenanceService.refreshTown(world,s.context(),s.data());
        return System.nanoTime()-start;
    }

    private static long query(ServerWorld world,List<Sample> samples,int rounds){
        int hits=0;
        long start=System.nanoTime();
        for(int r=0;r<rounds;r++)for(var s:samples){
            hits+=FarmWeedMaintenanceService.staffedFarmsForChunk(world,new ChunkPos(s.soil())).size();
            hits+=FarmWeedMaintenanceService.staffedFarmsForChunk(world,new ChunkPos(s.soil().east(7))).size();
            hits+=FarmWeedMaintenanceService.staffedFarmsForChunk(world,new ChunkPos(s.soil().south(48))).size();
        }
        long elapsed=System.nanoTime()-start;
        require(hits==rounds*samples.size()*2,"Unexpected chunk query count: "+hits);
        return elapsed;
    }

    private static long changed(ServerWorld world,List<Sample> samples,int rounds){
        long elapsed=0;
        for(int r=0;r<rounds;r++)for(var s:samples){
            var farm=s.data().getBuildingAt(s.soil());
            var status=r%2==0?BuildingStatus.UNDERSTAFFED:BuildingStatus.ACTIVE;
            require(s.data().replaceBuilding(farm.withStatus(status)),"Changed status");
            long start=System.nanoTime();
            FarmWeedMaintenanceService.refreshTown(world,s.context(),s.data());
            elapsed+=System.nanoTime()-start;
        }
        return elapsed;
    }

    private static void require(boolean value,String message){
        if(!value)throw new IllegalStateException(message);
    }
}
