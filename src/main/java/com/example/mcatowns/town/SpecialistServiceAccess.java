package com.example.mcatowns.town;

import com.example.mcatowns.config.MCATownsConfig;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import java.util.UUID;

/** Shared authority for paid specialist services, evaluated only on request. */
final class SpecialistServiceAccess {
    private SpecialistServiceAccess(){}
    static boolean assignedAndNearby(ServerPlayerEntity player,TownSavedData data,UUID id,SpecialistType type){
        var world=player.getServerWorld();
        if(data.getSpecialistLevel(id)<1||SpecialistType.fromId(data.getSpecialists().get(id))!=type
                ||!PlayerTownRegistry.get(world).isOwner(data.getTownId(),player)
                ||!TownBuildingDefinition.get(type.workplace()).availableAt(data.getTownRank()))return false;
        var work=TownWorkforceSystem.assignedBuilding(data,id);
        return work!=null&&type.workplace().equals(work.type())
                &&work.status()!=BuildingStatus.NEEDS_INSPECTION&&work.status()!=BuildingStatus.INFRASTRUCTURE_BLOCKED
                &&TownBuildingService.buildingBoundsLoaded(world,work)
                &&world.getEntity(id) instanceof VillagerEntity villager
                &&VillagerRecruitmentService.canInteract(player,villager);
    }

    static Item greatEssence(){
        var configured=MCATownsConfig.get().greatEssenceItemId;
        if(configured==null||configured.isBlank())return null;
        var id=Identifier.tryParse(configured);
        if(id==null||!Registries.ITEM.containsId(id))return null;
        var item=Registries.ITEM.get(id);
        return item==Items.AIR?null:item;
    }
}
