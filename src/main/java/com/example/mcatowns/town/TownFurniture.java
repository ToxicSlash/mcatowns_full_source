package com.example.mcatowns.town;

import com.example.mcatowns.MCATowns;
import com.google.gson.*;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.block.*;
import net.minecraft.block.enums.BedPart;
import net.minecraft.registry.Registries;
import net.minecraft.resource.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import java.util.*;
import java.util.regex.Pattern;

/** Server-reloaded data; registry identities resolved once per reload.
 * No per-tick scans, no optional mod classes or block entities retained. */
public final class TownFurniture {
    private static final Identifier RESOURCE = new Identifier("mcatowns","town_furniture/catalog.json");
    private static final int MAX_CELLS = 8192;
    private static final Set<String> OUTDOOR = Set.of("park","campfire","bounty_board");
    private static volatile Catalog catalog = new Catalog(List.of(),Map.of(),Map.of(),Map.of());
    private static volatile long revision=0;
    public static long revision(){return revision;}
    private TownFurniture() {}
    public record Entry(FurnitureRules.Option rule, String name, List<String> variants) {}
    public record Profile(Map<String,Integer> caps, List<Integer> thresholds) {
        public int threshold(int tier) { return thresholds.get(Math.max(0,Math.min(2,tier-1))); }
    }
    public record Report(Profile profile, List<Entry> entries, FurnitureRules.Score score, boolean inspected) {}
    private record Catalog(List<Entry> entries, Map<Block,String> blocks, Map<String,Profile> profiles, Map<String,Entry> byId) {}

    public static void registerReload() {
        ResourceManagerHelper.get(ResourceType.SERVER_DATA).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override public Identifier getFabricId() { return new Identifier("mcatowns","town_furniture"); }
            @Override public void reload(ResourceManager manager) {
                try (var reader = manager.getResource(RESOURCE).orElseThrow().getReader()) {
                    var root = JsonParser.parseReader(reader).getAsJsonObject();
                    var entries = new ArrayList<Entry>();
                    var blocks = new IdentityHashMap<Block,String>();
                    var ids = new LinkedHashMap<String,Entry>();
                    var profiles = new LinkedHashMap<String,Profile>();
                    for (var element : root.getAsJsonArray("entries")) {
                        if (entries.size() >= 128) throw new IllegalArgumentException("Too many furniture families");
                        var e = element.getAsJsonObject();
                        var rule = new FurnitureRules.Option(str(e,"id"),str(e,"category"),str(e,"family"),
                                bound(e,"quality",1,3),bound(e,"points",1,5),bound(e,"max",1,8));
                        if (ids.containsKey(rule.id())) throw new IllegalArgumentException("Duplicate "+rule.id());
                        var patterns = new ArrayList<Pattern>();
                        for (var pattern : e.getAsJsonArray("selectors")) patterns.add(Pattern.compile(pattern.getAsString()));
                        var variants = new ArrayList<String>();
                        for (Block block : Registries.BLOCK) {
                            String id = Registries.BLOCK.getId(block).toString();
                            if (id.startsWith("immersive_furniture:") && Set.of("immersive_furniture:furniture","immersive_furniture:furniture_entity",
                                    "immersive_furniture:furniture_light","immersive_furniture:furniture_proxy").contains(id)) continue;
                            if (blocks.containsKey(block) || patterns.stream().noneMatch(p -> p.matcher(id).matches())) continue;
                            blocks.put(block,rule.id());
                            if (block.asItem() != net.minecraft.item.Items.AIR)
                                variants.add(Registries.ITEM.getId(block.asItem()).toString());
                        }
                        var entry = new Entry(rule,str(e,"name"),variants.stream().distinct().sorted().toList());
                        entries.add(entry); ids.put(rule.id(),entry);
                    }
                    for (var pair : root.getAsJsonObject("profiles").entrySet()) {
                        var obj = pair.getValue().getAsJsonObject();
                        var caps = new LinkedHashMap<String,Integer>();
                        obj.getAsJsonObject("categories").entrySet().forEach(e -> caps.put(e.getKey(),Math.max(1,Math.min(12,e.getValue().getAsInt()))));
                        if (caps.size()>24) throw new IllegalArgumentException("Too many categories");
                        var t = obj.getAsJsonArray("thresholds");
                        profiles.put(pair.getKey(),new Profile(Collections.unmodifiableMap(caps),List.of(t.get(0).getAsInt(),t.get(1).getAsInt(),t.get(2).getAsInt())));
                    }
                    catalog = new Catalog(List.copyOf(entries),Collections.unmodifiableMap(blocks),Map.copyOf(profiles),Map.copyOf(ids));
                    revision++;
                    MCATowns.LOGGER.info("Town furniture loaded {} families, {} actual blocks, {} building profiles",entries.size(),blocks.size(),profiles.size());
                    for (var entry : entries) if (!entry.variants().isEmpty())
                        MCATowns.LOGGER.info("TOWN_FURNITURE_FAMILY {} variants={} example={}",entry.rule().id(),entry.variants().size(),entry.variants().get(0));
                } catch (Exception e) {
                    MCATowns.LOGGER.error("Invalid town furniture catalogue; retaining previous rules",e);
                }
            }
        });
    }
    private static String str(JsonObject obj,String key) { String s=obj.get(key).getAsString(); if(s.isBlank()||s.length()>64) throw new IllegalArgumentException(key); return s; }
    private static int bound(JsonObject obj,String key,int min,int max) { int n=obj.get(key).getAsInt(); if(n<min||n>max) throw new IllegalArgumentException(key); return n; }
    public static boolean isFurniture(Block block) {
        var entry=entryFor(block);
        return entry!=null && !"materials".equals(entry.rule().category());
    }

    static boolean isStockpile(Block block) {
        var entry=entryFor(block);
        return entry!=null && "materials".equals(entry.rule().category());
    }

    private static Entry entryFor(Block block) {
        Catalog c=catalog;
        var id=c.blocks().get(block);
        return id==null?null:c.byId().get(id);
    }

    public static Report preview(String type) { return report(type,Map.of(),false); }
    private static Report report(String type,Map<String,Integer> counts,boolean inspected) {
        Catalog c=catalog;
        Profile profile=c.profiles().getOrDefault(type,new Profile(Map.of(),List.of(0,0,0)));
        var entries=c.entries().stream().filter(e->!e.variants().isEmpty() && profile.caps().containsKey(e.rule().category())).toList();
        return new Report(profile,entries,FurnitureRules.score(entries.stream().map(Entry::rule).toList(),counts,profile.caps()),inspected);
    }

    public static Report inspect(ServerWorld world,TownSavedData data,String type,BlockPos anchor,UUID buildingId,List<BlockPos> footprint) {
        if (!world.isChunkLoaded(anchor)) return preview(type);
        Set<BlockPos> cells=new LinkedHashSet<>();
        if (OUTDOOR.contains(type)) {
            int radius="park".equals(type)?6:4;
            for(BlockPos cell:BlockPos.iterate(anchor.add(-radius,-1,-radius),anchor.add(radius,2,radius)))
                cells.add(cell.toImmutable());
        } else {
            if(footprint.isEmpty()) return preview(type);
            for(var floor:footprint) {
                cells.add(floor); cells.add(floor.up());
                if("farm".equals(type)) for(var direction:net.minecraft.util.math.Direction.Type.HORIZONTAL)
                    cells.add(floor.offset(direction).up());
                if(cells.size()>MAX_CELLS) return preview(type);
            }
        }
        // Give enclosed/field footprints priority over outdoor areas, and resolve
        // outdoor overlaps deterministically by nearest registered anchor.
        Set<BlockPos> excluded=new HashSet<>();
        var neighbors=TownBuildingService.nearbyBuildingClaims(world,data,cells);
        for(var claim:neighbors) {
            if(claim.isSelf(data,buildingId)) continue;
            for(var floor:claim.footprint()) {
                if(cells.contains(floor)) excluded.add(floor);
                if(cells.contains(floor.up())) excluded.add(floor.up());
            }
        }
        var counts=new HashMap<String,Integer>();
        Catalog c=catalog;
        // Precompute rival outdoor claims once, including both parts of any
        // multipart furniture, rather than evaluating rival streams per block.
        if(OUTDOOR.contains(type)) for(var claim:neighbors) {
            var other=claim.building();
            if(claim.isSelf(data,buildingId)||!OUTDOOR.contains(other.type())
                    ||other.anchor().getSquaredDistance(anchor)>24*24) continue;
            int radius="park".equals(other.type())?6:4;
            var p=other.anchor();
            for(var mutable:BlockPos.iterate(p.add(-radius,-1,-radius),p.add(radius,2,radius))) {
                if(!cells.contains(mutable)) continue;
                double own=anchor.getSquaredDistance(mutable), rival=p.getSquaredDistance(mutable);
                int tie=claim.town().getTownId().compareTo(data.getTownId());
                if(tie==0) tie=other.id().compareTo(buildingId);
                if(rival<own || rival==own && tie<0) excluded.add(mutable.toImmutable());
            }
        }
        for(var pos:cells) {
            if(world.isOutOfHeightLimit(pos)||!world.getWorldBorder().contains(pos)||!world.isChunkLoaded(pos)) return preview(type);
            if(excluded.contains(pos)) continue;
            var state=world.getBlockState(pos);
            String option=c.blocks().get(state.getBlock());
            if(option==null) continue;
            // Both parts must belong to this inspection. A clipped, orphaned or
            // conflicting multipart furnishing must not grant points.
            if(state.contains(Properties.BED_PART)){
                if(state.get(Properties.BED_PART)!=BedPart.HEAD||!state.contains(Properties.HORIZONTAL_FACING)) continue;
                var foot=pos.offset(state.get(Properties.HORIZONTAL_FACING).getOpposite());
                if(!cells.contains(foot)||excluded.contains(foot)||!world.isChunkLoaded(foot)) continue;
                var other=world.getBlockState(foot);
                if(other.getBlock()!=state.getBlock()||!other.contains(Properties.BED_PART)
                        ||other.get(Properties.BED_PART)!=BedPart.FOOT||!other.contains(Properties.HORIZONTAL_FACING)
                        ||other.get(Properties.HORIZONTAL_FACING)!=state.get(Properties.HORIZONTAL_FACING)) continue;
            }
            if(state.contains(Properties.DOUBLE_BLOCK_HALF)){
                if(state.get(Properties.DOUBLE_BLOCK_HALF)!=net.minecraft.block.enums.DoubleBlockHalf.LOWER) continue;
                var upper=pos.up();
                if(!cells.contains(upper)||excluded.contains(upper)||!world.isChunkLoaded(upper)) continue;
                var other=world.getBlockState(upper);
                if(other.getBlock()!=state.getBlock()||!other.contains(Properties.DOUBLE_BLOCK_HALF)
                        ||other.get(Properties.DOUBLE_BLOCK_HALF)!=net.minecraft.block.enums.DoubleBlockHalf.UPPER) continue;
            }
            counts.merge(option,1,Integer::sum);
        }
        return report(type,counts,true);
    }

    public static Report inspectRegistered(ServerWorld world,TownSavedData data,RegisteredTownBuilding building) {
        if(!TownBuildingService.buildingBoundsLoaded(world,building)) return preview(building.type());
        var footprint=BuildingUpgradeService.supported(building.type())
                ? TownBuildingService.upgradeFootprint(world,data,building) : TownBuildingService.mapFootprint(world,data,building);
        if(BuildingUpgradeService.supported(building.type())
                && (footprint.isEmpty()||TownBuildingService.overlapsRegisteredStructure(world,data,footprint,building.id())))
            return preview(building.type());
        return inspect(world,data,building.type(),building.anchor(),building.id(),footprint);
    }
}
