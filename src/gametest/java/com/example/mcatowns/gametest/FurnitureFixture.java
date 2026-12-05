package com.example.mcatowns.gametest;
import com.example.mcatowns.town.*;
import net.minecraft.block.Blocks;
import net.minecraft.block.BlockState;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import java.util.*;

final class FurnitureFixture {
    static void verify(ServerPlayerEntity player,TownSavedData data,BlockPos base){
        var world=player.getServerWorld();
        var home=TownFurniture.preview("residence");
        for(String namespace:List.of("handcrafted","furniture"))
            check(home.entries().stream().flatMap(e->e.variants().stream()).anyMatch(id->id.startsWith(namespace+":")),
                    "No real residence furniture from "+namespace);
        // Immersive Furniture uses generic blocks, not concrete furniture IDs.
        // Do not award points to its placeholder/proxy until a typed adapter exists.
        for(String path:List.of("furniture","furniture_entity","furniture_light","furniture_proxy")){
            var id=new Identifier("immersive_furniture",path);
            check(Registries.BLOCK.containsId(id),"Installed dynamic furniture block missing: "+id);
            check(!TownFurniture.isFurniture(Registries.BLOCK.get(id)),"Untyped furniture proxy incorrectly contributes: "+id);
        }
        check(home.entries().stream().flatMap(e->e.variants().stream()).noneMatch(id->id.startsWith("immersive_furniture:")),
                "Untyped dynamic furniture must not be advertised as a concrete furnishing");
        System.out.println("TOWN_CONNECTED_DYNAMIC_FURNITURE_DEFERRED");
        var chair=home.entries().stream().filter(e->e.rule().id().equals("chair")).flatMap(e->e.variants().stream())
                .filter(id->id.startsWith("handcrafted:")).findFirst().orElseThrow();
        var block=Registries.BLOCK.get(new Identifier(chair));
        var sofa=Registries.BLOCK.get(new Identifier("furniture","sofa_red"));
        check(home.entries().stream().anyMatch(e->e.rule().id().equals("sofa")&&e.variants().contains("furniture:sofa_red")),
                "Installed Let's Do sofa missing from catalogue");
        check(home.entries().stream().anyMatch(e->e.rule().id().equals("fancy_bed")&&e.variants().contains("handcrafted:oak_fancy_bed")),
                "Installed Handcrafted fancy bed missing from catalogue");
        var saved=new LinkedHashMap<BlockPos,BlockState>();
        var footprint=new ArrayList<BlockPos>();
        try {
            for(int i=0;i<8;i++){
                var pos=base.add(i%4,0,i/4);
                footprint.add(pos);
                saved.put(pos,world.getBlockState(pos)); saved.put(pos.down(),world.getBlockState(pos.down()));
                world.setBlockState(pos.down(),Blocks.STONE.getDefaultState());
                world.setBlockState(pos,i<4?block.getDefaultState():Blocks.GRINDSTONE.getDefaultState(),3);
            }
            var score=TownFurniture.inspect(world,data,"residence",base,new UUID(0,1),footprint);
            check(score.inspected() && score.score().categories().getOrDefault("seating",0)==2,"Modded seating cap failed");
            world.setBlockState(footprint.get(0),sofa.getDefaultState(),3);
            var replacement=TownFurniture.inspect(world,data,"residence",base,new UUID(0,1),footprint);
            check(replacement.score().categories().getOrDefault("seating",0)==2
                    && replacement.score().options().get("chair").points()==0
                    && replacement.score().options().get("sofa").points()==2,
                    "Native sofa must replace chairs, not stack");
            var smith=TownFurniture.inspect(world,data,"blacksmith",base,new UUID(0,1),footprint);
            check(smith.inspected() && smith.score().categories().getOrDefault("sharpening",0)==1,"Grindstone cap failed");
            var bed=home.entries().stream().filter(e->e.rule().id().equals("bed")).findFirst().orElseThrow();
            check(bed.variants().size()>=16,"Vanilla colour alternatives missing");
            var actual=data.getRegisteredBuildings().stream().filter(b->b.type().equals("residence")).findFirst().orElseThrow();
            var actualScore=TownFurniture.inspectRegistered(world,data,actual);
            check(actualScore.inspected() && actualScore.score().options().get("bed").count()==1,"Native bed halves not deduplicated");
            var bedHead=TownBuildingService.residenceFootprint(world,actual.anchor()).stream()
                    .flatMap(p->java.util.stream.Stream.of(p,p.up()))
                    .filter(p->world.getBlockState(p).contains(net.minecraft.state.property.Properties.BED_PART)
                            && world.getBlockState(p).get(net.minecraft.state.property.Properties.BED_PART)==net.minecraft.block.enums.BedPart.HEAD)
                    .findFirst().orElseThrow();
            var clipped=TownFurniture.inspect(world,data,"residence",bedHead,actual.id(),List.of(bedHead));
            check(clipped.inspected()&&clipped.score().categories().getOrDefault("bedding",0)==0,
                    "A bed crossing an inspection boundary must not grant bedding points");
            // A second founded town with its own saved footprint cannot reuse
            // this bed or register the same physical building.
            var registry=PlayerTownRegistry.get(world);
            var rivalAnchor=actual.anchor().add(32,0,0);
            check(registry.getTownAt(rivalAnchor).isEmpty(),"Rival fixture anchor occupied");
            var rivalContext=registry.createTown(world,player,rivalAnchor);
            var rival=TownSavedData.get(world,rivalContext.townId());
            try {
                var ownFootprint=TownBuildingService.residenceFootprint(world,actual.anchor());
                check(TownBuildingService.overlapsRegisteredStructure(world,rival,ownFootprint,null),
                        "Cross-town duplicate structure accepted");
                check(TownBuildingService.overlapsRegisteredStructure(world,rival,List.of(actual.anchor()),null),
                        "Cross-town duplicate anchor accepted");
                var rivalScore=TownFurniture.inspect(world,rival,"residence",actual.anchor(),new UUID(0,2),ownFootprint);
                check(rivalScore.inspected()&&rivalScore.score().categories().getOrDefault("bedding",0)==0,
                        "Another town reused residence bedding");
                check(!TownBuildingService.overlapsRegisteredStructure(world,data,ownFootprint,actual.id()),
                        "Own registered residence blocked itself");
            } finally {
                registry.removeOwnedTown(rivalAnchor,player.getUuid());
            }
            data.cacheFurnitureScore(actual.id(),actualScore.score().total());
            var loaded=TownSavedData.fromNbt(data.snapshotNbt());
            check(loaded.getFurnitureScore(actual.id())==actualScore.score().total(),"Furniture score lost on save");
            System.out.println("TOWN_CONNECTED_FURNITURE_RULES_OK");
        }finally{saved.forEach((pos,state)->world.setBlockState(pos,state,3));}
    }
    /** Real survival-mode purchase using an already registered, enclosed home.
     * Rank is seeded in this fixture (not a complete progression playthrough). */
    static void verifyUpgrade(ServerPlayerEntity player,TownSavedData data) {
        var world=player.getServerWorld();
        var home=data.getRegisteredBuildings().stream().filter(b->b.type().equals("residence")).findFirst().orElseThrow();
        check(data.purchasedTier(home)==1 && home.tier()==1,"Unexpected starting residence tier");
        var footprint=TownBuildingService.residenceFootprint(world,home.anchor());
        var empty=footprint.stream().filter(pos->world.getBlockState(pos).isAir()&&world.getBlockState(pos.up()).isAir())
                .filter(pos->!pos.equals(home.anchor())).limit(5).toList();
        check(empty.size()==5,"Upgrade fixture needs five free interior cells");
        var saved=new LinkedHashMap<BlockPos,BlockState>();
        var inventory=player.getInventory();
        var original=new ArrayList<net.minecraft.item.ItemStack>();
        for(int i=0;i<inventory.size();i++)original.add(inventory.getStack(i).copy());
        double x=player.getX(),y=player.getY(),z=player.getZ();
        float yaw=player.getYaw(),pitch=player.getPitch();
        int previousSlot=inventory.selectedSlot;
        var coin=TownMoney.feeCoin();
        check(coin!=null,"Currency provider missing");
        try {
            check(data.getTownRank()==TownRank.HAMLET,"Earned rank progression must precede upgrade fixture");
            player.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
            player.teleport(world,home.anchor().getX()+.5,home.anchor().getY(),home.anchor().getZ()+.5,0,0);
            inventory.clear();
            inventory.selectedSlot=0;
            inventory.setStack(0,new net.minecraft.item.ItemStack(Registries.ITEM.get(new Identifier("mca","blueprint"))));
            inventory.setStack(1,TownTokenService.create(data,com.example.mcatowns.registry.ModItems.TOWN_TOKEN,2));
            inventory.setStack(2,new net.minecraft.item.ItemStack(coin,4));
            // First reject a home with insufficient furnishings.
            var before=TownFurniture.inspectRegistered(world,data,home);
            check(before.inspected()&&before.score().total()<6,"Expected unfurnished starter home");
            BuildingUpgradeService.buy(player,"residence",home.id(),1);
            check(data.purchasedTier(home)==1 && TownTokenService.count(inventory,data)==2
                    && com.example.mcatowns.util.InventoryHelper.count(inventory,coin)==4,"Unfurnished purchase charged inventory");
            var blocks=List.of(Registries.BLOCK.get(new Identifier("furniture","sofa_red")),
                    Registries.BLOCK.get(new Identifier("handcrafted","oak_desk")),Blocks.BARREL,Blocks.RED_CARPET,Blocks.LANTERN);
            for(int i=0;i<5;i++){
                var pos=empty.get(i);saved.put(pos,world.getBlockState(pos));world.setBlockState(pos,blocks.get(i).getDefaultState(),3);
            }
            var ready=TownFurniture.inspectRegistered(world,data,home);
            check(ready.inspected()&&ready.score().total()>=6,"Native furnishings did not reach T2: "+ready.score().total());
            // Combined-cost preflight: lack one coin.
            inventory.setStack(2,new net.minecraft.item.ItemStack(coin,3));
            BuildingUpgradeService.buy(player,"residence",home.id(),1);
            check(data.purchasedTier(home)==1 && TownTokenService.count(inventory,data)==2
                    && com.example.mcatowns.util.InventoryHelper.count(inventory,coin)==3,"Insufficient fee charged tokens");
            inventory.setStack(2,new net.minecraft.item.ItemStack(coin,4));
            BuildingUpgradeService.buy(player,"residence",home.id(),1);
            var paid=data.getBuildingAt(home.anchor());
            check(data.purchasedTier(paid)==2&&paid.tier()==2,"Real paid residence upgrade failed");
            check(TownTokenService.count(inventory,data)==0&&com.example.mcatowns.util.InventoryHelper.count(inventory,coin)==0,
                    "Paid upgrade did not charge exact price");
            BuildingUpgradeService.buy(player,"residence",home.id(),1);
            check(data.purchasedTier(data.getBuildingAt(home.anchor()))==2,"Stale upgrade request changed paid tier");
            for(var e:saved.entrySet())world.setBlockState(e.getKey(),e.getValue(),3);
            saved.keySet().forEach(pos->FurnitureInvalidation.mark(world,pos));
            FurnitureInvalidation.refresh(world,data,FurnitureInvalidation.drain(world));
            var suspended=data.getBuildingAt(home.anchor());
            check(suspended.tier()==1&&data.purchasedTier(suspended)==2,"Furnishing removal erased entitlement or kept bonus");
            var reloaded=TownSavedData.fromNbt(data.snapshotNbt());
            check(reloaded.purchasedTier(reloaded.getBuildingAt(home.anchor()))==2
                    &&reloaded.getBuildingAt(home.anchor()).tier()==1,"Suspended tier did not survive save");
            for(int i=0;i<5;i++)world.setBlockState(empty.get(i),blocks.get(i).getDefaultState(),3);
            saved.keySet().forEach(pos->FurnitureInvalidation.mark(world,pos));
            FurnitureInvalidation.refresh(world,data,FurnitureInvalidation.drain(world));
            check(data.getBuildingAt(home.anchor()).tier()==2&&TownTokenService.count(inventory,data)==0
                    &&com.example.mcatowns.util.InventoryHelper.count(inventory,coin)==0,"Restoration required payment or failed");
            System.out.println("TOWN_CONNECTED_RESIDENCE_UPGRADE_OK");
            verifyWorkplace(player,data,home.anchor().up(16),coin);
            verifyStorage(player,data,home.anchor().up(16),coin);
        }finally{
            saved.forEach((pos,state)->world.setBlockState(pos,state,3));
            for(int i=0;i<original.size();i++)inventory.setStack(i,original.get(i));
            inventory.selectedSlot=previousSlot;
            player.teleport(world,x,y,z,yaw,pitch);
            TownBuildingService.refreshInspectionState(world,data,world.getTimeOfDay()/24000);
        }
    }
    /** Real enclosed architect office, seeded registration (not a rank playthrough).
     * Exercise native station gates, exact charge and suspension/restoration. */
    private static void verifyWorkplace(ServerPlayerEntity player,TownSavedData data,BlockPos origin,net.minecraft.item.Item coin) {
        var world=player.getServerWorld();
        var inventory=player.getInventory();
        var saved=new LinkedHashMap<BlockPos,BlockState>();
        var anchor=origin;
        var office=new RegisteredTownBuilding(UUID.randomUUID(),"civic_office",1,anchor,
                origin.add(-2,0,-2),origin.add(2,2,2),BuildingStatus.UNDERSTAFFED,0,List.of(),0,0);
        boolean registered=false;
        try {
            for(var p:BlockPos.iterate(origin.add(-3,-1,-3),origin.add(3,3,3))) {
                var pos=p.toImmutable();
                check(world.isChunkLoaded(pos),"Workplace fixture chunk not loaded");
                saved.put(pos,world.getBlockState(pos));
                boolean shell=Math.abs(pos.getX()-origin.getX())==3||Math.abs(pos.getZ()-origin.getZ())==3
                        ||pos.getY()==origin.getY()-1||pos.getY()==origin.getY()+3;
                world.setBlockState(pos,shell?Blocks.STONE.getDefaultState():Blocks.AIR.getDefaultState(),3);
            }
            world.setBlockState(anchor,com.example.mcatowns.registry.ModBlocks.MAYOR_DESK.getDefaultState(),3);
            var furniture=List.of(Registries.BLOCK.get(new Identifier("furniture","sofa_red")),
                    Registries.BLOCK.get(new Identifier("handcrafted","oak_desk")),Blocks.BOOKSHELF,Blocks.BOOKSHELF,Blocks.LANTERN);
            var spots=List.of(origin.add(-1,0,-1),origin.add(1,0,-1),origin.add(-2,0,1),origin.add(2,0,1),origin.add(0,0,2));
            for(int i=0;i<furniture.size();i++)world.setBlockState(spots.get(i),furniture.get(i).getDefaultState(),3);
            check(data.registerBuilding(office),"Office fixture registration failed");
            registered=true;
            var cells=TownBuildingService.mapFootprint(world,data,office);
            check(cells.contains(anchor),"Office enclosure must include the native Mayor Desk");
            check(cells.containsAll(spots),"Office enclosure omitted native furnishings");
            data.setBuildingFootprint(office.id(),cells);
            player.teleport(world,origin.getX()+.5,origin.getY(),origin.getZ()+1.5,0,0);
            inventory.setStack(1,TownTokenService.create(data,com.example.mcatowns.registry.ModItems.TOWN_TOKEN,2));
            inventory.setStack(2,new net.minecraft.item.ItemStack(coin,4));
            var noStation=TownFurniture.inspectRegistered(world,data,office);
            check(noStation.inspected()&&noStation.score().total()>=6,"Office needs enough decoration to test station gate");
            BuildingUpgradeService.buy(player,"civic_office",office.id(),1);
            check(data.purchasedTier(office)==1&&TownTokenService.count(inventory,data)==2
                    &&com.example.mcatowns.util.InventoryHelper.count(inventory,coin)==4,"Missing station charged upgrade");
            var lectern=origin.add(1,0,1);
            world.setBlockState(lectern,Blocks.LECTERN.getDefaultState(),3);
            BuildingUpgradeService.buy(player,"civic_office",office.id(),1);
            var paid=data.getBuildingAt(anchor);
            check(paid.tier()==2&&data.purchasedTier(paid)==2
                    &&TownTokenService.count(inventory,data)==0
                    &&com.example.mcatowns.util.InventoryHelper.count(inventory,coin)==0,"Office purchase failed or charged incorrectly");
            world.setBlockState(lectern,Blocks.AIR.getDefaultState(),3);
            FurnitureInvalidation.mark(world,lectern);
            FurnitureInvalidation.refresh(world,data,FurnitureInvalidation.drain(world));
            var suspended=data.getBuildingAt(anchor);
            check(suspended.tier()==1&&data.purchasedTier(suspended)==2,"Missing workstation did not suspend entitlement");
            world.setBlockState(lectern,Blocks.LECTERN.getDefaultState(),3);
            FurnitureInvalidation.mark(world,lectern);
            FurnitureInvalidation.refresh(world,data,FurnitureInvalidation.drain(world));
            check(data.getBuildingAt(anchor).tier()==2&&TownTokenService.count(inventory,data)==0,"Workplace restoration failed");
            // A programmatic station replacement must suspend the paid
            // entitlement even when decoration and research scores remain high.
            world.setBlockState(anchor,Blocks.AIR.getDefaultState(),3);
            FurnitureInvalidation.mark(world,anchor);
            FurnitureInvalidation.refresh(world,data,FurnitureInvalidation.drain(world));
            var missingDesk=data.getBuildingAt(anchor);
            check(missingDesk.tier()==1&&data.purchasedTier(missingDesk)==2
                    &&data.getFurnitureScore(office.id())==0,"Missing native desk retained workplace benefits");
            world.setBlockState(anchor,com.example.mcatowns.registry.ModBlocks.MAYOR_DESK.getDefaultState(),3);
            FurnitureInvalidation.mark(world,anchor);
            FurnitureInvalidation.refresh(world,data,FurnitureInvalidation.drain(world));
            check(data.getBuildingAt(anchor).tier()==2&&TownTokenService.count(inventory,data)==0,
                    "Native desk restoration must not charge again");
            System.out.println("TOWN_CONNECTED_WORKPLACE_UPGRADE_OK");
        } finally {
            if(registered)data.unregisterBuilding(anchor);
            saved.forEach((p,state)->world.setBlockState(p,state,3));
        }
    }
    private static void verifyStorage(ServerPlayerEntity player,TownSavedData data,BlockPos origin,net.minecraft.item.Item coin) {
        var world=player.getServerWorld();
        var inventory=player.getInventory();
        var saved=new LinkedHashMap<BlockPos,BlockState>();
        var station=com.example.mcatowns.registry.ModBlocks.STOREHOUSE;
        var building=new RegisteredTownBuilding(UUID.randomUUID(),"storehouse",1,origin,
                origin.add(-2,0,-2),origin.add(2,2,2),BuildingStatus.UNDERSTAFFED,0,List.of(),0,0);
        boolean registered=false;
        try {
            for(var p:BlockPos.iterate(origin.add(-3,-1,-3),origin.add(3,3,3))) {
                var pos=p.toImmutable();
                check(world.isChunkLoaded(pos),"Storage fixture chunk not loaded");
                saved.put(pos,world.getBlockState(pos));
                boolean shell=Math.abs(pos.getX()-origin.getX())==3||Math.abs(pos.getZ()-origin.getZ())==3
                        ||pos.getY()==origin.getY()-1||pos.getY()==origin.getY()+3;
                world.setBlockState(pos,shell?Blocks.STONE.getDefaultState():Blocks.AIR.getDefaultState(),3);
            }
            world.setBlockState(origin,station.getDefaultState(),3);
            var blocks=List.of(Blocks.BARREL,Blocks.BARREL,Blocks.HAY_BLOCK,Blocks.HAY_BLOCK,
                    Registries.BLOCK.get(new Identifier("handcrafted","oak_desk")),Blocks.LANTERN);
            var spots=List.of(origin.add(-2,0,-1),origin.add(2,0,-1),origin.add(-1,0,1),
                    origin.add(1,0,1),origin.add(0,0,-2),origin.add(0,0,2));
            for(int i=0;i<blocks.size();i++)world.setBlockState(spots.get(i),blocks.get(i).getDefaultState(),3);
            // Hay is permitted as an enclosed stockpile, not as a path
            // through a structural wall or as extra floor-plan area.
            var stockWall=origin.add(3,0,0);
            world.setBlockState(stockWall,Blocks.HAY_BLOCK.getDefaultState(),3);
            world.setBlockState(stockWall.up(),Blocks.HAY_BLOCK.getDefaultState(),3);
            check(data.registerBuilding(building),"Storage fixture registration failed");
            registered=true;
            var cells=TownBuildingService.mapFootprint(world,data,building);
            check(cells.contains(origin)&&cells.containsAll(spots)&&!cells.contains(stockWall),
                    "Storage footprint incomplete or crossed stockpile wall: "+spots.stream().filter(pos->!cells.contains(pos)).toList());
            data.setBuildingFootprint(building.id(),cells);
            inventory.setStack(1,TownTokenService.create(data,com.example.mcatowns.registry.ModItems.TOWN_TOKEN,2));
            inventory.setStack(2,new net.minecraft.item.ItemStack(coin,4));
            var report=TownFurniture.inspectRegistered(world,data,building);
            check(report.inspected()&&report.score().categories().getOrDefault("materials",0)==2
                    &&report.score().total()>=6,"Storage furnishing score incomplete: "+report.score());
            BuildingUpgradeService.buy(player,"storehouse",building.id(),1);
            var paid=data.getBuildingAt(origin);
            check(paid.tier()==2&&data.purchasedTier(paid)==2&&TownTokenService.count(inventory,data)==0
                    &&com.example.mcatowns.util.InventoryHelper.count(inventory,coin)==0,"Storage upgrade failed");
            world.setBlockState(spots.get(0),Blocks.AIR.getDefaultState(),3);
            world.setBlockState(spots.get(1),Blocks.AIR.getDefaultState(),3);
            FurnitureInvalidation.mark(world,origin);
            FurnitureInvalidation.refresh(world,data,FurnitureInvalidation.drain(world));
            check(data.getBuildingAt(origin).tier()==1&&data.purchasedTier(paid)==2,"Storage loss did not suspend tier");
            for(int i=0;i<2;i++)world.setBlockState(spots.get(i),blocks.get(i).getDefaultState(),3);
            FurnitureInvalidation.mark(world,origin);
            FurnitureInvalidation.refresh(world,data,FurnitureInvalidation.drain(world));
            check(data.getBuildingAt(origin).tier()==2&&TownTokenService.count(inventory,data)==0,"Storage restoration failed");
            System.out.println("TOWN_CONNECTED_STORAGE_UPGRADE_OK");
        } finally {
            if(registered)data.unregisterBuilding(origin);
            saved.forEach((pos,state)->world.setBlockState(pos,state,3));
        }
    }
    private static void check(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
}
