package com.example.mcatowns.town;

import com.example.mcatowns.config.MCATownsConfig;
import com.example.mcatowns.integration.MCAIntegration;
import com.example.mcatowns.integration.QuestIntegration;
import com.example.mcatowns.network.ModNetworking;
import com.example.mcatowns.network.VillagerTownView;
import com.example.mcatowns.util.InventoryHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.List;
import java.util.UUID;

public final class VillagerRecruitmentService {
    private VillagerRecruitmentService() {
    }

    public static void open(ServerPlayerEntity player, VillagerEntity villager) {
        if (!canInteract(player, villager)) return;
        TownContext town = PlayerTownRegistry.get(player.getServerWorld()).getOwnedTown(player.getUuid()).orElse(null);
        if (town == null) return;
        TownSavedData data = TownSavedData.get(player.getServerWorld(), town.townId());
        UUID id = villager.getUuid();
        boolean employed = data.getResidents().contains(id);
        SpecialistType specialist = employed ? SpecialistType.fromId(data.getSpecialists().get(id))
                : pendingRole(player,villager);
        boolean introduced = employed || specialist == null || QuestIntegration.introductionsComplete(player, id);
        int hearts = MCAIntegration.getHearts(player, villager);
        int cost = specialist == null ? MCATownsConfig.get().residentRecruitmentCost
                : MCATownsConfig.get().specialistRecruitmentCost;
        // Keep the preview in the same order as the ordinary recruitment checks.
        String recruitmentFeedback = "";
        if (!employed && specialist == null) {
            if(data.getResidents().size()>=data.getPopulationCapacity())recruitmentFeedback="Increase the town's housing capacity.";
            else if(hearts<MCATownsConfig.get().residentFriendshipHearts)
                recruitmentFeedback="Friendship: "+hearts+"/"+MCATownsConfig.get().residentFriendshipHearts+" hearts.";
            else if(!MCAIntegration.supportsRecruitment(villager))recruitmentFeedback="This villager cannot be recruited through MCA.";
            else if(alreadyResidentElsewhere(player,town,id))recruitmentFeedback="This villager already belongs to another town.";
            else if(findHome(player,data,villager)==null)recruitmentFeedback="Provide an available bed in a usable registered residence.";
            else if(!player.getAbilities().creativeMode&&InventoryHelper.count(player.getInventory(),currencyItem())<cost)
                recruitmentFeedback="Currency: "+InventoryHelper.count(player.getInventory(),currencyItem())+"/"+cost+".";
        }else if(!employed)recruitmentFeedback="Specialist invitation unavailable.";
        boolean canInvite = !employed && specialist == null && recruitmentFeedback.isEmpty()
                && canRecruit(data,id,specialist,hearts,introduced);
        String recruitmentPhase="",registrationRequirement="";
        long remainingTicks=0;
        if(SpecialistLifecycleActivation.enabled()&&!employed&&specialist!=null){
            var entry=SpecialistInvitations.get(player.getServerWorld()).find(id);
            if(entry==null){
                recruitmentPhase="OFFER";
                var offer=SpecialistInvitationService.offer(player,villager);
                canInvite=offer.eligible();
                recruitmentFeedback=offer.reason();
                cost=0;
            }else if(!entry.owner().equals(player.getUuid())||!entry.townId().equals(town.townId())){
                recruitmentPhase="UNAVAILABLE";
                recruitmentFeedback="This invitation belongs to another town or player.";
                canInvite=false;
                cost=0;
            }else{
                long now=player.getServerWorld().getServer().getOverworld().getTime();
                recruitmentPhase=entry.due(now)?"EXPIRED":entry.phase().name();
                canInvite=false;
                recruitmentFeedback="";
                if("ARRIVED".equals(recruitmentPhase)){
                    var result=SpecialistRegistrationService.check(player,villager);
                    canInvite=result==SpecialistRegistrationService.Result.REGISTERED;
                    registrationRequirement=result.name();
                    remainingTicks=Math.max(0,Math.min(SpecialistTravelPolicy.WAIT_TICKS,
                            SpecialistTravelPolicy.deadline(entry.arrivedAt())-now));
                }else cost=0;
            }
        }
        List<VillagerTownView.ResearchOption> research = employed && specialist != null
                ? TownResearchDefinition.forSpecialist(specialist).stream()
                    .filter(definition -> definition.availableAt(data.getTownRank()) || data.isBuildingUnlocked(definition.buildingId()))
                    .map(definition -> {
                    TownBuildingDefinition building = TownBuildingDefinition.get(definition.buildingId());
                    return new VillagerTownView.ResearchOption(definition.id(), building.displayName(),
                            data.isBuildingUnlocked(definition.buildingId()), definition.scraps(), definition.greatEssence(),
                            definition.currency(), definition.townTokens());
                }).toList() : List.of();
        int level = data.getSpecialistLevel(id);
        int homeTier = 0;
        int workplaceTier = 0;
        if (level > 0 && specialist != null) {
            var home = data.getSpecialistHome(id);
            var nativeHome = villager.getBrain().getOptionalMemory(net.minecraft.entity.ai.brain.MemoryModuleType.HOME);
            // Older hires have no recorded residence. Resolve only their exact
            // actual native bed against saved registered geometry, on demand.
            if (home == null && nativeHome.filter(pos -> pos.getDimension().equals(player.getServerWorld().getRegistryKey())).isPresent()) {
                var bed = nativeHome.get().getPos();
                for (var building : data.getRegisteredBuildings()) {
                    if (data.setSpecialistHome(id, building.id(), bed)) break;
                }
                home = data.getSpecialistHome(id);
            }
            if (home != null && nativeHome.filter(pos -> pos.getDimension().equals(player.getServerWorld().getRegistryKey())
                    && pos.getPos().equals(homeBed(data, id))).isPresent()) {
                for (var building : data.getRegisteredBuildings()) {
                    if (building.id().equals(home.buildingId()) && usable(building)
                            && data.getBuildingFootprint(building.id()).contains(home.bed())) {
                        homeTier = building.tier();
                        break;
                    }
                }
            }
            var workplace = TownWorkforceSystem.assignedBuilding(data, id);
            if (workplace != null && specialist.workplace().equals(workplace.type()) && usable(workplace)) {
                workplaceTier = workplace.tier();
            }
        }
        var repair=BlacksmithRepairService.quote(player,data,id);
        var study=ScholarStudyService.quote(player,data,id);
        ModNetworking.openVillagerTown(player, new VillagerTownView(villager.getUuid(), villager.getDisplayName().getString(),
                hearts, specialist == null ? "" : specialist.displayName(), introduced, employed, canInvite, cost, research,
                level, homeTier, workplaceTier,repair.itemId(),repair.damage(),repair.cost(),repair.eligible(),
                study.inputId(),study.outputId(),study.essenceCost(),study.eligible(),recruitmentPhase,registrationRequirement,remainingTicks,
                recruitmentFeedback,repair.reason(),study.reason()));
    }

    /** Separate explicit actions: a replayed invitation must never register a villager. */
    public static void specialistAction(ServerPlayerEntity player,UUID id,boolean register){
        if(!SpecialistLifecycleActivation.enabled()||!player.getServerWorld().getServer().isOnThread())return;
        if(!(player.getServerWorld().getEntity(id) instanceof VillagerEntity villager)||!canInteract(player,villager))return;
        if(register){
            var result=SpecialistRegistrationService.register(player,id);
            if(result!=SpecialistRegistrationService.Result.REGISTERED)
                player.sendMessage(Text.literal("Specialist registration: "+result.name().toLowerCase(java.util.Locale.ROOT).replace('_',' ')),true);
            else player.sendMessage(Text.literal("Specialist registered."),false);
        }else if(!SpecialistInvitationService.invite(player,villager)){
            player.sendMessage(Text.translatable("text.mcatowns.recruitment_requirements_missing"),true);
        }else if(villager.getCustomer() instanceof ServerPlayerEntity customer){
            customer.closeHandledScreen();
        }
        if(canInteract(player,villager))open(player,villager);
    }

    public static void recruit(ServerPlayerEntity player, UUID villagerId) {
        Entity entity = player.getServerWorld().getEntity(villagerId);
        if (!(entity instanceof VillagerEntity villager) || !canInteract(player, villager)) return;
        TownContext town = PlayerTownRegistry.get(player.getServerWorld()).getOwnedTown(player.getUuid()).orElse(null);
        if (town == null) return;
        TownSavedData data = TownSavedData.get(player.getServerWorld(), town.townId());
        SpecialistType specialist = pendingRole(player,villager);
        if(specialist!=null){
            player.sendMessage(Text.translatable("text.mcatowns.recruitment_requirements_missing"),true);
            return;
        }
        int hearts = MCAIntegration.getHearts(player, villager);
        int cost = specialist == null ? MCATownsConfig.get().residentRecruitmentCost
                : MCATownsConfig.get().specialistRecruitmentCost;
        Item currency = currencyItem();
        boolean introduced = specialist == null || QuestIntegration.introductionsComplete(player, villagerId);
        if (!canRecruit(data, villagerId, specialist, hearts, introduced)
                || !MCAIntegration.supportsRecruitment(villager)
                || alreadyResidentElsewhere(player, town, villagerId)
                || !player.getAbilities().creativeMode && InventoryHelper.count(player.getInventory(), currency) < cost) {
            player.sendMessage(Text.translatable("text.mcatowns.recruitment_requirements_missing"), true);
            return;
        }
        var home = findHome(player, data, villager);
        if (home == null || !MCAIntegration.recruitResident(player, villager, home.bed(), home.landing())) {
            player.sendMessage(Text.translatable("text.mcatowns.recruitment_failed"), true);
            return;
        }
        boolean added = specialist == null ? data.addResident(villagerId) : data.addSpecialist(villagerId, specialist.id());
        if (!added) return;
        if (specialist != null) {
            // Persist the exact registered residence, not a free-floating home tier.
            data.setBuildingFootprint(home.buildingId(), home.footprint());
            data.setSpecialistHome(villagerId, home.buildingId(), home.bed());
        }
        if (!player.getAbilities().creativeMode) InventoryHelper.remove(player.getInventory(), currency, cost);
        data.setPopulation(data.getResidents().size());
        TownWorkforceSystem.refresh(data);
        com.example.mcatowns.integration.FarmWeedMaintenanceService.refreshTown(player.getServerWorld(), town, data);
        player.sendMessage(Text.translatable("text.mcatowns.villager_recruited", villager.getDisplayName()), false);
    }

    private static SpecialistType pendingRole(ServerPlayerEntity player,VillagerEntity villager){
        var decision=SpecialistCandidate.get(villager);
        if(decision!=null&&decision.choice()!=null)return decision.choice().role();
        return TownSpecialistRegistry.get(player.getServerWorld()).get(villager.getUuid()).orElse(null);
    }

    static boolean canInteract(ServerPlayerEntity player, VillagerEntity villager) {
        return villager.isAlive() && !villager.isBaby() && villager.getWorld() == player.getWorld()
                && player.squaredDistanceTo(villager) <= 36.0;
    }

    private static boolean usable(RegisteredTownBuilding building) {
        return building.status() != BuildingStatus.NEEDS_INSPECTION
                && building.status() != BuildingStatus.INFRASTRUCTURE_BLOCKED;
    }

    private static net.minecraft.util.math.BlockPos homeBed(TownSavedData data, UUID id) {
        var home = data.getSpecialistHome(id);
        return home == null ? null : home.bed();
    }

    record RecruitmentHome(UUID buildingId, net.minecraft.util.math.BlockPos bed,
                                   net.minecraft.util.math.BlockPos landing,
                                   List<net.minecraft.util.math.BlockPos> footprint) { }

    static boolean alreadyResidentElsewhere(ServerPlayerEntity player, TownContext own, UUID id) {
        var world = player.getServerWorld();
        return TownManager.getTickContexts(world).stream().anyMatch(town -> !town.townId().equals(own.townId())
                && TownSavedData.get(world, town.townId()).getResidents().contains(id));
    }

    /** Inspect only already loaded registered residences. Native bed tickets,
     * rather than abstract population capacity alone, decide accommodation. */
    private static RecruitmentHome findHome(ServerPlayerEntity player, TownSavedData data, VillagerEntity villager) {
        return findHome(player,data,villager,false);
    }

    static RecruitmentHome findHome(ServerPlayerEntity player,TownSavedData data,VillagerEntity villager,boolean specialist) {
        var world = player.getServerWorld();
        for (var building : data.getRegisteredBuildings()) {
            if (!"residence".equals(building.type())
                    || building.status() == BuildingStatus.NEEDS_INSPECTION
                    || building.status() == BuildingStatus.INFRASTRUCTURE_BLOCKED
                    || !TownBuildingService.buildingBoundsLoaded(world, building)) continue;
            var footprint = TownBuildingService.residenceFootprint(world, building.anchor());
            for (var bed : footprint) {
                if (!world.isChunkLoaded(bed) || specialist && data.specialistBedReserved(bed)) continue;
                var state = world.getBlockState(bed);
                if (!(state.getBlock() instanceof net.minecraft.block.BedBlock)
                        || state.get(net.minecraft.block.BedBlock.PART) != net.minecraft.block.enums.BedPart.HEAD
                        || (!MCAIntegration.hasAvailableHome(world, bed)
                            && !(specialist&&MCAIntegration.ownsNativeHome(world,villager,bed)))) continue;
                for (var landing : footprint) {
                    if (landing.getSquaredDistance(bed) > 16 || !world.isChunkLoaded(landing)
                            || !world.getWorldBorder().contains(landing) || !world.getBlockState(landing).isAir()
                            || !world.getBlockState(landing.up()).isAir()
                            || !world.getBlockState(landing.down()).isSolidBlock(world, landing.down())) continue;
                    var box = villager.getBoundingBox().offset(landing.getX() + .5 - villager.getX(),
                            landing.getY() - villager.getY(), landing.getZ() + .5 - villager.getZ());
                    if (world.isSpaceEmpty(villager, box)) return new RecruitmentHome(building.id(), bed, landing, footprint);
                }
            }
        }
        return null;
    }

    static boolean hasUsableWorkplace(TownSavedData data, SpecialistType specialist) {
        return specialist != null && data.getRegisteredBuildings().stream().anyMatch(building ->
                specialist.workplace().equals(building.type())
                && building.status() != BuildingStatus.NEEDS_INSPECTION
                && building.status() != BuildingStatus.INFRASTRUCTURE_BLOCKED);
    }

    static boolean canRecruit(TownSavedData data, UUID id, SpecialistType specialist, int hearts, boolean introduced) {
        return id != null && !data.getResidents().contains(id)
                && data.getResidents().size() < data.getPopulationCapacity()
                && hearts >= MCATownsConfig.get().residentFriendshipHearts && introduced
                && (specialist == null || data.canAddSpecialist(id, specialist) && hasUsableWorkplace(data, specialist));
    }

    private static Item currencyItem() {
        return TownMoney.feeCoin();
    }
}
