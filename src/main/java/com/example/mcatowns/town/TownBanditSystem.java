package com.example.mcatowns.town;

import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.List;
import java.util.UUID;

/**
 * First-release Bandit Activity backend. It owns pressure, saved encounter reservations and tagging; physical mob
 * materialisation and custom raid integration stay separate so they can be tested safely in-game later.
 */
public final class TownBanditSystem {
    public static final int MAX_ACTIVITY = 120;
    public static final int OFFLINE_ACTIVITY_CAP = 99;
    public static final int ACTIVITY_INCREASE = 5;
    public static final int BANDIT_KILL_REDUCTION = 4;
    public static final int CAMP_CLEAR_REDUCTION = 20;

    public static final long ACTIVITY_INTERVAL_TICKS = 20L * 60L * 20L; // 20 minutes
    public static final long BAND_ATTEMPT_INTERVAL_TICKS = 5L * 60L * 20L; // 5 minutes
    public static final long CAMP_ATTEMPT_INTERVAL_TICKS = 40L * 60L * 20L; // 40 minutes
    public static final long CAMP_REPLACEMENT_COOLDOWN_TICKS = 80L * 60L * 20L; // 80 minutes
    public static final long UNSPAWNED_WILD_BAND_EXPIRY_TICKS = 15L * 60L * 20L;
    public static final long SPAWNED_WILD_SLOT_RELEASE_TICKS = 10L * 60L * 20L;

    public static final double BAND_ATTEMPT_CHANCE = 0.60D;
    public static final double DEFENCE_CHANCE_REDUCTION_PER_POINT = 0.025D;
    public static final double MIN_ACTIVITY_INCREASE_CHANCE = 0.40D;

    public static final int WILD_BAND_MIN_RADIUS = 260;
    public static final int WILD_BAND_MAX_RADIUS = 340;
    public static final int TOWN_BAND_MIN_RADIUS = 55;
    public static final int TOWN_BAND_MAX_RADIUS = 85;
    public static final int CAMP_MIN_RADIUS = 1800;
    public static final int CAMP_MAX_RADIUS = 2200;
    public static final int CAMP_MIN_DISTANCE_FROM_ANY_TOWN = 1500;
    private static final int CAMP_POSITION_ATTEMPTS = 12;

    public static final String BANDIT_TAG = "mcatowns_bandit";
    private static final String TOWN_TAG_PREFIX = "mcatowns_bandit_town_";
    private static final String SCORE_TAG_PREFIX = "mcatowns_bandit_score_";
    private static final String ENCOUNTER_TAG_PREFIX = "mcatowns_bandit_encounter_";

    private TownBanditSystem() { }

    /** Called from the lightweight town tick; no chunk or entity scans are performed. */
    public static void tickActivity(ServerWorld world, TownContext context, TownSavedData townData) {
        if (!"player_created".equals(context.source())) return;

        long now = world.getTime();
        TownBanditSavedData saved = TownBanditSavedData.get(world);
        TownBanditSavedData.State state = saved.getOrCreate(context.townId());
        if (state.lastGrowthTick() < 0L) {
            saved.put(context.townId(), state.withLastGrowthTick(now));
            return;
        }
        if (now - state.lastGrowthTick() < ACTIVITY_INTERVAL_TICKS) return;

        boolean ownerOnline = isTownOwnerOnline(world, context.townId());
        int defence = TownDefenceInfrastructure.defence(townData);
        int activity = applyGrowthRoll(state.activity(), defence, ownerOnline, world.getRandom().nextDouble());
        saved.put(context.townId(), state.withActivity(activity).withLastGrowthTick(now));
    }

    /**
     * Maintains only lightweight encounter reservations. Positions are chosen mathematically and never load chunks.
     * A later materialiser can spawn Pillagers when a player gets close to one of these reservations.
     */
    public static void tickEncounterReservations(ServerWorld world, TownContext context) {
        if (!"player_created".equals(context.source())) return;
        TownBanditSavedData saved = TownBanditSavedData.get(world);
        long now = world.getTime();
        saved.pruneExpired(context.townId(), now);
        tryReserveBand(world, context, saved, now);
        tryReserveCamp(world, context, saved, now);
    }

    private static void tryReserveBand(ServerWorld world, TownContext context, TownBanditSavedData saved, long now) {
        int activity = saved.getOrCreate(context.townId()).activity();
        int wildCapacity = wildBandCapacity(activity);
        int townCapacity = townBandCapacity(activity);
        int wildCount = saved.countEncounters(context.townId(), BanditEncounterType.WILD, now);
        int townCount = saved.countEncounters(context.townId(), BanditEncounterType.TOWN, now);
        int wildMissing = Math.max(0, wildCapacity - wildCount);
        int townMissing = Math.max(0, townCapacity - townCount);
        if (wildMissing <= 0 && townMissing <= 0) return;
        if (!consumeBandSpawnAttempt(world, context.townId())) return;

        BanditEncounterType type;
        if (wildMissing > townMissing) {
            type = BanditEncounterType.WILD;
        } else if (townMissing > wildMissing) {
            type = BanditEncounterType.TOWN;
        } else {
            type = world.getRandom().nextBoolean() ? BanditEncounterType.WILD : BanditEncounterType.TOWN;
        }
        if (type == BanditEncounterType.TOWN && townMissing <= 0) type = BanditEncounterType.WILD;
        if (type == BanditEncounterType.WILD && wildMissing <= 0) type = BanditEncounterType.TOWN;

        int minRadius = type == BanditEncounterType.WILD ? WILD_BAND_MIN_RADIUS : TOWN_BAND_MIN_RADIUS;
        int maxRadius = type == BanditEncounterType.WILD ? WILD_BAND_MAX_RADIUS : TOWN_BAND_MAX_RADIUS;
        BlockPos pos = chooseRingPosition(world, context.center(), minRadius, maxRadius);
        int capacity = type == BanditEncounterType.WILD ? wildCapacity : townCapacity;
        saved.reserveEncounter(context.townId(), type, pos, now, capacity);
    }

    private static void tryReserveCamp(ServerWorld world, TownContext context, TownBanditSavedData saved, long now) {
        int activity = saved.getOrCreate(context.townId()).activity();
        int capacity = campCapacity(activity);
        if (capacity <= 0 || saved.countEncounters(context.townId(), BanditEncounterType.CAMP, now) >= capacity) return;
        if (!consumeCampAttempt(world, context.townId())) return;

        BlockPos candidate = null;
        for (int i = 0; i < CAMP_POSITION_ATTEMPTS; i++) {
            BlockPos test = chooseRingPosition(world, context.center(), CAMP_MIN_RADIUS, CAMP_MAX_RADIUS);
            if (isCampCandidateFarFromTowns(world, test)) {
                candidate = test;
                break;
            }
        }
        if (candidate != null) {
            saved.reserveEncounter(context.townId(), BanditEncounterType.CAMP, candidate, now, capacity);
        }
    }

    static BlockPos chooseRingPosition(ServerWorld world, BlockPos center, int minRadius, int maxRadius) {
        int min = Math.max(0, Math.min(minRadius, maxRadius));
        int max = Math.max(min, Math.max(minRadius, maxRadius));
        double angle = world.getRandom().nextDouble() * Math.PI * 2.0D;
        double radius = min + world.getRandom().nextDouble() * (max - min);
        int x = center.getX() + (int) Math.round(Math.cos(angle) * radius);
        int z = center.getZ() + (int) Math.round(Math.sin(angle) * radius);
        return new BlockPos(x, center.getY(), z);
    }

    private static boolean isCampCandidateFarFromTowns(ServerWorld world, BlockPos candidate) {
        long minimumSq = (long) CAMP_MIN_DISTANCE_FROM_ANY_TOWN * CAMP_MIN_DISTANCE_FROM_ANY_TOWN;
        for (TownContext town : PlayerTownRegistry.get(world).getAllContexts()) {
            long dx = (long) candidate.getX() - town.center().getX();
            long dz = (long) candidate.getZ() - town.center().getZ();
            if (dx * dx + dz * dz < minimumSq) return false;
        }
        return true;
    }

    public static int applyGrowthRoll(int currentActivity, int defence, boolean playerOnline, double roll) {
        int current = clampActivity(currentActivity);
        int cap = playerOnline ? MAX_ACTIVITY : OFFLINE_ACTIVITY_CAP;
        if (current >= cap) return Math.min(current, cap);
        if (roll >= activityIncreaseChance(defence)) return current;
        return Math.min(cap, current + ACTIVITY_INCREASE);
    }

    public static double activityIncreaseChance(int defence) {
        return Math.max(MIN_ACTIVITY_INCREASE_CHANCE,
                1.0D - Math.max(0, defence) * DEFENCE_CHANCE_REDUCTION_PER_POINT);
    }

    public static BanditActivityTier tier(int activity) {
        return BanditActivityTier.fromActivity(activity);
    }

    public static int clampActivity(int activity) {
        return Math.max(0, Math.min(MAX_ACTIVITY, activity));
    }

    public static int getActivity(ServerWorld world, String townId) {
        return TownBanditSavedData.get(world).getOrCreate(townId).activity();
    }

    public static void setActivity(ServerWorld world, String townId, int activity) {
        TownBanditSavedData saved = TownBanditSavedData.get(world);
        TownBanditSavedData.State state = saved.getOrCreate(townId);
        saved.put(townId, state.withActivity(activity));
    }

    public static void reduceActivity(ServerWorld world, String townId, int amount) {
        if (amount <= 0) return;
        TownBanditSavedData saved = TownBanditSavedData.get(world);
        TownBanditSavedData.State state = saved.getOrCreate(townId);
        saved.put(townId, state.withActivity(state.activity() - amount));
    }

    public static void onBanditBountyCompleted(ServerWorld world, String townId, int extraReduction) {
        reduceActivity(world, townId, Math.max(0, extraReduction));
    }

    public static void onRaidVictory(ServerWorld world, String townId, int reduction) {
        reduceActivity(world, townId, Math.max(0, reduction));
    }

    public static void onCampCleared(ServerWorld world, String townId) {
        TownBanditSavedData saved = TownBanditSavedData.get(world);
        TownBanditSavedData.State state = saved.getOrCreate(townId);
        saved.put(townId, state.withActivity(state.activity() - CAMP_CLEAR_REDUCTION)
                .withCampCooldownUntilTick(world.getTime() + CAMP_REPLACEMENT_COOLDOWN_TICKS));
    }

    public static void onCampCleared(ServerWorld world, String townId, UUID encounterId) {
        var saved = TownBanditSavedData.get(world);
        var encounter = saved.getEncounter(townId, encounterId).orElse(null);
        if (encounter != null && encounter.type() == BanditEncounterType.CAMP && encounter.spawned()
                && saved.clearEncounter(townId, encounterId)) onCampCleared(world, townId);
    }

    /**
     * Reserves the global 5-minute band attempt cadence. A successful result creates at most one missing Wild/Town
     * reservation; it never fills every empty slot in one roll.
     */
    public static boolean consumeBandSpawnAttempt(ServerWorld world, String townId) {
        TownBanditSavedData saved = TownBanditSavedData.get(world);
        TownBanditSavedData.State state = saved.getOrCreate(townId);
        long now = world.getTime();
        if (state.lastBandAttemptTick() >= 0L && now - state.lastBandAttemptTick() < BAND_ATTEMPT_INTERVAL_TICKS) {
            return false;
        }
        saved.put(townId, state.withLastBandAttemptTick(now));
        return world.getRandom().nextDouble() < BAND_ATTEMPT_CHANCE;
    }

    /** Camp placement policy only. No terrain/structure lookup occurs here, so no distant chunks are loaded. */
    public static boolean consumeCampAttempt(ServerWorld world, String townId) {
        TownBanditSavedData saved = TownBanditSavedData.get(world);
        TownBanditSavedData.State state = saved.getOrCreate(townId);
        long now = world.getTime();
        if (state.campCooldownUntilTick() > now) return false;
        if (state.lastCampAttemptTick() >= 0L && now - state.lastCampAttemptTick() < CAMP_ATTEMPT_INTERVAL_TICKS) {
            return false;
        }
        BanditActivityTier tier = tier(state.activity());
        saved.put(townId, state.withLastCampAttemptTick(now));
        int chance = tier.campAttemptChancePercent();
        return chance > 0 && world.getRandom().nextInt(100) < chance;
    }

    public static List<BanditEncounter> getEncounterReservations(ServerWorld world, String townId) {
        TownBanditSavedData saved = TownBanditSavedData.get(world);
        saved.pruneExpired(townId, world.getTime());
        return saved.getEncounters(townId);
    }

    public static boolean markEncounterSpawned(ServerWorld world, String townId, UUID encounterId, int memberCount) {
        return TownBanditSavedData.get(world).markEncounterSpawned(townId, encounterId, world.getTime(), memberCount);
    }

    public static boolean clearEncounter(ServerWorld world, String townId, UUID encounterId) {
        return TownBanditSavedData.get(world).clearEncounter(townId, encounterId);
    }

    /** Tags a spawned Pillager/custom bandit so only MCA Towns bandits alter the owning town's Activity. */
    public static void tagBandit(LivingEntity entity, String townId, int activityReductionOnKill) {
        tagBandit(entity, townId, activityReductionOnKill, null);
    }

    public static void tagBandit(LivingEntity entity, String townId, int activityReductionOnKill, UUID encounterId) {
        if (entity == null || townId == null || townId.isBlank()) return;
        entity.addCommandTag(BANDIT_TAG);
        entity.addCommandTag(TOWN_TAG_PREFIX + townId);
        entity.addCommandTag(SCORE_TAG_PREFIX + Math.max(1, activityReductionOnKill));
        if (encounterId != null) entity.addCommandTag(ENCOUNTER_TAG_PREFIX + encounterId);
    }

    /** Returns true when the death belonged to a tagged MCA Towns bandit and Activity was reduced. */
    public static boolean handleBanditDeath(ServerWorld world, LivingEntity entity) {
        if (entity == null || !entity.getCommandTags().contains(BANDIT_TAG)) return false;
        String townId = null;
        int reduction = BANDIT_KILL_REDUCTION;
        UUID encounterId = null;
        for (String tag : entity.getCommandTags()) {
            if (tag.startsWith(TOWN_TAG_PREFIX)) townId = tag.substring(TOWN_TAG_PREFIX.length());
            if (tag.startsWith(SCORE_TAG_PREFIX)) {
                try {
                    reduction = Math.max(1, Integer.parseInt(tag.substring(SCORE_TAG_PREFIX.length())));
                } catch (NumberFormatException ignored) { }
            }
            if (tag.startsWith(ENCOUNTER_TAG_PREFIX)) {
                try {
                    encounterId = UUID.fromString(tag.substring(ENCOUNTER_TAG_PREFIX.length()));
                } catch (IllegalArgumentException ignored) { }
            }
        }
        if (townId == null || townId.isBlank()) return false;
        // Consume the marker once; replayed death notifications cannot reduce
        // pressure or count the same encounter member twice.
        if (!entity.getCommandTags().remove(BANDIT_TAG)) return false;
        if (PlayerTownRegistry.get(world).getTownById(townId).isEmpty()) return true;

        boolean finalCampMember = false;
        if (encounterId != null) {
            TownBanditSavedData saved = TownBanditSavedData.get(world);
            BanditEncounter encounter = saved.getEncounter(townId, encounterId).orElse(null);
            boolean cleared = saved.recordEncounterMemberDeath(townId, encounterId);
            finalCampMember = cleared && encounter != null && encounter.type() == BanditEncounterType.CAMP;
        }
        reduceActivity(world, townId, reduction);
        if (finalCampMember) onCampCleared(world, townId);
        return true;
    }

    public static int wildBandCapacity(int activity) {
        return tier(activity).wildBandCapacity();
    }

    public static int townBandCapacity(int activity) {
        return tier(activity).townBandCapacity();
    }

    public static int campCapacity(int activity) {
        return tier(activity).campCapacity();
    }

    private static boolean isTownOwnerOnline(ServerWorld world, String townId) {
        PlayerTownRegistry registry = PlayerTownRegistry.get(world);
        for (ServerPlayerEntity player : world.getServer().getPlayerManager().getPlayerList()) {
            if (registry.isOwner(townId, player)) return true;
        }
        return false;
    }
}
