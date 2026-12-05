package com.example.mcatowns.town;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import java.util.*;

/** Coalesce player construction changes by chunk, consume in existing town
 * simulation slices. No terrain access in callbacks, no per-tick town scan. */
public final class FurnitureInvalidation {
    private static final int MAX_DIRTY_CHUNKS=512;
    private static final Map<ServerWorld, Journal> pending=new IdentityHashMap<>();
    private FurnitureInvalidation() {}
    private static final class Journal {
        final Set<Long> chunks=new HashSet<>();
        boolean overflow;
    }
    public record Edits(Set<Long> chunks, boolean overflow) {
        boolean affects(RegisteredTownBuilding b) {
            if(overflow)return true;
            int minX=(b.minPos().getX()-1)>>4, maxX=(b.maxPos().getX()+1)>>4;
            int minZ=(b.minPos().getZ()-1)>>4, maxZ=(b.maxPos().getZ()+1)>>4;
            for(long key:chunks) {
                int x=ChunkPos.getPackedX(key),z=ChunkPos.getPackedZ(key);
                if(x>=minX&&x<=maxX&&z>=minZ&&z<=maxZ)return true;
            }
            return false;
        }
    }
    public static void mark(ServerWorld world,BlockPos pos) {
        var journal=pending.computeIfAbsent(world,w->new Journal());
        if(journal.overflow)return;
        journal.chunks.add(ChunkPos.toLong(pos.getX()>>4,pos.getZ()>>4));
        if(journal.chunks.size()>MAX_DIRTY_CHUNKS){journal.chunks.clear();journal.overflow=true;}
    }
    public static Edits drain(ServerWorld world) {
        var journal=pending.remove(world);
        return journal==null?new Edits(Set.of(),false):new Edits(Set.copyOf(journal.chunks),journal.overflow);
    }
    public static void clearWorld(ServerWorld world){pending.remove(world);}

    public static void refresh(ServerWorld world,TownSavedData data,Edits edits) {
        boolean changed=false;
        long revision=TownFurniture.revision();
        for(var building:data.getRegisteredBuildings()) {
            if(!BuildingUpgradeService.supported(building.type())||data.purchasedTier(building)<=1)continue;
            boolean dirty=edits.affects(building);
            if(dirty)data.invalidateFurniture(building.id());
            if(data.furnitureRevision(building.id())==revision)continue;
            if(!TownBuildingService.buildingBoundsLoaded(world,building))continue;
            var footprint=TownBuildingService.upgradeFootprint(world,data,building);
            // Avoid accepting a new conflicting footprint or using another
            // building's furniture when rooms become connected.
            boolean valid=!footprint.isEmpty()&&!TownBuildingService.overlapsRegisteredStructure(world,data,footprint,building.id());
            var report=valid?TownFurniture.inspect(world,data,building.type(),building.anchor(),building.id(),footprint)
                    :TownFurniture.preview(building.type());
            if(valid&&!report.inspected())continue;
            var updated=BuildingUpgradeService.applyInspection(data,building,report,valid);
            data.cacheFurnitureScore(building.id(),valid?report.score().total():0);
            var recalculated=updated.withOutput(BuildingPerformance.calculateOutput(world,data,updated));
            if(!recalculated.equals(building)){
                if(data.replaceBuilding(recalculated)&&updated.tier()!=building.tier())changed=true;
            }
            if(valid)data.setBuildingFootprint(building.id(),footprint);
            data.setFurnitureRevision(building.id(),revision);
        }
        if(changed)TownBuildingService.refreshDerivedValues(data);
    }
}
