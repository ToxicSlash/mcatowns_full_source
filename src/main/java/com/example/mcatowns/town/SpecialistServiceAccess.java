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
        return accessProblem(player,data,id,type).isEmpty();
    }

    static String accessProblem(ServerPlayerEntity player,TownSavedData data,UUID id,SpecialistType type){
        var world=player.getServerWorld();
        if(data.getSpecialistLevel(id)<1||SpecialistType.fromId(data.getSpecialists().get(id))!=type
                ||!PlayerTownRegistry.get(world).isOwner(data.getTownId(),player))return "Requires your employed specialist.";
        if(!TownBuildingDefinition.get(type.workplace()).availableAt(data.getTownRank()))
            return "Requires " + TownBuildingDefinition.get(type.workplace()).requiredRank().displayName() + " rank.";
        var work=TownWorkforceSystem.assignedBuilding(data,id);
        if(work==null||!type.workplace().equals(work.type()))return "Assign the specialist to their matching workplace.";
        if(work.status()==BuildingStatus.NEEDS_INSPECTION)return "Repair and inspect the workplace.";
        if(work.status()==BuildingStatus.INFRASTRUCTURE_BLOCKED)return "Restore the workplace's required infrastructure.";
        if(!TownBuildingService.buildingBoundsLoaded(world,work))return "The assigned workplace is not loaded.";
        if(!(world.getEntity(id) instanceof VillagerEntity villager)||!VillagerRecruitmentService.canInteract(player,villager))
            return "Speak to the specialist nearby.";
        return "";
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
