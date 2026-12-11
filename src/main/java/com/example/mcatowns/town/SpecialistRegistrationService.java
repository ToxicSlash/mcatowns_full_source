package com.example.mcatowns.town;

import com.example.mcatowns.config.MCATownsConfig;
import com.example.mcatowns.integration.FarmWeedMaintenanceService;
import com.example.mcatowns.integration.MCAIntegration;
import com.example.mcatowns.util.InventoryHelper;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.UUID;

/** Server-authoritative employment of an arrived specialist. No live packet
 * registration until the complete lifecycle and trade restrictions are ready. */
public final class SpecialistRegistrationService {
    private SpecialistRegistrationService(){}
    public enum Result { REGISTERED, NOT_ELIGIBLE, EXPIRED, CAPACITY, WORKPLACE, HOME, PAYMENT, NATIVE_HOME_FAILED }
    private record Plan(Result failure,TownContext town,TownSavedData data,
                        SpecialistInvitations.Invitation entry, VillagerRecruitmentService.RecruitmentHome home,
                        RegisteredTownBuilding workplace,int cost){}

    public static Result check(ServerPlayerEntity player,VillagerEntity villager){
        var plan=plan(player,villager);
        return plan.failure()==null?Result.REGISTERED:plan.failure();
    }

    public static Result register(ServerPlayerEntity player,UUID id){
        if(player==null||id==null||!player.getServerWorld().getServer().isOnThread())return Result.NOT_ELIGIBLE;
        var world=player.getServerWorld();
        if(!(world.getEntity(id) instanceof VillagerEntity villager))return Result.NOT_ELIGIBLE;
        var plan=plan(player,villager);
        if(plan.failure()!=null)return plan.failure();
        var home=plan.home();
        boolean committed=plan.data().registerArrivedSpecialist(id,plan.entry().choice().role(),
                home.buildingId(),home.bed(),home.footprint(),plan.workplace().id(),
                ()->MCAIntegration.recruitResident(player,villager,home.bed(),home.landing(),true));
        if(!committed)return Result.NATIVE_HOME_FAILED;
        // Terminal record is deliberately retained. If the invitation file
        // survives a crash but the town file does not, fail closed instead of
        // offering a second paid employment transaction.
        SpecialistInvitations.get(world).markCommitted(plan.entry());
        if(!player.getAbilities().creativeMode)InventoryHelper.remove(player.getInventory(),TownMoney.feeCoin(),plan.cost());
        FarmWeedMaintenanceService.refreshTown(world,plan.town(),plan.data());
        return Result.REGISTERED;
    }

    private static Plan rejected(Result result){return new Plan(result,null,null,null,null,null,0);}

    private static Plan plan(ServerPlayerEntity player,VillagerEntity villager){
        if(player==null||villager==null)return rejected(Result.NOT_ELIGIBLE);
        var world=player.getServerWorld();
        var id=villager.getUuid();
        if(!world.getServer().isOnThread()||world.getEntity(id)!=villager
                ||!VillagerRecruitmentService.canInteract(player,villager))return rejected(Result.NOT_ELIGIBLE);
        var entry=SpecialistInvitations.get(world).find(id);
        if(entry==null||!entry.owner().equals(player.getUuid())
                ||!SpecialistRelocationService.valid(entry,villager))return rejected(Result.NOT_ELIGIBLE);
        if(entry.phase()==SpecialistInvitations.Phase.EXPIRED||entry.due(world.getServer().getOverworld().getTime()))
            return rejected(Result.EXPIRED);
        if(entry.phase()!=SpecialistInvitations.Phase.ARRIVED)return rejected(Result.NOT_ELIGIBLE);
        var witness=SpecialistArrival.get(villager);
        if(witness==null||!witness.matches(entry)||witness.time()!=entry.arrivedAt())return rejected(Result.NOT_ELIGIBLE);
        var registry=PlayerTownRegistry.get(world);
        var town=registry.getTownById(entry.townId()).orElse(null);
        if(town==null||!registry.isOwner(entry.townId(),player)
                ||VillagerRecruitmentService.alreadyResidentElsewhere(player,town,id)
                ||!MCAIntegration.supportsRecruitment(villager))return rejected(Result.NOT_ELIGIBLE);
        var data=TownSavedData.get(world,town.townId());
        var role=entry.choice().role();
        if(!data.canAddSpecialist(id,role))return rejected(Result.CAPACITY);
        var workplace=data.getRegisteredBuildings().stream().filter(b->role.workplace().equals(b.type())
                &&b.status()!=BuildingStatus.NEEDS_INSPECTION&&b.status()!=BuildingStatus.INFRASTRUCTURE_BLOCKED
                &&TownBuildingService.buildingBoundsLoaded(world,b))
                .filter(b->{var def=TownBuildingDefinition.get(b.type());return def!=null&&b.workers().size()<def.workersRequired();})
                .findFirst().orElse(null);
        if(workplace==null)return rejected(Result.WORKPLACE);
        var home=VillagerRecruitmentService.findHome(player,data,villager,true);
        if(home==null)return rejected(Result.HOME);
        int cost=MCATownsConfig.get().specialistRecruitmentCost;
        if(!player.getAbilities().creativeMode&&InventoryHelper.count(player.getInventory(),TownMoney.feeCoin())<cost)
            return rejected(Result.PAYMENT);
        return new Plan(null,town,data,entry,home,workplace,cost);
    }
}
