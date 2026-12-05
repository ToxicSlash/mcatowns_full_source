package com.example.mcatowns.town;

import com.example.mcatowns.util.InventoryHelper;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import java.util.UUID;

/** Paid home and specialist workplace upgrades. Purchased entitlement is
 * separate from effective tier; farms keep their automatic crop tiers. */
public final class BuildingUpgradeService {
    private BuildingUpgradeService() {}
    public record Quote(int purchased,int effective,int target,int tokens,int coins,int prosperity,
                        String rank,boolean eligible,String reason) {}
    public static boolean supported(String type) {
        return switch(type) {
            case "residence","civic_office","blacksmith","scholar","storehouse","granary","guard_post" -> true;
            default -> false;
        };
    }

    // Provisional initial workplace requirements, in addition to catalogue
    // score thresholds. Generic decorations cannot replace core workstations.
    static boolean hasCoreFurniture(String type,TownFurniture.Report report) {
        var categories=report.score().categories();
        return switch(type) {
            case "residence" -> categories.getOrDefault("bedding",0)>=1;
            case "civic_office" -> categories.getOrDefault("surfaces",0)>=1
                    && categories.getOrDefault("research",0)>=1;
            case "blacksmith" -> categories.getOrDefault("metalworking",0)>=2
                    && categories.getOrDefault("heating",0)>=1;
            case "scholar" -> categories.getOrDefault("books",0)>=1
                    && categories.getOrDefault("research",0)>=1;
            case "storehouse","granary" -> categories.getOrDefault("storage",0)>=2
                    && categories.getOrDefault("materials",0)>=1;
            case "guard_post" -> categories.getOrDefault("bedding",0)>=1
                    && categories.getOrDefault("training",0)>=1;
            default -> false;
        };
    }
    public static int effectiveTier(int purchased,int score,int threshold2,int threshold3,boolean valid) {
        if(!valid)return 1;
        if(purchased>=3 && score>=threshold3)return 3;
        if(purchased>=2 && score>=threshold2)return 2;
        return 1;
    }

    public static Quote quote(ServerPlayerEntity player,TownSavedData data,RegisteredTownBuilding building,TownFurniture.Report report) {
        int purchased=data.purchasedTier(building),target=purchased+1;
        int tokens=target==2?2:4,coins=target==2?4:8,prosperity=target==2?10:25;
        TownRank rank=target==2
                ? ("blacksmith".equals(building.type())||"scholar".equals(building.type())||"guard_post".equals(building.type())?TownRank.HAMLET:TownRank.CAMP)
                : TownRank.VILLAGE;
        String reason="";
        if(!supported(building.type())||target>3)reason="No further paid tier";
        else if(!PlayerTownRegistry.get(player.getServerWorld()).isOwner(data.getTownId(),player))reason="Town owner only";
        else if(!data.getTownRank().unlocks(rank))reason="Requires "+rank.displayName();
        else if(data.getProsperity()<prosperity)reason="Requires "+prosperity+" Prosperity";
        else if(building.status()==BuildingStatus.NEEDS_INSPECTION||building.status()==BuildingStatus.INFRASTRUCTURE_BLOCKED)reason="Building needs inspection";
        else if(!report.inspected()||!hasCoreFurniture(building.type(),report)
                ||report.score().total()<report.profile().threshold(target))reason="Furnishings incomplete";
        else if(player.squaredDistanceTo(building.anchor().toCenterPos())>64.0)reason="Stand near this building";
        else if(!player.getAbilities().creativeMode&&(TownTokenService.count(player.getInventory(),data)<tokens
                ||InventoryHelper.count(player.getInventory(),TownMoney.feeCoin())<coins))reason="Insufficient tokens or currency";
        return new Quote(purchased,building.tier(),target,tokens,coins,prosperity,rank.displayName(),reason.isEmpty(),reason);
    }

    static RegisteredTownBuilding applyInspection(TownSavedData data,RegisteredTownBuilding building,TownFurniture.Report report,boolean valid){
        if(!supported(building.type())||data.purchasedTier(building)<=1||(!report.inspected()&&valid))return building;
        int tier=effectiveTier(data.purchasedTier(building),report.score().total(),report.profile().threshold(2),
                report.profile().threshold(3),valid&&hasCoreFurniture(building.type(),report));
        return building.inspected(building.lastInspectionDay(),building.output(),building.cropState(),tier);
    }

    public static void buy(ServerPlayerEntity player,String type,UUID buildingId,int expectedPurchased) {
        if(!supported(type)||!TownBuildingService.isHoldingBlueprint(player))return;
        var world=player.getServerWorld();
        var town=PlayerTownRegistry.get(world).getOwnedTown(player.getUuid()).orElse(null);
        if(town==null||town.center().getSquaredDistance(player.getBlockPos())>64.0*64.0)return;
        var data=TownSavedData.get(world,town.townId());
        var building=data.getRegisteredBuildings().stream().filter(x->x.id().equals(buildingId)&&x.type().equals(type)).findFirst().orElse(null);
        if(building==null||expectedPurchased!=data.purchasedTier(building)||!TownBuildingService.buildingBoundsLoaded(world,building))return;
        var footprint=TownBuildingService.upgradeFootprint(world,data,building);
        if(footprint.isEmpty()||TownBuildingService.overlapsRegisteredStructure(world,data,footprint,building.id())){
            player.sendMessage(Text.literal("Building no longer meets its physical requirements."),true);return;
        }
        var report=TownFurniture.inspect(world,data,type,building.anchor(),building.id(),footprint);
        var quote=quote(player,data,building,report);
        if(!quote.eligible()){player.sendMessage(Text.literal(quote.reason()),true);return;}
        // Single server-thread transaction; both costs preflighted, no client-supplied prices.
        if(!data.recordPurchasedTier(building,quote.target()))return;
        if(!player.getAbilities().creativeMode){
            TownTokenService.spend(player.getInventory(),data,quote.tokens());
            InventoryHelper.remove(player.getInventory(),TownMoney.feeCoin(),quote.coins());
        }
        data.cacheFurnitureScore(building.id(),report.score().total());
        data.setFurnitureRevision(building.id(),TownFurniture.revision());
        data.setBuildingFootprint(building.id(),footprint);
        var upgraded=applyInspection(data,building,report,true);
        data.replaceBuilding(upgraded.withOutput(BuildingPerformance.calculateOutput(world,data,upgraded)));
        TownBuildingService.refreshDerivedValues(data);
        player.sendMessage(Text.literal(TownBuildingDefinition.get(type).displayName()+" upgraded to Tier "+quote.target()),true);
    }
}
