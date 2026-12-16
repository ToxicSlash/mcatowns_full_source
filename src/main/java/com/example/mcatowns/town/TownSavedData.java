package com.example.mcatowns.town;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

import java.util.*;

public class TownSavedData extends PersistentState {
    private static final int DATA_VERSION = 8;
    public static final int MAX_BUILDING_FOOTPRINT = 2048;
    private static final int MAX_SAVED_BUILDINGS = 256;
    private static final int MAX_SAVED_WORKERS_PER_BUILDING = 16;
    private String townId = "default";
    private int treasury = 0;
    private int happiness = 50;
    private int foodReserves = 50;
    private int weeklyTaxIncome = 0;
    private int population = 0;
    private int jobless = 0;
    private int defenseRating = 0;
    private int unrest = 0;
    private int barracksLevel = 0;
    private int taxRate = 1;
    private int immigrationChance = 0;
    private int buildingBonusScore = 0;
    private int dailyFoodConsumed = 0;
    private int dailyFoodProduced = 0;
    private int detectedQuarryBuildings = 0;
    private int detectedWorkshopBuildings = 0;
    private int detectedMarketBuildings = 0;
    private int detectedTradingPostBuildings = 0;
    private int detectedCropFarmBuildings = 0;
    private int invalidCropFarmBuildings = 0;
    private int activeBakeryBuildings = 0;
    private int inactiveBakeryBuildings = 0;
    private int detectedButcherBuildings = 0;
    private int detectedFishermansHutBuildings = 0;
    private boolean tradingPostLinked = false;
    private int dailyQuarryYield = 0;
    private int dailyFoodPotential = 0;
    private String activeRandomEvent = "";
    private long activeRandomEventUntilDay = -1L;
    private long lastRandomEventDay = -1L;
    private long nextRandomEventDay = -1L;
    private int eventFarmOutputPercent = 100;
    private int eventQuarryOutputPercent = 100;
    private int eventTaxPercent = 100;
    private int eventWorkforcePercent = 100;
    private int eventDefenseBonus = 0;
    private int eventHappinessModifier = 0;
    private int eventExtraFoodDemand = 0;
    private int refugeePopulationBonus = 0;
    private int workforceAvailable = 0;
    private int workforceRequired = 0;
    private int workforceEfficiencyPercent = 100;
    private int businessActivityScore = 0;
    private int businessTaxBonusPercent = 0;
    private long lastCaravanDay = -1L;
    private long nextCaravanDay = -1L;
    private String lastCaravanType = "";
    private int caravanDefenseBonus = 0;
    private long caravanDefenseUntilDay = -1L;
    private int caravanPopulationBonus = 0;
    private long caravanPopulationUntilDay = -1L;
    private boolean hasTreasuryBuilding = false;
    private int detectedTreasuryBuildings = 0;
    private int detectedBarracksBuildings = 0;
    private int detectedArmoryBuildings = 0;
    private int detectedTownHallBuildings = 0;
    private String townName = "New Settlement";
    private BlockPos townCenter = BlockPos.ORIGIN;
    private TownRank townRank = TownRank.UNRANKED;
    private int prosperity = 0;
    private int prosperityBase = 0;
    private int pendingTownTokens = 0;
    private int pendingBevelRewards = 0;
    private UUID tokenIdentity = UUID.randomUUID();
    private int specialistCount = 0;
    private int populationCapacity = 0;
    private int foodCapacity = 0;
    private final Map<Long, RegisteredTownBuilding> registeredBuildings = new LinkedHashMap<>();
    private final Map<UUID, List<BlockPos>> buildingFootprints = new HashMap<>();
    // Runtime-only cache version. A newly loaded instance always has its own identity.
    private long farmCacheRevision;
    public long farmCacheRevision() { return farmCacheRevision; }
    private void invalidateFarmCache() { farmCacheRevision++; }

    private static boolean farmCacheChanged(RegisteredTownBuilding before, RegisteredTownBuilding after) {
        boolean wasFarm = "farm".equals(before.type()), isFarm = "farm".equals(after.type());
        if (wasFarm != isFarm) return true;
        if (!isFarm) return false;
        return !before.anchor().equals(after.anchor()) || !before.minPos().equals(after.minPos())
                || !before.maxPos().equals(after.maxPos()) || before.status() != after.status()
                || !before.workers().equals(after.workers());
    }
    // Last verified score survives restart/unload; refreshed on loaded inspections.
    private final Map<UUID,Integer> furnitureScores = new HashMap<>();
    // Runtime-only: startup/reload revalidate paid entitlements when loaded.
    private final Map<UUID,Long> furnitureRevisions = new HashMap<>();
    long furnitureRevision(UUID id){return furnitureRevisions.getOrDefault(id,-1L);}
    void setFurnitureRevision(UUID id,long revision){furnitureRevisions.put(id,revision);}
    void invalidateFurniture(UUID id){furnitureRevisions.remove(id);}
    // Paid entitlement is separate from the building's active/effective tier.
    private final Map<UUID,Integer> purchasedBuildingTiers = new HashMap<>();
    public int purchasedTier(RegisteredTownBuilding building) {
        return purchasedBuildingTiers.getOrDefault(building.id(),building.tier());
    }
    boolean recordPurchasedTier(RegisteredTownBuilding building,int tier) {
        if(getBuildingAt(building.anchor())==null || !getBuildingAt(building.anchor()).id().equals(building.id())
                || tier!=purchasedTier(building)+1 || tier>3)return false;
        purchasedBuildingTiers.put(building.id(),tier);markDirty();return true;
    }
    public int getFurnitureScore(UUID id) { return furnitureScores.getOrDefault(id,0); }
    public void cacheFurnitureScore(UUID id,int score) {
        int value=Math.max(0,Math.min(128,score));
        if(getFurnitureScore(id)!=value){furnitureScores.put(id,value);markDirty();}
    }
    private final Set<String> researchUnlocks = new HashSet<>();
    private final Set<String> claimedDecrees = new HashSet<>();
    private final Set<UUID> residents = new HashSet<>();
    private final Map<UUID, String> specialists = new HashMap<>();
    // Only non-default levels and explicit home assignments need extra storage.
    private final Map<UUID, Integer> specialistLevels = new HashMap<>();
    private final Map<UUID, SpecialistHome> specialistHomes = new HashMap<>();

    public record SpecialistHome(UUID buildingId, BlockPos bed) {
        public SpecialistHome {
            Objects.requireNonNull(buildingId);
            bed = Objects.requireNonNull(bed).toImmutable();
        }
    }
    private long lastProgressionDay = -1L;
    private TownRequest activeRequest;
    private long nextRequestDay = 0L;
    private int bountyKills = 0;
    private int mcaNormalTaxIncome = 0;
    private int weightedMcaTaxIncome = 0;
    private int addonTaxIncomeBase = 0;
    private int weeklyAddonTaxContribution = 0;
    private int weeklyMcaTaxContribution = 0;
    private int pendingEmeraldPayout = 0;
    private int bonusSourceFlags = 0;
    private int lastRaidId = -1;
    private long lastRaidImpactTick = -9999L;
    private long lastTaxCollectionDay = 0L;
    private long lastStatsRefreshDay = 0L;
    private long lastFoodCycleDay = -1L;
    private long lastFestivalDay = -9999L;

    public static TownSavedData create() {
        return new TownSavedData();
    }

    public static TownSavedData fromNbt(NbtCompound nbt) {
        TownSavedData data = new TownSavedData();
        data.townId = nbt.getString("TownId");
        data.treasury = nbt.getInt("Treasury");
        data.happiness = nbt.getInt("Happiness");
        data.foodReserves = nbt.getInt("FoodReserves");
        data.weeklyTaxIncome = nbt.getInt("WeeklyTaxIncome");
        data.population = nbt.getInt("Population");
        data.jobless = nbt.getInt("Jobless");
        data.defenseRating = nbt.getInt("DefenseRating");
        data.unrest = nbt.getInt("Unrest");
        data.barracksLevel = nbt.getInt("BarracksLevel");
        data.taxRate = nbt.getInt("TaxRate");
        data.immigrationChance = nbt.getInt("ImmigrationChance");
        data.buildingBonusScore = nbt.getInt("BuildingBonusScore");
        data.dailyFoodConsumed = nbt.getInt("DailyFoodConsumed");
        data.dailyFoodProduced = nbt.getInt("DailyFoodProduced");
        data.detectedQuarryBuildings = nbt.getInt("DetectedQuarryBuildings");
        data.detectedWorkshopBuildings = nbt.getInt("DetectedWorkshopBuildings");
        data.detectedMarketBuildings = nbt.getInt("DetectedMarketBuildings");
        data.detectedTradingPostBuildings = nbt.getInt("DetectedTradingPostBuildings");
        data.detectedCropFarmBuildings = nbt.getInt("DetectedCropFarmBuildings");
        data.invalidCropFarmBuildings = nbt.getInt("InvalidCropFarmBuildings");
        data.activeBakeryBuildings = nbt.getInt("ActiveBakeryBuildings");
        data.inactiveBakeryBuildings = nbt.getInt("InactiveBakeryBuildings");
        data.detectedButcherBuildings = nbt.getInt("DetectedButcherBuildings");
        data.detectedFishermansHutBuildings = nbt.getInt("DetectedFishermansHutBuildings");
        data.tradingPostLinked = nbt.getBoolean("TradingPostLinked");
        data.dailyQuarryYield = nbt.getInt("DailyQuarryYield");
        data.dailyFoodPotential = nbt.getInt("DailyFoodPotential");
        data.activeRandomEvent = nbt.getString("ActiveRandomEvent");
        data.activeRandomEventUntilDay = nbt.contains("ActiveRandomEventUntilDay") ? nbt.getLong("ActiveRandomEventUntilDay") : -1L;
        data.lastRandomEventDay = nbt.contains("LastRandomEventDay") ? nbt.getLong("LastRandomEventDay") : -1L;
        data.nextRandomEventDay = nbt.contains("NextRandomEventDay") ? nbt.getLong("NextRandomEventDay") : -1L;
        data.eventFarmOutputPercent = nbt.contains("EventFarmOutputPercent") ? nbt.getInt("EventFarmOutputPercent") : 100;
        data.eventQuarryOutputPercent = nbt.contains("EventQuarryOutputPercent") ? nbt.getInt("EventQuarryOutputPercent") : 100;
        data.eventTaxPercent = nbt.contains("EventTaxPercent") ? nbt.getInt("EventTaxPercent") : 100;
        data.eventWorkforcePercent = nbt.contains("EventWorkforcePercent") ? nbt.getInt("EventWorkforcePercent") : 100;
        data.eventDefenseBonus = nbt.getInt("EventDefenseBonus");
        data.eventHappinessModifier = nbt.getInt("EventHappinessModifier");
        data.eventExtraFoodDemand = nbt.getInt("EventExtraFoodDemand");
        data.refugeePopulationBonus = nbt.getInt("RefugeePopulationBonus");
        data.workforceAvailable = nbt.getInt("WorkforceAvailable");
        data.workforceRequired = nbt.getInt("WorkforceRequired");
        data.workforceEfficiencyPercent = nbt.contains("WorkforceEfficiencyPercent") ? nbt.getInt("WorkforceEfficiencyPercent") : 100;
        data.businessActivityScore = nbt.getInt("BusinessActivityScore");
        data.businessTaxBonusPercent = nbt.getInt("BusinessTaxBonusPercent");
        data.lastCaravanDay = nbt.contains("LastCaravanDay") ? nbt.getLong("LastCaravanDay") : -1L;
        data.nextCaravanDay = nbt.contains("NextCaravanDay") ? nbt.getLong("NextCaravanDay") : -1L;
        data.lastCaravanType = nbt.getString("LastCaravanType");
        data.caravanDefenseBonus = nbt.getInt("CaravanDefenseBonus");
        data.caravanDefenseUntilDay = nbt.contains("CaravanDefenseUntilDay") ? nbt.getLong("CaravanDefenseUntilDay") : -1L;
        data.caravanPopulationBonus = nbt.getInt("CaravanPopulationBonus");
        data.caravanPopulationUntilDay = nbt.contains("CaravanPopulationUntilDay") ? nbt.getLong("CaravanPopulationUntilDay") : -1L;
        data.hasTreasuryBuilding = nbt.getBoolean("HasTreasuryBuilding");
        data.detectedTreasuryBuildings = nbt.getInt("DetectedTreasuryBuildings");
        data.detectedBarracksBuildings = nbt.getInt("DetectedBarracksBuildings");
        data.detectedArmoryBuildings = nbt.getInt("DetectedArmoryBuildings");
        data.detectedTownHallBuildings = nbt.getInt("DetectedTownHallBuildings");
        data.townName = nbt.contains("TownName") ? nbt.getString("TownName") : "New Settlement";
        data.townCenter = nbt.contains("TownCenter") ? BlockPos.fromLong(nbt.getLong("TownCenter")) : BlockPos.ORIGIN;
        // Saves made before progression ranks existed started at Camp.
        data.townRank = nbt.contains("TownRank") ? TownRank.fromName(nbt.getString("TownRank")) : TownRank.CAMP;
        data.prosperity = Math.max(0, Math.min(data.townRank.maxProsperity(), nbt.getInt("Prosperity")));
        int savedProsperityBase = nbt.contains("ProsperityBase")
                ? nbt.getInt("ProsperityBase") : nbt.getInt("ProsperityFloor");
        data.prosperityBase = Math.max(0, Math.min(data.townRank.maxProsperity(), savedProsperityBase));
        data.pendingTownTokens = Math.max(0, nbt.contains("PendingTownTokens") ? nbt.getInt("PendingTownTokens") : nbt.getInt("TownTokens"));
        data.pendingBevelRewards = Math.max(0, nbt.getInt("PendingBevelRewards"));
        if (nbt.containsUuid("TokenIdentity")) data.tokenIdentity = nbt.getUuid("TokenIdentity");
        else data.markDirty();
        data.specialistCount = Math.max(0, nbt.getInt("SpecialistCount"));
        for (long position : nbt.getLongArray("RegisteredBuildings")) {
            data.registeredBuildings.put(position, RegisteredTownBuilding.legacy("legacy", BlockPos.fromLong(position)));
        }
        NbtList buildings = nbt.getList("TypedBuildings", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < Math.min(buildings.size(), MAX_SAVED_BUILDINGS); i++) {
            NbtCompound building = buildings.getCompound(i);
            String type = building.getString("Type");
            if (!type.isBlank()) {
                BlockPos anchor = BlockPos.fromLong(building.getLong("Pos"));
                UUID id = building.containsUuid("Id") ? building.getUuid("Id") : UUID.randomUUID();
                int tier = building.contains("Tier") ? building.getInt("Tier") : 1;
                BlockPos min = building.contains("MinPos") ? BlockPos.fromLong(building.getLong("MinPos")) : anchor;
                BlockPos max = building.contains("MaxPos") ? BlockPos.fromLong(building.getLong("MaxPos")) : anchor;
                BuildingStatus status = BuildingStatus.fromName(building.getString("Status"));
                int output = building.contains("Output") ? building.getInt("Output")
                        : building.contains("Quality") ? building.getInt("Quality") : 100;
                List<UUID> workers = new ArrayList<>();
                NbtList workerList = building.getList("Workers", NbtElement.COMPOUND_TYPE);
                for (int workerIndex = 0; workerIndex < Math.min(workerList.size(), MAX_SAVED_WORKERS_PER_BUILDING); workerIndex++) {
                    NbtCompound worker = workerList.getCompound(workerIndex);
                    if (worker.containsUuid("Id")) workers.add(worker.getUuid("Id"));
                }
                long inspected = building.contains("LastInspectionDay") ? building.getLong("LastInspectionDay") : -1L;
                int cropState = building.getInt("CropState");
                data.registeredBuildings.put(anchor.asLong(), new RegisteredTownBuilding(id, type, tier, anchor,
                        min, max, status, output, workers, inspected, cropState));
                if(building.contains("PurchasedTier")) data.purchasedBuildingTiers.put(id,Math.max(tier,Math.min(3,building.getInt("PurchasedTier"))));
                if(building.contains("FurnitureScore")) data.furnitureScores.put(id,Math.max(0,Math.min(128,building.getInt("FurnitureScore"))));
                List<BlockPos> footprint = Arrays.stream(building.getLongArray("Footprint"))
                        .limit(MAX_BUILDING_FOOTPRINT).mapToObj(BlockPos::fromLong).toList();
                data.putBuildingFootprint(id, footprint);
            }
        }
        for (String unlock : nbt.getList("ResearchUnlocks", NbtElement.STRING_TYPE).stream()
                .map(NbtElement::asString).toList()) {
            data.researchUnlocks.add(unlock);
        }
        for (var entry : nbt.getList("ClaimedDecrees", NbtElement.STRING_TYPE)) {
            if (com.example.mcatowns.integration.TownDecreeService.isTownDecree(entry.asString()))
                data.claimedDecrees.add(entry.asString());
        }
        NbtList residents = nbt.getList("Residents", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < residents.size(); i++) {
            NbtCompound resident = residents.getCompound(i);
            if (resident.containsUuid("Id")) data.residents.add(resident.getUuid("Id"));
        }
        NbtList specialists = nbt.getList("TownSpecialists", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < specialists.size(); i++) {
            NbtCompound specialist = specialists.getCompound(i);
            if (specialist.containsUuid("Id") && !specialist.getString("Type").isBlank()) {
                UUID id = specialist.getUuid("Id");
                data.specialists.put(id, specialist.getString("Type"));
                int level = Math.max(1, specialist.getInt("Level"));
                if (level > 1) data.specialistLevels.put(id, level);
                else data.specialistLevels.remove(id);
                if (specialist.containsUuid("HomeBuilding") && specialist.contains("HomeBed", NbtElement.LONG_TYPE)) {
                    data.specialistHomes.put(id, new SpecialistHome(specialist.getUuid("HomeBuilding"),
                            BlockPos.fromLong(specialist.getLong("HomeBed"))));
                } else data.specialistHomes.remove(id);
            }
        }
        data.specialistCount = data.specialists.isEmpty() ? data.specialistCount : data.specialists.size();
        data.populationCapacity = Math.max(0, nbt.getInt("PopulationCapacity"));
        data.foodCapacity = Math.max(0, nbt.getInt("FoodCapacity"));
        data.lastProgressionDay = nbt.contains("LastProgressionDay") ? nbt.getLong("LastProgressionDay") : -1L;
        data.nextRequestDay = nbt.getLong("NextRequestDay");
        data.bountyKills = Math.max(0, nbt.getInt("BountyKills"));
        if (nbt.contains("ActiveRequest", NbtElement.COMPOUND_TYPE)) {
            NbtCompound request = nbt.getCompound("ActiveRequest");
            Map<String, Integer> requirements = new LinkedHashMap<>();
            NbtList items = request.getList("Requirements", NbtElement.COMPOUND_TYPE);
            for (int i = 0; i < items.size(); i++) {
                NbtCompound item = items.getCompound(i);
                if (!item.getString("Item").isBlank()) requirements.put(item.getString("Item"), item.getInt("Count"));
            }
            try {
                data.activeRequest = new TownRequest(request.getString("Id"), request.getString("Name"),
                        TownRequest.Type.valueOf(request.getString("Type")), requirements, request.getLong("DueDay"),
                        request.getInt("ProsperityReward"), request.getInt("TokenReward"),
                        Math.max(0, Math.min(1024, request.getInt("BevelReward"))));
            } catch (IllegalArgumentException ignored) { }
        }
        data.mcaNormalTaxIncome = nbt.getInt("McaNormalTaxIncome");
        data.weightedMcaTaxIncome = nbt.getInt("WeightedMcaTaxIncome");
        data.addonTaxIncomeBase = nbt.getInt("AddonTaxIncomeBase");
        data.weeklyAddonTaxContribution = nbt.getInt("WeeklyAddonTaxContribution");
        data.weeklyMcaTaxContribution = nbt.getInt("WeeklyMcaTaxContribution");
        data.pendingEmeraldPayout = nbt.getInt("PendingEmeraldPayout");
        data.bonusSourceFlags = nbt.getInt("BonusSourceFlags");
        data.lastRaidId = nbt.contains("LastRaidId") ? nbt.getInt("LastRaidId") : -1;
        data.lastRaidImpactTick = nbt.contains("LastRaidImpactTick") ? nbt.getLong("LastRaidImpactTick") : -9999L;
        data.lastTaxCollectionDay = nbt.getLong("LastTaxCollectionDay");
        data.lastStatsRefreshDay = nbt.getLong("LastStatsRefreshDay");
        data.lastFoodCycleDay = nbt.contains("LastFoodCycleDay") ? nbt.getLong("LastFoodCycleDay") : -1L;
        data.lastFestivalDay = nbt.getLong("LastFestivalDay");
        return data;
    }

    public NbtCompound snapshotNbt() { return writeNbt(new NbtCompound()); }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        nbt.putInt("MCATownsDataVersion", DATA_VERSION);
        nbt.putString("TownId", townId);
        nbt.putInt("Treasury", treasury);
        nbt.putInt("Happiness", happiness);
        nbt.putInt("FoodReserves", foodReserves);
        nbt.putInt("WeeklyTaxIncome", weeklyTaxIncome);
        nbt.putInt("Population", population);
        nbt.putInt("Jobless", jobless);
        nbt.putInt("DefenseRating", defenseRating);
        nbt.putInt("Unrest", unrest);
        nbt.putInt("BarracksLevel", barracksLevel);
        nbt.putInt("TaxRate", taxRate);
        nbt.putInt("ImmigrationChance", immigrationChance);
        nbt.putInt("BuildingBonusScore", buildingBonusScore);
        nbt.putInt("DailyFoodConsumed", dailyFoodConsumed);
        nbt.putInt("DailyFoodProduced", dailyFoodProduced);
        nbt.putInt("DetectedQuarryBuildings", detectedQuarryBuildings);
        nbt.putInt("DetectedWorkshopBuildings", detectedWorkshopBuildings);
        nbt.putInt("DetectedMarketBuildings", detectedMarketBuildings);
        nbt.putInt("DetectedTradingPostBuildings", detectedTradingPostBuildings);
        nbt.putInt("DetectedCropFarmBuildings", detectedCropFarmBuildings);
        nbt.putInt("InvalidCropFarmBuildings", invalidCropFarmBuildings);
        nbt.putInt("ActiveBakeryBuildings", activeBakeryBuildings);
        nbt.putInt("InactiveBakeryBuildings", inactiveBakeryBuildings);
        nbt.putInt("DetectedButcherBuildings", detectedButcherBuildings);
        nbt.putInt("DetectedFishermansHutBuildings", detectedFishermansHutBuildings);
        nbt.putBoolean("TradingPostLinked", tradingPostLinked);
        nbt.putInt("DailyQuarryYield", dailyQuarryYield);
        nbt.putInt("DailyFoodPotential", dailyFoodPotential);
        nbt.putString("ActiveRandomEvent", activeRandomEvent);
        nbt.putLong("ActiveRandomEventUntilDay", activeRandomEventUntilDay);
        nbt.putLong("LastRandomEventDay", lastRandomEventDay);
        nbt.putLong("NextRandomEventDay", nextRandomEventDay);
        nbt.putInt("EventFarmOutputPercent", eventFarmOutputPercent);
        nbt.putInt("EventQuarryOutputPercent", eventQuarryOutputPercent);
        nbt.putInt("EventTaxPercent", eventTaxPercent);
        nbt.putInt("EventWorkforcePercent", eventWorkforcePercent);
        nbt.putInt("EventDefenseBonus", eventDefenseBonus);
        nbt.putInt("EventHappinessModifier", eventHappinessModifier);
        nbt.putInt("EventExtraFoodDemand", eventExtraFoodDemand);
        nbt.putInt("RefugeePopulationBonus", refugeePopulationBonus);
        nbt.putInt("WorkforceAvailable", workforceAvailable);
        nbt.putInt("WorkforceRequired", workforceRequired);
        nbt.putInt("WorkforceEfficiencyPercent", workforceEfficiencyPercent);
        nbt.putInt("BusinessActivityScore", businessActivityScore);
        nbt.putInt("BusinessTaxBonusPercent", businessTaxBonusPercent);
        nbt.putLong("LastCaravanDay", lastCaravanDay);
        nbt.putLong("NextCaravanDay", nextCaravanDay);
        nbt.putString("LastCaravanType", lastCaravanType);
        nbt.putInt("CaravanDefenseBonus", caravanDefenseBonus);
        nbt.putLong("CaravanDefenseUntilDay", caravanDefenseUntilDay);
        nbt.putInt("CaravanPopulationBonus", caravanPopulationBonus);
        nbt.putLong("CaravanPopulationUntilDay", caravanPopulationUntilDay);
        nbt.putBoolean("HasTreasuryBuilding", hasTreasuryBuilding);
        nbt.putInt("DetectedTreasuryBuildings", detectedTreasuryBuildings);
        nbt.putInt("DetectedBarracksBuildings", detectedBarracksBuildings);
        nbt.putInt("DetectedArmoryBuildings", detectedArmoryBuildings);
        nbt.putInt("DetectedTownHallBuildings", detectedTownHallBuildings);
        nbt.putString("TownName", townName);
        nbt.putLong("TownCenter", townCenter.asLong());
        nbt.putString("TownRank", townRank.name());
        nbt.putInt("Prosperity", prosperity);
        nbt.putInt("ProsperityBase", prosperityBase);
        nbt.putInt("PendingTownTokens", pendingTownTokens);
        nbt.putInt("PendingBevelRewards", pendingBevelRewards);
        nbt.putUuid("TokenIdentity", tokenIdentity);
        nbt.putInt("SpecialistCount", specialistCount);
        nbt.putLongArray("RegisteredBuildings", registeredBuildings.keySet().stream().mapToLong(Long::longValue).toArray());
        NbtList buildings = new NbtList();
        registeredBuildings.forEach((pos, registered) -> {
            NbtCompound building = new NbtCompound();
            building.putLong("Pos", pos);
            building.putUuid("Id", registered.id());
            building.putString("Type", registered.type());
            building.putInt("Tier", registered.tier());
            if(purchasedBuildingTiers.containsKey(registered.id())) building.putInt("PurchasedTier",purchasedTier(registered));
            if(getFurnitureScore(registered.id())>0) building.putInt("FurnitureScore",getFurnitureScore(registered.id()));
            building.putLong("MinPos", registered.minPos().asLong());
            building.putLong("MaxPos", registered.maxPos().asLong());
            building.putString("Status", registered.status().name());
            building.putInt("Output", registered.output());
            building.put("Workers", writeUuids(registered.workers()));
            building.putLong("LastInspectionDay", registered.lastInspectionDay());
            building.putInt("CropState", registered.cropState());
            List<BlockPos> footprint = getBuildingFootprint(registered.id());
            if (!footprint.isEmpty()) building.putLongArray("Footprint", footprint.stream().mapToLong(BlockPos::asLong).toArray());
            buildings.add(building);
        });
        nbt.put("TypedBuildings", buildings);
        NbtList unlocks = new NbtList();
        researchUnlocks.stream().sorted().forEach(unlock -> unlocks.add(net.minecraft.nbt.NbtString.of(unlock)));
        nbt.put("ResearchUnlocks", unlocks);
        NbtList decrees = new NbtList();
        claimedDecrees.stream().sorted().forEach(id -> decrees.add(net.minecraft.nbt.NbtString.of(id)));
        nbt.put("ClaimedDecrees", decrees);
        nbt.put("Residents", writeUuids(residents));
        NbtList specialistList = new NbtList();
        specialists.forEach((id, type) -> {
            NbtCompound specialist = new NbtCompound();
            specialist.putUuid("Id", id);
            specialist.putString("Type", type);
            specialist.putInt("Level", getSpecialistLevel(id));
            SpecialistHome home = specialistHomes.get(id);
            if (home != null) {
                specialist.putUuid("HomeBuilding", home.buildingId());
                specialist.putLong("HomeBed", home.bed().asLong());
            }
            specialistList.add(specialist);
        });
        nbt.put("TownSpecialists", specialistList);
        nbt.putInt("PopulationCapacity", populationCapacity);
        nbt.putInt("FoodCapacity", foodCapacity);
        nbt.putLong("LastProgressionDay", lastProgressionDay);
        nbt.putLong("NextRequestDay", nextRequestDay);
        nbt.putInt("BountyKills", bountyKills);
        if (activeRequest != null) {
            NbtCompound request = new NbtCompound();
            request.putString("Id", activeRequest.id());
            request.putString("Name", activeRequest.name());
            request.putString("Type", activeRequest.type().name());
            request.putLong("DueDay", activeRequest.dueDay());
            request.putInt("ProsperityReward", activeRequest.prosperityReward());
            request.putInt("TokenReward", activeRequest.tokenReward());
            request.putInt("BevelReward", activeRequest.bevelReward());
            NbtList items = new NbtList();
            activeRequest.requirements().forEach((id, count) -> {
                NbtCompound item = new NbtCompound();
                item.putString("Item", id);
                item.putInt("Count", count);
                items.add(item);
            });
            request.put("Requirements", items);
            nbt.put("ActiveRequest", request);
        }
        nbt.putInt("McaNormalTaxIncome", mcaNormalTaxIncome);
        nbt.putInt("WeightedMcaTaxIncome", weightedMcaTaxIncome);
        nbt.putInt("AddonTaxIncomeBase", addonTaxIncomeBase);
        nbt.putInt("WeeklyAddonTaxContribution", weeklyAddonTaxContribution);
        nbt.putInt("WeeklyMcaTaxContribution", weeklyMcaTaxContribution);
        nbt.putInt("PendingEmeraldPayout", pendingEmeraldPayout);
        nbt.putInt("BonusSourceFlags", bonusSourceFlags);
        nbt.putInt("LastRaidId", lastRaidId);
        nbt.putLong("LastRaidImpactTick", lastRaidImpactTick);
        nbt.putLong("LastTaxCollectionDay", lastTaxCollectionDay);
        nbt.putLong("LastStatsRefreshDay", lastStatsRefreshDay);
        nbt.putLong("LastFoodCycleDay", lastFoodCycleDay);
        nbt.putLong("LastFestivalDay", lastFestivalDay);
        return nbt;
    }

    private static NbtList writeUuids(Collection<UUID> ids) {
        NbtList list = new NbtList();
        for (UUID id : ids) {
            NbtCompound entry = new NbtCompound();
            entry.putUuid("Id", id);
            list.add(entry);
        }
        return list;
    }

    public static TownSavedData get(ServerWorld world, String townId) {
        TownSavedData data = world.getPersistentStateManager().getOrCreate(
                TownSavedData::fromNbt,
                TownSavedData::create,
                "mcatowns_data_" + sanitizeTownId(townId)
        );
        data.setTownId(townId);
        return data;
    }

    private static String sanitizeTownId(String townId) {
        return townId.replaceAll("[^a-zA-Z0-9_\\-\\.]", "_");
    }

    public String getTownId() { return townId; }
    public void setTownId(String townId) {
        if (!this.townId.equals(townId)) {
            this.townId = townId;
            markDirty();
        }
    }

    public int getTreasury() { return treasury; }
    public void setTreasury(int treasury) { if (this.treasury != treasury) { this.treasury = treasury; markDirty(); } }

    public int getHappiness() { return happiness; }
    public void setHappiness(int happiness) { if (this.happiness != happiness) { this.happiness = happiness; markDirty(); } }

    public int getFoodReserves() { return foodReserves; }
    public void setFoodReserves(int foodReserves) { if (this.foodReserves != foodReserves) { this.foodReserves = foodReserves; markDirty(); } }

    public int getWeeklyTaxIncome() { return weeklyTaxIncome; }
    public void setWeeklyTaxIncome(int weeklyTaxIncome) { if (this.weeklyTaxIncome != weeklyTaxIncome) { this.weeklyTaxIncome = weeklyTaxIncome; markDirty(); } }

    public int getPopulation() { return population; }
    public void setPopulation(int population) { if (this.population != population) { this.population = population; markDirty(); } }

    public int getJobless() { return jobless; }
    public void setJobless(int jobless) { if (this.jobless != jobless) { this.jobless = jobless; markDirty(); } }

    public int getDefenseRating() { return defenseRating; }
    public void setDefenseRating(int defenseRating) { if (this.defenseRating != defenseRating) { this.defenseRating = defenseRating; markDirty(); } }

    public int getUnrest() { return unrest; }
    public void setUnrest(int unrest) { if (this.unrest != unrest) { this.unrest = unrest; markDirty(); } }

    public int getBarracksLevel() { return barracksLevel; }
    public void setBarracksLevel(int barracksLevel) { if (this.barracksLevel != barracksLevel) { this.barracksLevel = barracksLevel; markDirty(); } }

    public int getTaxRate() { return taxRate; }
    public void setTaxRate(int taxRate) { if (this.taxRate != taxRate) { this.taxRate = taxRate; markDirty(); } }

    public int getImmigrationChance() { return immigrationChance; }
    public void setImmigrationChance(int immigrationChance) { if (this.immigrationChance != immigrationChance) { this.immigrationChance = immigrationChance; markDirty(); } }

    public int getBuildingBonusScore() { return buildingBonusScore; }
    public void setBuildingBonusScore(int buildingBonusScore) { if (this.buildingBonusScore != buildingBonusScore) { this.buildingBonusScore = buildingBonusScore; markDirty(); } }

    public int getDailyFoodConsumed() { return dailyFoodConsumed; }
    public void setDailyFoodConsumed(int dailyFoodConsumed) { if (this.dailyFoodConsumed != dailyFoodConsumed) { this.dailyFoodConsumed = dailyFoodConsumed; markDirty(); } }

    public int getDailyFoodProduced() { return dailyFoodProduced; }
    public void setDailyFoodProduced(int dailyFoodProduced) { if (this.dailyFoodProduced != dailyFoodProduced) { this.dailyFoodProduced = dailyFoodProduced; markDirty(); } }

    public int getDetectedQuarryBuildings() { return detectedQuarryBuildings; }
    public void setDetectedQuarryBuildings(int detectedQuarryBuildings) { if (this.detectedQuarryBuildings != detectedQuarryBuildings) { this.detectedQuarryBuildings = detectedQuarryBuildings; markDirty(); } }

    public int getDetectedWorkshopBuildings() { return detectedWorkshopBuildings; }
    public void setDetectedWorkshopBuildings(int detectedWorkshopBuildings) { if (this.detectedWorkshopBuildings != detectedWorkshopBuildings) { this.detectedWorkshopBuildings = detectedWorkshopBuildings; markDirty(); } }

    public int getDetectedMarketBuildings() { return detectedMarketBuildings; }
    public void setDetectedMarketBuildings(int detectedMarketBuildings) { if (this.detectedMarketBuildings != detectedMarketBuildings) { this.detectedMarketBuildings = detectedMarketBuildings; markDirty(); } }

    public int getDetectedTradingPostBuildings() { return detectedTradingPostBuildings; }
    public void setDetectedTradingPostBuildings(int detectedTradingPostBuildings) { if (this.detectedTradingPostBuildings != detectedTradingPostBuildings) { this.detectedTradingPostBuildings = detectedTradingPostBuildings; markDirty(); } }

    public int getDetectedCropFarmBuildings() { return detectedCropFarmBuildings; }
    public void setDetectedCropFarmBuildings(int detectedCropFarmBuildings) { if (this.detectedCropFarmBuildings != detectedCropFarmBuildings) { this.detectedCropFarmBuildings = detectedCropFarmBuildings; markDirty(); } }

    public int getInvalidCropFarmBuildings() { return invalidCropFarmBuildings; }
    public void setInvalidCropFarmBuildings(int invalidCropFarmBuildings) { if (this.invalidCropFarmBuildings != invalidCropFarmBuildings) { this.invalidCropFarmBuildings = invalidCropFarmBuildings; markDirty(); } }

    public int getActiveBakeryBuildings() { return activeBakeryBuildings; }
    public void setActiveBakeryBuildings(int activeBakeryBuildings) { if (this.activeBakeryBuildings != activeBakeryBuildings) { this.activeBakeryBuildings = activeBakeryBuildings; markDirty(); } }

    public int getInactiveBakeryBuildings() { return inactiveBakeryBuildings; }
    public void setInactiveBakeryBuildings(int inactiveBakeryBuildings) { if (this.inactiveBakeryBuildings != inactiveBakeryBuildings) { this.inactiveBakeryBuildings = inactiveBakeryBuildings; markDirty(); } }

    public int getDetectedButcherBuildings() { return detectedButcherBuildings; }
    public void setDetectedButcherBuildings(int detectedButcherBuildings) { if (this.detectedButcherBuildings != detectedButcherBuildings) { this.detectedButcherBuildings = detectedButcherBuildings; markDirty(); } }

    public int getDetectedFishermansHutBuildings() { return detectedFishermansHutBuildings; }
    public void setDetectedFishermansHutBuildings(int detectedFishermansHutBuildings) { if (this.detectedFishermansHutBuildings != detectedFishermansHutBuildings) { this.detectedFishermansHutBuildings = detectedFishermansHutBuildings; markDirty(); } }

    public boolean isTradingPostLinked() { return tradingPostLinked; }
    public void setTradingPostLinked(boolean tradingPostLinked) {
        if (this.tradingPostLinked != tradingPostLinked) {
            this.tradingPostLinked = tradingPostLinked;
            markDirty();
        }
    }

    public int getDailyQuarryYield() { return dailyQuarryYield; }
    public void setDailyQuarryYield(int dailyQuarryYield) { if (this.dailyQuarryYield != dailyQuarryYield) { this.dailyQuarryYield = dailyQuarryYield; markDirty(); } }

    public int getDailyFoodPotential() { return dailyFoodPotential; }
    public void setDailyFoodPotential(int dailyFoodPotential) { if (this.dailyFoodPotential != dailyFoodPotential) { this.dailyFoodPotential = dailyFoodPotential; markDirty(); } }

    public String getActiveRandomEvent() { return activeRandomEvent; }
    public void setActiveRandomEvent(String activeRandomEvent) { if (!Objects.equals(this.activeRandomEvent, activeRandomEvent)) { this.activeRandomEvent = activeRandomEvent; markDirty(); } }

    public long getActiveRandomEventUntilDay() { return activeRandomEventUntilDay; }
    public void setActiveRandomEventUntilDay(long activeRandomEventUntilDay) { if (this.activeRandomEventUntilDay != activeRandomEventUntilDay) { this.activeRandomEventUntilDay = activeRandomEventUntilDay; markDirty(); } }

    public long getLastRandomEventDay() { return lastRandomEventDay; }
    public void setLastRandomEventDay(long lastRandomEventDay) { if (this.lastRandomEventDay != lastRandomEventDay) { this.lastRandomEventDay = lastRandomEventDay; markDirty(); } }

    public long getNextRandomEventDay() { return nextRandomEventDay; }
    public void setNextRandomEventDay(long nextRandomEventDay) { if (this.nextRandomEventDay != nextRandomEventDay) { this.nextRandomEventDay = nextRandomEventDay; markDirty(); } }

    public int getEventFarmOutputPercent() { return eventFarmOutputPercent; }
    public void setEventFarmOutputPercent(int eventFarmOutputPercent) { if (this.eventFarmOutputPercent != eventFarmOutputPercent) { this.eventFarmOutputPercent = eventFarmOutputPercent; markDirty(); } }

    public int getEventQuarryOutputPercent() { return eventQuarryOutputPercent; }
    public void setEventQuarryOutputPercent(int eventQuarryOutputPercent) { if (this.eventQuarryOutputPercent != eventQuarryOutputPercent) { this.eventQuarryOutputPercent = eventQuarryOutputPercent; markDirty(); } }

    public int getEventTaxPercent() { return eventTaxPercent; }
    public void setEventTaxPercent(int eventTaxPercent) { if (this.eventTaxPercent != eventTaxPercent) { this.eventTaxPercent = eventTaxPercent; markDirty(); } }

    public int getEventWorkforcePercent() { return eventWorkforcePercent; }
    public void setEventWorkforcePercent(int eventWorkforcePercent) { if (this.eventWorkforcePercent != eventWorkforcePercent) { this.eventWorkforcePercent = eventWorkforcePercent; markDirty(); } }

    public int getEventDefenseBonus() { return eventDefenseBonus; }
    public void setEventDefenseBonus(int eventDefenseBonus) { if (this.eventDefenseBonus != eventDefenseBonus) { this.eventDefenseBonus = eventDefenseBonus; markDirty(); } }

    public int getEventHappinessModifier() { return eventHappinessModifier; }
    public void setEventHappinessModifier(int eventHappinessModifier) { if (this.eventHappinessModifier != eventHappinessModifier) { this.eventHappinessModifier = eventHappinessModifier; markDirty(); } }

    public int getEventExtraFoodDemand() { return eventExtraFoodDemand; }
    public void setEventExtraFoodDemand(int eventExtraFoodDemand) { if (this.eventExtraFoodDemand != eventExtraFoodDemand) { this.eventExtraFoodDemand = eventExtraFoodDemand; markDirty(); } }

    public int getRefugeePopulationBonus() { return refugeePopulationBonus; }
    public void setRefugeePopulationBonus(int refugeePopulationBonus) { if (this.refugeePopulationBonus != refugeePopulationBonus) { this.refugeePopulationBonus = refugeePopulationBonus; markDirty(); } }

    public int getWorkforceAvailable() { return workforceAvailable; }
    public void setWorkforceAvailable(int workforceAvailable) { if (this.workforceAvailable != workforceAvailable) { this.workforceAvailable = workforceAvailable; markDirty(); } }

    public int getWorkforceRequired() { return workforceRequired; }
    public void setWorkforceRequired(int workforceRequired) { if (this.workforceRequired != workforceRequired) { this.workforceRequired = workforceRequired; markDirty(); } }

    public int getWorkforceEfficiencyPercent() { return workforceEfficiencyPercent; }
    public void setWorkforceEfficiencyPercent(int workforceEfficiencyPercent) { if (this.workforceEfficiencyPercent != workforceEfficiencyPercent) { this.workforceEfficiencyPercent = workforceEfficiencyPercent; markDirty(); } }

    public int getBusinessActivityScore() { return businessActivityScore; }
    public void setBusinessActivityScore(int businessActivityScore) {
        if (this.businessActivityScore != businessActivityScore) {
            this.businessActivityScore = businessActivityScore;
            markDirty();
        }
    }

    public int getBusinessTaxBonusPercent() { return businessTaxBonusPercent; }
    public void setBusinessTaxBonusPercent(int businessTaxBonusPercent) { if (this.businessTaxBonusPercent != businessTaxBonusPercent) { this.businessTaxBonusPercent = businessTaxBonusPercent; markDirty(); } }

    public long getLastCaravanDay() { return lastCaravanDay; }
    public void setLastCaravanDay(long lastCaravanDay) { if (this.lastCaravanDay != lastCaravanDay) { this.lastCaravanDay = lastCaravanDay; markDirty(); } }

    public long getNextCaravanDay() { return nextCaravanDay; }
    public void setNextCaravanDay(long nextCaravanDay) { if (this.nextCaravanDay != nextCaravanDay) { this.nextCaravanDay = nextCaravanDay; markDirty(); } }

    public String getLastCaravanType() { return lastCaravanType; }
    public void setLastCaravanType(String lastCaravanType) { if (!Objects.equals(this.lastCaravanType, lastCaravanType)) { this.lastCaravanType = lastCaravanType; markDirty(); } }

    public int getCaravanDefenseBonus() { return caravanDefenseBonus; }
    public void setCaravanDefenseBonus(int caravanDefenseBonus) { if (this.caravanDefenseBonus != caravanDefenseBonus) { this.caravanDefenseBonus = caravanDefenseBonus; markDirty(); } }

    public long getCaravanDefenseUntilDay() { return caravanDefenseUntilDay; }
    public void setCaravanDefenseUntilDay(long caravanDefenseUntilDay) { if (this.caravanDefenseUntilDay != caravanDefenseUntilDay) { this.caravanDefenseUntilDay = caravanDefenseUntilDay; markDirty(); } }

    public int getCaravanPopulationBonus() { return caravanPopulationBonus; }
    public void setCaravanPopulationBonus(int caravanPopulationBonus) { if (this.caravanPopulationBonus != caravanPopulationBonus) { this.caravanPopulationBonus = caravanPopulationBonus; markDirty(); } }

    public long getCaravanPopulationUntilDay() { return caravanPopulationUntilDay; }
    public void setCaravanPopulationUntilDay(long caravanPopulationUntilDay) { if (this.caravanPopulationUntilDay != caravanPopulationUntilDay) { this.caravanPopulationUntilDay = caravanPopulationUntilDay; markDirty(); } }

    public boolean hasTreasuryBuilding() { return hasTreasuryBuilding; }
    public void setHasTreasuryBuilding(boolean hasTreasuryBuilding) { if (this.hasTreasuryBuilding != hasTreasuryBuilding) { this.hasTreasuryBuilding = hasTreasuryBuilding; markDirty(); } }

    public int getDetectedTreasuryBuildings() { return detectedTreasuryBuildings; }
    public void setDetectedTreasuryBuildings(int detectedTreasuryBuildings) { if (this.detectedTreasuryBuildings != detectedTreasuryBuildings) { this.detectedTreasuryBuildings = detectedTreasuryBuildings; markDirty(); } }

    public int getDetectedBarracksBuildings() { return detectedBarracksBuildings; }
    public void setDetectedBarracksBuildings(int detectedBarracksBuildings) { if (this.detectedBarracksBuildings != detectedBarracksBuildings) { this.detectedBarracksBuildings = detectedBarracksBuildings; markDirty(); } }

    public int getDetectedArmoryBuildings() { return detectedArmoryBuildings; }
    public void setDetectedArmoryBuildings(int detectedArmoryBuildings) { if (this.detectedArmoryBuildings != detectedArmoryBuildings) { this.detectedArmoryBuildings = detectedArmoryBuildings; markDirty(); } }

    public int getDetectedTownHallBuildings() { return detectedTownHallBuildings; }
    public void setDetectedTownHallBuildings(int detectedTownHallBuildings) { if (this.detectedTownHallBuildings != detectedTownHallBuildings) { this.detectedTownHallBuildings = detectedTownHallBuildings; markDirty(); } }

    public TownRank getTownRank() { return townRank; }
    public String getTownName() { return townName; }
    public BlockPos getTownCenter() { return townCenter; }
    public int getProsperity() { return prosperity; }
    public int getProsperityBase() { return prosperityBase; }
    public UUID getTokenIdentity() { return tokenIdentity; }
    public int getPendingTownTokens() { return pendingTownTokens; }
    public int getPendingBevelRewards() { return pendingBevelRewards; }

    void addBevelRewards(int amount) {
        int value = (int) Math.min(Integer.MAX_VALUE, (long) pendingBevelRewards + Math.max(0, amount));
        if (value != pendingBevelRewards) { pendingBevelRewards = value; markDirty(); }
    }

    void acknowledgeBevelDelivery(int amount) {
        if (amount < 0 || amount > pendingBevelRewards) throw new IllegalArgumentException("Invalid coin delivery");
        if (amount > 0) { pendingBevelRewards -= amount; markDirty(); }
    }
    public int getSpecialistCount() { return specialistCount; }
    public int getRegisteredBuildingCount() { return registeredBuildings.size(); }
    public int getPopulationCapacity() { return populationCapacity; }
    public int getFoodCapacity() { return foodCapacity; }
    public long getLastProgressionDay() { return lastProgressionDay; }
    public TownRequest getActiveRequest() { return activeRequest; }
    public long getNextRequestDay() { return nextRequestDay; }
    public int getBountyKills() { return bountyKills; }
    public Set<String> getResearchUnlocks() { return Collections.unmodifiableSet(researchUnlocks); }
    public Set<UUID> getResidents() { return Collections.unmodifiableSet(residents); }
    public Map<UUID, String> getSpecialists() { return Collections.unmodifiableMap(specialists); }

    public int getSpecialistLevel(UUID id) {
        return specialists.containsKey(id) && residents.contains(id) ? specialistLevels.getOrDefault(id, 1) : 0;
    }

    /** Internal progression primitive only. No packet or free advancement path.
     * Future paid/quest-gated services must validate eligibility before calling. */
    boolean advanceSpecialistLevel(UUID id, int expectedLevel) {
        if (expectedLevel < 1 || expectedLevel == Integer.MAX_VALUE
                || getSpecialistLevel(id) != expectedLevel) return false;
        specialistLevels.put(id, expectedLevel + 1);
        markDirty();
        return true;
    }

    public SpecialistHome getSpecialistHome(UUID id) {
        return getSpecialistLevel(id) == 0 ? null : specialistHomes.get(id);
    }

    boolean setSpecialistHome(UUID id, UUID buildingId, BlockPos bed) {
        if (getSpecialistLevel(id) == 0 || buildingId == null || bed == null) return false;
        var building = registeredBuildings.values().stream().filter(b -> buildingId.equals(b.id())).findFirst().orElse(null);
        if (building == null || !"residence".equals(building.type())
                || building.status() == BuildingStatus.NEEDS_INSPECTION
                || building.status() == BuildingStatus.INFRASTRUCTURE_BLOCKED
                || !getBuildingFootprint(buildingId).contains(bed)
                || specialistHomes.entrySet().stream().anyMatch(entry -> !entry.getKey().equals(id)
                        && entry.getValue().bed().equals(bed))) return false;
        var home = new SpecialistHome(buildingId, bed);
        if (!home.equals(specialistHomes.put(id, home))) markDirty();
        return true;
    }
    public List<RegisteredTownBuilding> getRegisteredBuildings() {
        return List.copyOf(registeredBuildings.values());
    }

    public RegisteredTownBuilding getBuildingAt(BlockPos pos) {
        return registeredBuildings.get(pos.asLong());
    }

    public int countBuildings(String type) {
        return (int) registeredBuildings.values().stream().filter(building -> type.equals(building.type())).count();
    }

    public boolean hasBuilding(String type) { return countBuildings(type) > 0; }

    public boolean hasClaimedDecree(String id) { return claimedDecrees.contains(id); }
    public boolean recordDecreeClaim(String id) {
        if (!com.example.mcatowns.integration.TownDecreeService.isTownDecree(id) || !claimedDecrees.add(id)) return false;
        markDirty();
        return true;
    }

    public boolean isBuildingUnlocked(String type) {
        TownBuildingDefinition definition = TownBuildingDefinition.get(type);
        return definition != null && (definition.foundingKnowledge() || researchUnlocks.contains(type));
    }

    public boolean unlockBuilding(String type) {
        if (TownBuildingDefinition.get(type) == null || isBuildingUnlocked(type)) return false;
        boolean added = researchUnlocks.add(type);
        if (added) markDirty();
        return added;
    }

    public void setProgressionCapacities(int populationCapacity, int foodCapacity) {
        int populationValue = Math.max(0, populationCapacity);
        int foodValue = Math.max(0, foodCapacity);
        if (this.populationCapacity != populationValue || this.foodCapacity != foodValue) {
            this.populationCapacity = populationValue;
            this.foodCapacity = foodValue;
            if (foodReserves > foodValue) foodReserves = foodValue;
            markDirty();
        }
    }

    public void setLastProgressionDay(long day) {
        if (lastProgressionDay != day) {
            lastProgressionDay = day;
            markDirty();
        }
    }

    public void setActiveRequest(TownRequest request) {
        activeRequest = request;
        markDirty();
    }

    public void clearRequest(long nextDay) {
        activeRequest = null;
        nextRequestDay = Math.max(0, nextDay);
        markDirty();
    }

    public boolean recordBountyKill() {
        bountyKills++;
        if (bountyKills >= 30) {
            bountyKills = 0;
            addProsperity(3);
            addTownTokens(3);
            markDirty();
            return true;
        }
        markDirty();
        return false;
    }

    public boolean addResident(UUID id) {
        if (id == null || residents.size() >= populationCapacity) return false;
        boolean added = residents.add(id);
        if (added) {
            invalidateFarmCache();
            markDirty();
        }
        return added;
    }

    /** Capacity and identity checks shared by the recruitment UI and saved state mutation. */
    public boolean canAddSpecialist(UUID id, SpecialistType type) {
        return id != null && type != null && !specialists.containsKey(id)
                && !residents.contains(id) && residents.size() < populationCapacity
                && specialists.values().stream().noneMatch(value -> type == SpecialistType.fromId(value))
                && (townRank != TownRank.UNRANKED || type == SpecialistType.ARCHITECT)
                && specialists.size() < townRank.maxSpecialists();
    }

    /** Validate the entire registration before invoking the native home reservation.
     * The callback runs synchronously on the owning server thread, with no Towns
     * mutation on failure. Existing direct/legacy service callers are unchanged.
     */
    boolean registerArrivedSpecialist(UUID id, SpecialistType role, UUID homeId, BlockPos bed,
                                      List<BlockPos> footprint, UUID workplaceId,
                                      java.util.function.BooleanSupplier reserveNativeHome) {
        if(!canAddSpecialist(id,role)||homeId==null||bed==null||footprint==null
                ||workplaceId==null||reserveNativeHome==null)return false;
        var home=registeredBuildings.values().stream().filter(b->homeId.equals(b.id())).findFirst().orElse(null);
        var workplace=registeredBuildings.values().stream().filter(b->workplaceId.equals(b.id())).findFirst().orElse(null);
        if(home==null||!"residence".equals(home.type())||!registrationUsable(home)
                ||workplace==null||!role.workplace().equals(workplace.type())||!registrationUsable(workplace))return false;
        var definition=TownBuildingDefinition.get(workplace.type());
        if(definition==null||definition.workersRequired()<=workplace.workers().size())return false;
        if(specialistBedReserved(bed))return false;
        var cells=footprint.stream().filter(Objects::nonNull).map(BlockPos::toImmutable).distinct()
                .limit(MAX_BUILDING_FOOTPRINT).sorted(Comparator.comparingLong(BlockPos::asLong)).toList();
        if(!cells.contains(bed))return false;
        // A native failure must not grant a resident, workplace, service or charge.
        if(!reserveNativeHome.getAsBoolean())return false;
        // All checks above and writes below execute in one server-thread call.
        specialists.put(id,role.id());
        specialistCount=specialists.size();
        residents.add(id);
        buildingFootprints.put(homeId,cells);
        specialistHomes.put(id,new SpecialistHome(homeId,bed));
        var workers=new ArrayList<>(workplace.workers());
        workers.add(id);
        registeredBuildings.put(workplace.anchor().asLong(),TownWorkforceSystem.withStaffing(workplace,workers));
        invalidateFarmCache();
        population=residents.size();
        markDirty();
        TownWorkforceSystem.refresh(this);
        return true;
    }

    boolean specialistBedReserved(BlockPos bed){
        return specialistHomes.values().stream().anyMatch(home->home.bed().equals(bed));
    }

    private static boolean registrationUsable(RegisteredTownBuilding building){
        return building.status()!=BuildingStatus.NEEDS_INSPECTION
                &&building.status()!=BuildingStatus.INFRASTRUCTURE_BLOCKED;
    }

    public boolean addSpecialist(UUID id, String type) {
        SpecialistType specialist = SpecialistType.fromId(type);
        if (!canAddSpecialist(id, specialist)) return false;
        specialists.put(id, specialist.id());
        specialistCount = specialists.size();
        residents.add(id);
        invalidateFarmCache();
        markDirty();
        return true;
    }

    public void removeResident(UUID id) {
        boolean changed = residents.remove(id);
        changed |= specialists.remove(id) != null;
        changed |= specialistLevels.remove(id) != null;
        changed |= specialistHomes.remove(id) != null;
        for (Map.Entry<Long, RegisteredTownBuilding> entry : registeredBuildings.entrySet()) {
            RegisteredTownBuilding building = entry.getValue();
            if (building.workers().contains(id)) {
                List<UUID> workers = new ArrayList<>(building.workers());
                workers.removeIf(id::equals);
                entry.setValue(TownWorkforceSystem.withStaffing(building, workers));
                changed = true;
            }
        }
        if (changed) {
            invalidateFarmCache();
            specialistCount = specialists.size();
            population = residents.size();
            markDirty();
        }
    }

    public void addProsperity(int amount) {
        int value = Math.max(0, Math.min(townRank.maxProsperity(), prosperity + amount));
        if (value != prosperity) {
            prosperity = value;
            markDirty();
        }
    }

    public void setProsperityBase(int prosperityBase) {
        int value = Math.max(0, Math.min(townRank.maxProsperity(), prosperityBase));
        if (value != this.prosperityBase) {
            this.prosperityBase = value;
            markDirty();
        }
    }

    /** Undelivered earned rewards, never a spendable balance. */
    public void addTownTokens(int amount) {
        int value = (int) Math.min(Integer.MAX_VALUE, (long) pendingTownTokens + Math.max(0, amount));
        if (value != pendingTownTokens) { pendingTownTokens = value; markDirty(); }
    }

    void acknowledgeTokenDelivery(int amount) {
        if (amount < 0 || amount > pendingTownTokens) throw new IllegalArgumentException("Invalid delivery");
        if (amount > 0) { pendingTownTokens -= amount; markDirty(); }
    }

    public boolean advanceTo(TownRank rank) {
        if (rank == null || rank.ordinal() <= townRank.ordinal()) return false;
        townRank = rank;
        markDirty();
        return true;
    }

    public void setTownName(String townName) {
        String value = townName == null ? "" : townName.trim();
        if (value.isBlank()) value = "New Settlement";
        if (value.length() > 32) value = value.substring(0, 32);
        if (!value.equals(this.townName)) {
            this.townName = value;
            markDirty();
        }
    }

    public void setTownCenter(BlockPos townCenter) {
        if (townCenter != null && !townCenter.equals(this.townCenter)) {
            this.townCenter = townCenter.toImmutable();
            markDirty();
        }
    }

    public void initializeFoundedTown(int startingProsperity) {
        townRank = TownRank.UNRANKED;
        prosperity = Math.max(0, Math.min(townRank.maxProsperity(), startingProsperity));
        prosperityBase = 0;
        pendingTownTokens = 0;
        pendingBevelRewards = 0;
        tokenIdentity = UUID.randomUUID();
        specialistCount = 0;
        registeredBuildings.clear();
        buildingFootprints.clear();
        invalidateFarmCache();
        furnitureScores.clear();
        purchasedBuildingTiers.clear();
        researchUnlocks.clear();
        claimedDecrees.clear();
        residents.clear();
        specialists.clear();
        specialistLevels.clear();
        specialistHomes.clear();
        populationCapacity = 0;
        foodCapacity = 0;
        lastProgressionDay = -1L;
        activeRequest = null;
        nextRequestDay = 0L;
        bountyKills = 0;
        markDirty();
    }

    public void prepareForDeletion() {
        townName = "New Settlement";
        townCenter = BlockPos.ORIGIN;
        initializeFoundedTown(0);
        population = 0;
        foodReserves = 0;
        treasury = 0;
        markDirty();
    }

    public void setSpecialistCount(int specialistCount) {
        int value = Math.max(0, specialistCount);
        if (value != this.specialistCount) {
            this.specialistCount = value;
            markDirty();
        }
    }

    public boolean registerBuilding(String type, BlockPos pos) {
        return registerBuilding(RegisteredTownBuilding.legacy(type, pos));
    }

    public boolean registerBuilding(RegisteredTownBuilding building) {
        String type = building == null ? "" : building.type();
        BlockPos pos = building == null ? null : building.anchor();
        if (TownBuildingDefinition.get(type) == null || pos == null || registeredBuildings.containsKey(pos.asLong())) {
            return false;
        }
        if (registeredBuildings.size() >= townRank.maxBuildings()
                || ("bounty_board".equals(type) && countBuildings(type) >= townRank.maxBountyBoards())) {
            return false;
        }
        registeredBuildings.put(pos.asLong(), building);
        if ("farm".equals(building.type())) invalidateFarmCache();
        markDirty();
        return true;
    }

    public boolean replaceBuilding(RegisteredTownBuilding building) {
        if (building == null) return false;
        long targetKey = building.anchor().asLong();
        RegisteredTownBuilding atAnchor = registeredBuildings.get(targetKey);
        Long currentKey = atAnchor != null && atAnchor.id().equals(building.id()) ? Long.valueOf(targetKey)
                : registeredBuildings.entrySet().stream()
                .filter(entry -> entry.getValue().id().equals(building.id()))
                .map(Map.Entry::getKey).findFirst().orElse(null);
        if (currentKey == null) return false;
        RegisteredTownBuilding current = registeredBuildings.get(currentKey);
        if (building.equals(current)) return true;
        if (currentKey != targetKey && registeredBuildings.containsKey(targetKey)) return false;
        // Same-anchor updates must not reorder the LinkedHashMap: registration
        // order determines deterministic auto-assignment and duplicate repair.
        if (currentKey != targetKey) registeredBuildings.remove(currentKey);
        registeredBuildings.put(targetKey, building);
        if (farmCacheChanged(current, building)) invalidateFarmCache();
        markDirty();
        return true;
    }

    public List<BlockPos> getBuildingFootprint(UUID id) {
        return buildingFootprints.getOrDefault(id, List.of());
    }

    public void setBuildingFootprint(UUID id, List<BlockPos> cells) {
        if (id == null || registeredBuildings.values().stream().noneMatch(b -> b.id().equals(id))) return;
        if (putBuildingFootprint(id, cells)) markDirty();
    }

    private boolean putBuildingFootprint(UUID id, List<BlockPos> cells) {
        List<BlockPos> normalized = cells == null ? List.of() : cells.stream()
                .filter(Objects::nonNull).map(BlockPos::toImmutable).distinct().limit(MAX_BUILDING_FOOTPRINT)
                .sorted(Comparator.comparingLong(BlockPos::asLong)).toList();
        if (getBuildingFootprint(id).equals(normalized)) return false;
        if (normalized.isEmpty()) buildingFootprints.remove(id);
        else buildingFootprints.put(id, normalized);
        invalidateFarmCache();
        return true;
    }

    public boolean unregisterBuilding(BlockPos pos) {
        RegisteredTownBuilding removed = registeredBuildings.remove(pos.asLong());
        if (removed == null) return false;
        buildingFootprints.remove(removed.id());
        if ("farm".equals(removed.type())) invalidateFarmCache();
        furnitureScores.remove(removed.id());
        furnitureRevisions.remove(removed.id());
        purchasedBuildingTiers.remove(removed.id());
        specialistHomes.values().removeIf(home -> removed.id().equals(home.buildingId()));
        markDirty();
        return true;
    }

    public int getInfrastructureProvided(InfrastructureType type) {
        return registeredBuildings.values().stream()
                .map(TownSavedData::definition)
                .filter(Objects::nonNull)
                .mapToInt(definition -> definition.providedInfrastructure().getOrDefault(type, 0))
                .sum();
    }

    public int getInfrastructureReserved(InfrastructureType type) {
        return registeredBuildings.values().stream()
                .map(TownSavedData::definition)
                .filter(Objects::nonNull)
                .mapToInt(definition -> definition.reservedInfrastructure().getOrDefault(type, 0))
                .sum();
    }

    public int getInfrastructureAvailable(InfrastructureType type) {
        return Math.max(0, getInfrastructureProvided(type) - getInfrastructureReserved(type));
    }

    private static TownBuildingDefinition definition(RegisteredTownBuilding building) {
        return TownBuildingDefinition.get(building.type());
    }

    public int getMcaNormalTaxIncome() { return mcaNormalTaxIncome; }
    public void setMcaNormalTaxIncome(int mcaNormalTaxIncome) { if (this.mcaNormalTaxIncome != mcaNormalTaxIncome) { this.mcaNormalTaxIncome = mcaNormalTaxIncome; markDirty(); } }

    public int getWeightedMcaTaxIncome() { return weightedMcaTaxIncome; }
    public void setWeightedMcaTaxIncome(int weightedMcaTaxIncome) { if (this.weightedMcaTaxIncome != weightedMcaTaxIncome) { this.weightedMcaTaxIncome = weightedMcaTaxIncome; markDirty(); } }

    public int getAddonTaxIncomeBase() { return addonTaxIncomeBase; }
    public void setAddonTaxIncomeBase(int addonTaxIncomeBase) { if (this.addonTaxIncomeBase != addonTaxIncomeBase) { this.addonTaxIncomeBase = addonTaxIncomeBase; markDirty(); } }

    public int getWeeklyAddonTaxContribution() { return weeklyAddonTaxContribution; }
    public void setWeeklyAddonTaxContribution(int weeklyAddonTaxContribution) { if (this.weeklyAddonTaxContribution != weeklyAddonTaxContribution) { this.weeklyAddonTaxContribution = weeklyAddonTaxContribution; markDirty(); } }

    public int getWeeklyMcaTaxContribution() { return weeklyMcaTaxContribution; }
    public void setWeeklyMcaTaxContribution(int weeklyMcaTaxContribution) { if (this.weeklyMcaTaxContribution != weeklyMcaTaxContribution) { this.weeklyMcaTaxContribution = weeklyMcaTaxContribution; markDirty(); } }

    public int getPendingEmeraldPayout() { return pendingEmeraldPayout; }
    public void setPendingEmeraldPayout(int pendingEmeraldPayout) { if (this.pendingEmeraldPayout != pendingEmeraldPayout) { this.pendingEmeraldPayout = pendingEmeraldPayout; markDirty(); } }

    public int getBonusSourceFlags() { return bonusSourceFlags; }
    public void setBonusSourceFlags(int bonusSourceFlags) { if (this.bonusSourceFlags != bonusSourceFlags) { this.bonusSourceFlags = bonusSourceFlags; markDirty(); } }

    public int getLastRaidId() { return lastRaidId; }
    public void setLastRaidId(int lastRaidId) { if (this.lastRaidId != lastRaidId) { this.lastRaidId = lastRaidId; markDirty(); } }

    public long getLastRaidImpactTick() { return lastRaidImpactTick; }
    public void setLastRaidImpactTick(long lastRaidImpactTick) { if (this.lastRaidImpactTick != lastRaidImpactTick) { this.lastRaidImpactTick = lastRaidImpactTick; markDirty(); } }

    public long getLastTaxCollectionDay() { return lastTaxCollectionDay; }
    public void setLastTaxCollectionDay(long day) { if (this.lastTaxCollectionDay != day) { this.lastTaxCollectionDay = day; markDirty(); } }

    public long getLastStatsRefreshDay() { return lastStatsRefreshDay; }
    public void setLastStatsRefreshDay(long day) { if (this.lastStatsRefreshDay != day) { this.lastStatsRefreshDay = day; markDirty(); } }

    public long getLastFoodCycleDay() { return lastFoodCycleDay; }
    public void setLastFoodCycleDay(long day) { if (this.lastFoodCycleDay != day) { this.lastFoodCycleDay = day; markDirty(); } }

    public long getLastFestivalDay() { return lastFestivalDay; }
    public void setLastFestivalDay(long day) { if (this.lastFestivalDay != day) { this.lastFestivalDay = day; markDirty(); } }

    public int getMaxTreasury() {
        return hasTreasuryBuilding ? 2500 : 1000;
    }
}
