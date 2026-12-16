package com.example.mcatowns.gametest;

import com.example.mcatowns.town.*;
import com.example.mcatowns.integration.FarmWeedMaintenanceService;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Live Towns tick and Blueprint load, not a native AI or physical building test.
 * Added metadata and AI-disabled actors exist only in the disposable fixture. */
final class BusyHamletProfileFixture {
    private final ServerWorld world;
    private final TownSavedData data;
    private final TownContext context;
    private final List<BlockPos> added=new ArrayList<>();
    private final List<VillagerEntity> villagers=new ArrayList<>();
    private final Set<UUID> originalResidents,originalBuildings;
    private final net.minecraft.util.math.Vec3d previous;
    private final float yaw,pitch;
    private final int originalPopulation;
    private long started;

    BusyHamletProfileFixture(ServerPlayerEntity player,TownSavedData data,TownContext context) {
        this.world=player.getServerWorld();this.data=data;this.context=context;
        previous=player.getPos();yaw=player.getYaw();pitch=player.getPitch();
        originalResidents=Set.copyOf(data.getResidents());
        originalBuildings=buildingIds();
        originalPopulation=data.getPopulation();
    }

    void start(ServerPlayerEntity player,Path shared)throws Exception {
        require(data.getTownRank()==TownRank.HAMLET,"Expected earned Hamlet");
        var center=context.center();
        require(world.isChunkLoaded(center),"Town anchor not loaded");
        int i=0;
        while(data.countBuildings("residence")<6){
            addBuilding("residence",center.add(-12+(i%5)*6,12,-12+(i/5)*6),List.of());
            i++;
        }
        TownBuildingService.refreshDerivedValues(data);
        require(data.getPopulationCapacity()==TownRank.HAMLET.maxOccupancy(),"Housing fixture capacity");
        var type=Registries.ENTITY_TYPE.get(new Identifier("mca","male_villager"));
        while(data.getResidents().size()<TownRank.HAMLET.maxOccupancy()){
            var entity=type.create(world);
            require(entity instanceof VillagerEntity,"Native MCA resident type missing");
            var villager=(VillagerEntity)entity;
            int k=villagers.size();
            villager.setBreedingAge(0);villager.setAiDisabled(true);villager.setNoGravity(true);
            villager.setInvulnerable(true);villager.setPersistent();
            villager.refreshPositionAndAngles(center.getX()-5+(k%6)*2+.5,center.getY()+10,center.getZ()+3+(k/6)*2+.5,0,0);
            require(world.spawnEntity(villager),"Profile villager spawn failed");
            villagers.add(villager);
            require(data.addResident(villager.getUuid()),"Profile resident admission");
        }
        int farmIndex=0;
        while(data.getRegisteredBuildingCount()<TownRank.HAMLET.maxBuildings()){
            var pos=center.add(-12+(farmIndex%5)*6,18,-12+(farmIndex/5)*6);
            UUID worker=farmIndex<villagers.size()?villagers.get(farmIndex).getUuid():null;
            addBuilding("farm",pos,worker==null?List.of():List.of(worker));
            farmIndex++;
        }
        TownBuildingService.refreshDerivedValues(data);
        data.setPopulation(data.getResidents().size());
        FarmWeedMaintenanceService.refreshTown(world,context,data);
        player.teleport(world,center.getX()+.5,center.getY(),center.getZ()+1.5,yaw,pitch);
        BlueprintSessionService.clear(player.getUuid());
        Files.write(shared.resolve("busy-buildings"),buildingIds().stream().map(UUID::toString).sorted().toList());
        Files.write(shared.resolve("busy-residents"),data.getResidents().stream().map(UUID::toString).sorted().toList());
        started=world.getTime();
        System.out.println("TOWN_BUSY_HAMLET_BEGIN buildings="+data.getRegisteredBuildingCount()
                +" residents="+data.getResidents().size()+" extra_mca="+villagers.size()+" added_farms="+farmIndex);
    }

    boolean tick(ServerPlayerEntity player,Path shared)throws Exception{
        require(world.isChunkLoaded(context.center()),"Profile anchor unloaded");
        require(data.getRegisteredBuildingCount()==TownRank.HAMLET.maxBuildings()
                &&data.getResidents().size()==TownRank.HAMLET.maxOccupancy(),"Profile workload changed");
        if(world.getTime()-started<820)return false;
        require(Files.exists(shared.resolve("ack-busy_hamlet")),"Full Hamlet client view missing");
        System.out.println("TOWN_BUSY_HAMLET_END elapsed_ticks="+(world.getTime()-started));
        for(var v:villagers){data.removeResident(v.getUuid());v.discard();}
        for(var pos:added)require(data.unregisterBuilding(pos),"Profile cleanup building missing");
        TownBuildingService.refreshDerivedValues(data);
        data.setPopulation(originalPopulation);
        FarmWeedMaintenanceService.refreshTown(world,context,data);
        require(buildingIds().equals(originalBuildings)&&data.getResidents().equals(originalResidents),
                "Profile cleanup altered permanent town");
        player.teleport(world,previous.x,previous.y,previous.z,yaw,pitch);
        BlueprintSessionService.clear(player.getUuid());
        System.out.println("TOWN_BUSY_HAMLET_CLEANUP_OK");
        return true;
    }

    private void addBuilding(String type,BlockPos pos,List<UUID> workers){
        require(world.isChunkLoaded(pos),"Profile metadata must remain within loaded area");
        UUID id=UUID.nameUUIDFromBytes(("town-profile-"+type+"-"+pos.asLong()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        require(data.registerBuilding(new RegisteredTownBuilding(id,type,1,pos,pos,pos.add(3,0,3),
                workers.isEmpty()&&type.equals("farm")?BuildingStatus.UNDERSTAFFED:BuildingStatus.ACTIVE,
                50,workers,0,type.equals("farm")?16:0)),"Profile building registration "+type+" "+pos);
        added.add(pos);
        var cells=new ArrayList<BlockPos>();
        for(int x=0;x<4;x++)for(int z=0;z<4;z++)cells.add(pos.add(x,0,z));
        data.setBuildingFootprint(id,cells);
    }

    private Set<UUID> buildingIds(){
        return data.getRegisteredBuildings().stream().map(RegisteredTownBuilding::id)
                .collect(java.util.stream.Collectors.toSet());
    }
    private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
}
