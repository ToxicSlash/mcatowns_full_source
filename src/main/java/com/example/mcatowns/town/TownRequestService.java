package com.example.mcatowns.town;

import com.example.mcatowns.blockentity.StorehouseBlockEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Community-level Town Requests. Personal bounties are intentionally owned by Bountiful's Bounty Board.
 */
public final class TownRequestService {
    private static final List<RequestTemplate> GENERIC = List.of(
            template("timber", "Building Timber", "minecraft:oak_log", 12),
            template("stone", "Masonry Supplies", "minecraft:cobblestone", 20),
            template("coal", "Heating Fuel", "minecraft:coal", 10),
            template("wool", "Warm Bedding", "minecraft:white_wool", 8),
            template("torches", "Street Lighting", "minecraft:torch", 16)
    );

    private TownRequestService() { }

    public static void ensureStarterRequest(ServerWorld world, TownContext context, TownSavedData data) {
        if (!"player_created".equals(context.source()) || data.hasBuilding("storehouse")
                || data.getActiveRequest() != null) return;
        long day = TownManager.getDay(world);
        if (day >= data.getNextRequestDay()) data.setActiveRequest(generate(world, data, day));
    }

    public static void tickDaily(ServerWorld world, TownContext context, TownSavedData data, long day) {
        if (!data.hasBuilding("storehouse")) {
            if (!"player_created".equals(context.source())) return;
            TownRequest starter = data.getActiveRequest();
            if (starter != null && day > starter.dueDay()) data.clearRequest(day + 1);
            ensureStarterRequest(world, context, data);
            return;
        }
        TownRequest request = data.getActiveRequest();
        if (request == null) {
            if (day >= data.getNextRequestDay()) data.setActiveRequest(generate(world, data, day));
            return;
        }
        if (day < request.dueDay()) return;
        StorehouseBlockEntity storehouse = findStorehouse(world, data);
        if (storehouse == null) return; // Never fail a request because its chunk was unloaded.
        var costs = resolveCosts(request);
        if (!costs.isEmpty() && costs.entrySet().stream().allMatch(e -> count(storehouse,e.getKey()) >= e.getValue())) {
            costs.forEach((item, amount) -> remove(storehouse,item,amount));
            storehouse.markDirty();
            complete(data,request,day,"player_created".equals(context.source()));
        } else {
            // Normal requests are optional community needs.
            data.clearRequest(day + 1);
        }
    }

    /** Direct hand-in at the founder's bell, before a Storehouse exists.
     * The same active request is also eligible for existing storehouse delivery;
     * clearing it on completion prevents double rewards. */
    public static void submit(net.minecraft.server.network.ServerPlayerEntity player,
                              net.minecraft.util.math.BlockPos bell, String expectedName, long expectedDueDay) {
        var world = player.getServerWorld();
        var registry = PlayerTownRegistry.get(world);
        var town = registry.getTownAt(bell).orElse(null);
        if (town == null || !registry.isOwner(town.townId(), player)) return;
        if (!world.isChunkLoaded(bell) || player.squaredDistanceTo(bell.toCenterPos()) > 64.0) {
            player.sendMessage(net.minecraft.text.Text.literal("Stand within 8 blocks of your town bell to hand in supplies."), true);
            return;
        }
        var data = TownSavedData.get(world, town.townId());
        var request = data.getActiveRequest();
        long day = TownManager.getDay(world);
        if (request == null || !request.name().equals(expectedName) || request.dueDay() != expectedDueDay
                || day > request.dueDay()) {
            player.sendMessage(net.minecraft.text.Text.literal("This request changed or its hand-in deadline passed."), true);
            refreshBlueprint(player,town);
            return;
        }
        var costs = resolveCosts(request);
        if (costs.isEmpty()) {
            player.sendMessage(net.minecraft.text.Text.literal("Request materials are unavailable or invalid."), true);
            refreshBlueprint(player,town);
            return;
        }
        var missing = costs.entrySet().stream().filter(e ->
                com.example.mcatowns.util.InventoryHelper.count(player.getInventory(), e.getKey()) < e.getValue()).findFirst();
        if (missing.isPresent()) {
            var entry = missing.get();
            int carried = com.example.mcatowns.util.InventoryHelper.count(player.getInventory(), entry.getKey());
            player.sendMessage(net.minecraft.text.Text.literal("Missing supplies: " + displayItem(entry.getKey())
                    + " " + carried + " / " + entry.getValue() + "."), true);
            refreshBlueprint(player,town);
            return;
        }
        costs.forEach((item, amount) -> com.example.mcatowns.util.InventoryHelper.remove(player.getInventory(), item, amount));
        complete(data,request,day,true);
        TownTokenService.claimPending(player, data);
        player.sendMessage(net.minecraft.text.Text.literal("Community request completed."), false);
        refreshBlueprint(player,town);
    }

    private static void refreshBlueprint(net.minecraft.server.network.ServerPlayerEntity player,TownContext town) {
        com.example.mcatowns.event.BlueprintTownCreationHandler.refreshRequestBlueprint(player,town);
    }

    public static List<String> requirementLines(net.minecraft.server.network.ServerPlayerEntity player, TownSavedData data) {
        TownRequest request = data.getActiveRequest();
        if (request == null) return List.of();
        return requirementLines(request, item -> com.example.mcatowns.util.InventoryHelper.count(player.getInventory(), item), "carried");
    }

    public static List<String> requirementLines(ServerWorld world, TownSavedData data) {
        TownRequest request = data.getActiveRequest();
        if (request == null) return List.of();
        StorehouseBlockEntity storehouse = findStorehouse(world, data);
        return requirementLines(request, storehouse == null ? null : item -> count(storehouse, item), "stored");
    }

    private static List<String> requirementLines(TownRequest request, java.util.function.ToIntFunction<Item> available, String source) {
        // Use precisely the same aggregate costs as either transaction. Alias
        // IDs cannot appear independently affordable when their sum is not.
        var costs = resolveCosts(request);
        if (costs.isEmpty()) return List.of("✗ Invalid or unavailable request materials");
        return costs.entrySet().stream().sorted(java.util.Comparator.comparing(entry -> Registries.ITEM.getId(entry.getKey()).toString()))
                .map(entry -> {
                    String name = displayItem(entry.getKey());
                    int needed = entry.getValue();
                    if (available == null) return name + ": ? / " + needed + " (storage unavailable)";
                    int amount = available.applyAsInt(entry.getKey());
                    return (amount >= needed ? "✓ " : "✗ ") + name + ": " + amount + " / " + needed + " (" + source + ")";
                }).toList();
    }

    public static boolean materialsReady(List<String> lines) {
        return !lines.isEmpty() && lines.stream().allMatch(line -> line.startsWith("✓ "));
    }

    /** Existing generic needs are always possible. Contextual needs come only
     * from usable buildings and actual housing/food pressure, not broken facilities.
     * Repeated entries are intentional weights, not additional simultaneous tasks. */
    static List<RequestTemplate> requestPool(TownSavedData data) {
        List<RequestTemplate> pool = new ArrayList<>(GENERIC);
        if (data.getResidents().size() >= data.getPopulationCapacity()) {
            pool.addAll(GENERIC.stream().filter(template -> "timber".equals(template.id()) || "wool".equals(template.id())).toList());
        }
        if (TownProgressionService.usableCount(data, "farm") > 0) {
            pool.add(template("harvest", "Harvest Supplies", "minecraft:wheat", 12));
            if (TownProgressionService.usableCount(data, "storehouse") > 0 && data.getFoodCapacity() > 0
                    && (long)data.getFoodReserves() * 4 < data.getFoodCapacity()) {
                pool.add(template("pantry", "Community Pantry Supplies", "minecraft:bread", 10));
            }
        }
        if (TownProgressionService.usableCount(data, "blacksmith") > 0) pool.add(new RequestTemplate("smithy", "Smithy Supplies",
                Map.of("minecraft:iron_ingot", 8, "minecraft:coal", 12)));
        if (TownProgressionService.usableCount(data, "guard_post") > 0) pool.add(new RequestTemplate("guard", "Guard Equipment",
                Map.of("minecraft:arrow", 16, "minecraft:leather", 8)));
        if (TownProgressionService.usableCount(data, "scholar") > 0) pool.add(new RequestTemplate("scholar", "Scholar's Materials",
                Map.of("minecraft:paper", 16, "minecraft:book", 4, "minecraft:ink_sac", 4)));
        if (TownProgressionService.usableCount(data, "inn") > 0) pool.add(new RequestTemplate("inn", "Inn Supplies",
                Map.of("minecraft:bread", 10, "minecraft:white_wool", 6, "minecraft:glass_bottle", 4)));
        return List.copyOf(pool);
    }

    private static TownRequest generate(ServerWorld world, TownSavedData data, long day) {
        List<RequestTemplate> pool = requestPool(data);
        RequestTemplate selected = pool.get(world.random.nextInt(pool.size()));
        boolean important = data.getTownRank().ordinal() >= TownRank.HAMLET.ordinal() && world.random.nextInt(5) == 0;
        int scale = 1 + Math.max(0, data.getPopulation()) / 10 + (important ? 1 : 0);
        Map<String, Integer> requirements = new LinkedHashMap<>();
        selected.requirements().forEach((id, count) -> requirements.put(id, count * scale));
        TownRequest.Type type = important ? TownRequest.Type.IMPORTANT : TownRequest.Type.ROUTINE;
        return new TownRequest(selected.id(), selected.name(), type, requirements, day + (important ? 3 : 2),
                important ? 4 : 2, important ? 5 : 2,
                moneyReward(data.getTownRank(), selected.id(), important));
    }

    /** Provisional prices: early founders receive a small coin reward from each request;
     * later material supply and important requests supplement their town tokens. */
    static int moneyReward(TownRank rank, String templateId, boolean important) {
        if (important) return 3;
        if (rank == TownRank.UNRANKED || rank == TownRank.CAMP) return 1;
        return switch (templateId) {
            case "timber", "stone", "coal" -> 1;
            default -> 0;
        };
    }

    private static StorehouseBlockEntity findStorehouse(ServerWorld world, TownSavedData data) {
        for (RegisteredTownBuilding building : data.getRegisteredBuildings()) {
            if (!building.type().equals("storehouse") || building.status()==BuildingStatus.NEEDS_INSPECTION
                    || building.status()==BuildingStatus.INFRASTRUCTURE_BLOCKED
                    || !world.isChunkLoaded(building.pos())) continue;
            if (world.getBlockEntity(building.pos()) instanceof StorehouseBlockEntity storehouse) return storehouse;
        }
        return null;
    }

    /** One validation/preflight contract for both hand-in routes. A legacy
     * malformed request must not mint rewards or consume a partial payment. */
    private static Map<Item,Integer> resolveCosts(TownRequest request) {
        var costs=new LinkedHashMap<Item,Integer>();
        for(var entry:request.requirements().entrySet()) {
            var id=Identifier.tryParse(entry.getKey());
            if(id==null||!Registries.ITEM.containsId(id)||entry.getValue()<=0)return Map.of();
            var item=Registries.ITEM.get(id);
            if(item==net.minecraft.item.Items.AIR)return Map.of();
            long sum=(long)costs.getOrDefault(item,0)+entry.getValue();
            if(sum>Integer.MAX_VALUE)return Map.of();
            costs.put(item,(int)sum);
        }
        return costs;
    }

    private static void complete(TownSavedData data,TownRequest request,long day,boolean payCoins) {
        data.addProsperity(request.prosperityReward());
        data.addTownTokens(request.tokenReward());
        if(payCoins)data.addBevelRewards(request.bevelReward());
        data.clearRequest(day+1);
    }

    private static int count(StorehouseBlockEntity inventory, Item item) {
        int total = 0;
        for (int i = 0; i < inventory.size(); i++) if (inventory.getStack(i).isOf(item)) total += inventory.getStack(i).getCount();
        return total;
    }

    private static void remove(StorehouseBlockEntity inventory, Item item, int amount) {
        int remaining = amount;
        for (int i = 0; i < inventory.size() && remaining > 0; i++) {
            ItemStack stack = inventory.getStack(i);
            if (!stack.isOf(item)) continue;
            int remove = Math.min(remaining, stack.getCount());
            stack.decrement(remove);
            remaining -= remove;
        }
    }

    private static String displayItem(Item item) {
        String path = Registries.ITEM.getId(item).getPath().replace('_', ' ');
        return path.isEmpty() ? "Unknown material" : Character.toUpperCase(path.charAt(0)) + path.substring(1);
    }
    private static RequestTemplate template(String id, String name, String item, int count) { return new RequestTemplate(id, name, Map.of(item, count)); }
    record RequestTemplate(String id, String name, Map<String, Integer> requirements) { }
}
