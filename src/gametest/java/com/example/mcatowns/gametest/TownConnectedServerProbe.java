package com.example.mcatowns.gametest;

import com.example.mcatowns.town.*;
import com.example.mcatowns.registry.ModItems;
import com.example.mcatowns.integration.MCAIntegration;
import com.example.mcatowns.util.InventoryHelper;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameRules;
import net.minecraft.world.GameMode;
import java.nio.file.Files;
import java.nio.file.Path;

public final class TownConnectedServerProbe implements ModInitializer {
    private static final BlockPos BASE = new BlockPos(2, 100, 2);
    private static final BlockPos FARM = BASE.add(8, 0, 0);
    private static final BlockPos CAMPFIRE = BASE.add(0, 0, 14);
    private static final BlockPos HOUSE = BASE.add(-15, 0, 0);
    // Far beyond the spawn tickets and the connected fixture's simulation distance.
    private static final BlockPos UA_FARM = new BlockPos(2049, 100, 2049);
    private static final String UA_TOWN = "ci_natural_ua_farm";
    private static final java.util.UUID UA_FARM_ID = java.util.UUID.fromString("2b4bac44-aaf6-4b4c-a7f2-3711da7ec931");
    private static final BlockPos COZY_SOIL = UA_FARM.add(10, 0, 8);
    private java.lang.reflect.Field cozyObserverField;
    private Object cozyCare;
    private long cozyExpiry;
    private final java.util.List<Double> cozyObservedOdds = new java.util.ArrayList<>();
    private long uaUnloadedAt = -1;
    private long uaCaughtUpAt = -1;
    private int uaPreviousRandomTicks;
    private Path shared;
    private String phase = "";
    private int age;
    private int acknowledged;
    private Item crown;
    private Item feeCoin;
    private String foundedTownId;
    private String foundedName;
    private int foundedTax;
    private java.util.Set<java.util.UUID> foundedBuildings;
    private net.minecraft.entity.passive.VillagerEntity architect;
    private RegisteredTownBuilding researchOffice;
    private RegisteredTownBuilding researchStorehouse;
    private int researchTokens;
    private String previousEssenceItem;
    private net.minecraft.entity.passive.VillagerEntity recruit;
    private RegisteredTownBuilding recruitResidence;
    private int previousFriendship;
    private int previousSpecialistChance;
    private int recruitmentCost;
    private ProgressionFixture progression;
    private final QuestContractFixture questContract = new QuestContractFixture();
    private SpecialistClaimRestartFixture.UnloadedTravel specialistTravel;
    private SpecialistClaimRestartFixture.SmithRegistration specialistSmith;
    private BusyHamletProfileFixture busyHamlet;
    private java.util.concurrent.CompletableFuture<Void> specialistReload;

    @Override public void onInitialize() {
        String path = System.getProperty("town.test.connected");
        if (path == null) return;
        shared = Path.of(path);
        questContract.register();
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (phase.equals("complete")) return;
            if (phase.equals("owner_complete") || phase.startsWith("visitor_")) {
                var visitor = server.getPlayerManager().getPlayer("TownVisitorCI");
                if (visitor != null) {
                    try {
                        visitorPhase(visitor);
                    } catch (Exception e) {
                        throw new IllegalStateException("Visitor probe failed at " + phase, e);
                    }
                }
                return;
            }
            var player = server.getPlayerManager().getPlayer("TownVisualCI");
            if (player == null) return;
            try {
                if (++age > 900) throw new IllegalStateException("Connected phase timed out: " + phase);
                var world = player.getServerWorld();
                questContract.tick(player);
                var registry = PlayerTownRegistry.get(world);
                if (phase.isEmpty()) {
                    crown = Registries.ITEM.get(new Identifier("numismatics", "crown"));
                    require(crown != Items.AIR, "Installed Numismatics crown missing");
                    feeCoin = Registries.ITEM.get(new Identifier("numismatics", "bevel"));
                    require(feeCoin != Items.AIR && feeCoin == com.example.mcatowns.town.TownMoney.feeCoin(), "Installed Bevel / configured currency missing");
                    require(MCAIntegration.isMcaLoaded(), "MCA absent");
                    player.changeGameMode(GameMode.SURVIVAL);
                    world.getGameRules().get(GameRules.RANDOM_TICK_SPEED).set(0, server);
                    for (int x = -1; x <= 14; x++) for (int z = -1; z <= 6; z++) {
                        BlockPos p = BASE.add(x, -1, z);
                        world.setBlockState(p, Blocks.STONE.getDefaultState());
                    }
                    for (int x = 0; x < 6; x++) for (int z = 0; z < 3; z++) {
                        BlockPos p = FARM.add(x, -1, z);
                        world.setBlockState(p, Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7));
                        world.setBlockState(p.up(), Blocks.WHEAT.getDefaultState());
                    }
                    for (int x = -2; x <= 2; x++) for (int z = -4; z <= 2; z++) {
                        world.setBlockState(CAMPFIRE.add(x, -1, z), Blocks.STONE.getDefaultState());
                    }
                    world.setBlockState(CAMPFIRE, Blocks.CAMPFIRE.getDefaultState());
                    player.getInventory().clear();
                    player.getInventory().selectedSlot = 0;
                    player.getInventory().setStack(0, new ItemStack(Registries.ITEM.get(new Identifier("mca", "blueprint"))));
                    player.getInventory().setStack(1, new ItemStack(ModItems.BLUEPRINT_SCRAP, 10));
                    player.getInventory().setStack(2, new ItemStack(feeCoin, 16));
                    player.teleport(world, BASE.getX() + .5, BASE.getY(), BASE.getZ() + .5, 0, 0);
                    require(registry.getOwnedTown(player.getUuid()).isEmpty(), "Expected fresh owner");
                    specialistReload=server.reloadResources(server.getDataPackManager().getEnabledNames());
                    phase="specialist_resource_reload";
                    return;
                }
                if(phase.equals("specialist_resource_reload")){
                    if(!specialistReload.isDone())return;
                    specialistReload.join();
                    questContract.start(world,BASE.add(6,0,2));
                    phase="native_specialists";
                    return;
                }
                if (phase.equals("native_specialists")) {
                    if (questContract.isComplete()) advance("deny");
                    return;
                }
                if(phase.equals("busy_hamlet")){
                    if(busyHamlet.tick(player,shared)){
                        busyHamlet=null;
                        specialistTravel=new SpecialistClaimRestartFixture.UnloadedTravel();
                        specialistTravel.start(player);
                        advance("specialist_unloaded_travel");
                    }
                    return;
                }
                if(phase.equals("specialist_unloaded_travel")){
                    if(specialistTravel.tick(player)){
                        specialistTravel=null;
                        advance("owner_complete");
                    }
                    return;
                }
                if (!Files.exists(shared.resolve("ack-" + phase))) return;
                if (++acknowledged < 30) return;
                if (phase.equals("deny")) {
                    require(registry.getOwnedTown(player.getUuid()).isEmpty(), "Founding without crown must fail");
                    require(InventoryHelper.count(player.getInventory(), ModItems.BLUEPRINT_SCRAP) == 10, "Rejected founding charged scraps");
                    player.getInventory().setStack(3, new ItemStack(crown));
                    System.out.println("TOWN_CONNECTED_FOUND_DENIED_OK");
                    advance("found");
                    return;
                }
                var town = registry.getOwnedTown(player.getUuid()).orElseThrow(() -> new IllegalStateException("No founded town after " + phase));
                var data = TownSavedData.get(world, town.townId());
                if (phase.equals("found")) {
                    require(registry.isOwner(town.townId(), player), "Founder does not own town");
                    require(world.getBlockState(town.anchor()).isOf(Blocks.BELL), "Town bell missing");
                    require(InventoryHelper.count(player.getInventory(), crown) == 0, "Founding did not consume crown");
                    require(InventoryHelper.count(player.getInventory(), ModItems.BLUEPRINT_SCRAP) == 0, "Founding did not consume scraps");
                    require(data.getRegisteredBuildings().isEmpty(), "New town contains unexpected buildings");
                    SpecialistClaimRestartFixture.inviteOwner(player,town,data);
                    System.out.println("TOWN_CONNECTED_FOUNDED_OK " + town.townId());
                    System.out.println("TOWN_CONNECTED_MCA_LINK " + MCAIntegration.getLinkDebug(world, town.anchor(), 16));
                    var mcaTown = MCAIntegration.findNearestTown(world, town.anchor(), 16).orElseThrow();
                    require(registry.getTownByMcaId(mcaTown.townId()).map(t -> t.townId().equals(town.townId())).orElse(false),
                            "MCA bell candidate was not bound to the founded settlement");
                    System.out.println("TOWN_CONNECTED_MCA_BOUND_OK " + mcaTown.townId());
                    player.teleport(world, FARM.getX() + .5, FARM.getY(), FARM.getZ() + .5, 0, 0);
                    BlueprintSessionService.clear(player.getUuid());
                    advance("inspect");
                } else if (phase.equals("inspect")) {
                    var inspection = BlueprintSessionService.get(player);
                    require(inspection.inspectionPassed() && inspection.inspectionType().equals("farm"), "Real farm inspection did not pass");
                    require(!TownBuildingService.canAllocateInfrastructure(data, TownBuildingDefinition.get("farm")),
                            "Fresh settlement must not have free community capacity");
                    require(inspection.costLines().stream().anyMatch(line -> line.text().contains("Community infrastructure") && line.state() == -1),
                            "Registration preview must explain missing community infrastructure: " + inspection.costLines());
                    require(inspection.furnitureLines().stream().anyMatch(line -> line.text().contains("18/12") && line.state() == 1),
                            "Farm preview must expose actual connected crop count");
                    advance("blocked_register");
                } else if (phase.equals("blocked_register")) {
                    require(data.getRegisteredBuildings().isEmpty(), "Farm registered without community infrastructure");
                    require(InventoryHelper.count(player.getInventory(), feeCoin) == 16, "Blocked registration charged currency");
                    System.out.println("TOWN_CONNECTED_INFRASTRUCTURE_DENIED_OK");
                    player.teleport(world, CAMPFIRE.getX() + .5, CAMPFIRE.getY(), CAMPFIRE.getZ() - 1.5, 0, 25);
                    BlueprintSessionService.clear(player.getUuid());
                    advance("campfire_inspect");
                } else if (phase.equals("campfire_inspect")) {
                    var session = BlueprintSessionService.get(player);
                    require(session.inspectionPassed() && session.inspectionType().equals("campfire"),
                            "Campfire inspection failed: " + session.primaryDetected());
                    advance("campfire_register");
                } else if (phase.equals("campfire_register")) {
                    require(data.getRegisteredBuildings().size() == 1
                            && data.getRegisteredBuildings().get(0).type().equals("campfire"), "Campfire registration failed");
                    require(TownBuildingService.canAllocateInfrastructure(data, TownBuildingDefinition.get("farm")),
                            "Registered campfire did not unlock community capacity");
                    require(InventoryHelper.count(player.getInventory(), feeCoin) == 16 - campfirePrice(), "Campfire charged wrong currency");
                    System.out.println("TOWN_CONNECTED_CAMPFIRE_OK");
                    player.teleport(world, FARM.getX() + .5, FARM.getY(), FARM.getZ() + .5, 0, 0);
                    BlueprintSessionService.clear(player.getUuid());
                    advance("farm_inspect");
                } else if (phase.equals("farm_inspect")) {
                    require(BlueprintSessionService.get(player).inspectionPassed(), "Farm inspection after community failed");
                    require(BlueprintSessionService.get(player).costLines().stream().anyMatch(line ->
                            line.text().contains("Community infrastructure") && line.state() == 1),
                            "Registration preview must refresh after community capacity is provided");
                    advance("register");
                } else if (phase.equals("register")) {
                    var session = BlueprintSessionService.get(player);
                    require(data.getRegisteredBuildings().size() == 2,
                            "Farm registration failed: inspection=" + session.inspectionPassed() + " target=" + session.inspectionTarget()
                                    + " community=" + data.getInfrastructureAvailable(InfrastructureType.COMMUNITY));
                    var farm = data.getRegisteredBuildings().stream().filter(x -> x.type().equals("farm")).findFirst().orElseThrow();
                    require(farm.type().equals("farm") && farm.cropState() == 18, "Farm count incorrect " + farm);
                    int price = TownBuildingDefinition.get("farm").registrationCurrency();
                    require(InventoryHelper.count(player.getInventory(), feeCoin) == 16 - campfirePrice() - price, "Wrong registration currency");
                    System.out.println("TOWN_CONNECTED_REGISTER_OK " + farm.id());
                    player.teleport(world, FARM.getX() + 5.5, FARM.getY(), FARM.getZ() + 2.5, 0, 0);
                    BlueprintSessionService.clear(player.getUuid());
                    advance("duplicate_inspect");
                } else if (phase.equals("duplicate_inspect")) {
                    require(BlueprintSessionService.get(player).inspectionPassed(), "Duplicate candidate did not inspect");
                    advance("duplicate_register");
                } else if (phase.equals("duplicate_register")) {
                    require(data.getRegisteredBuildings().size() == 2, "Connected farm registered twice");
                    int price = TownBuildingDefinition.get("farm").registrationCurrency();
                    require(InventoryHelper.count(player.getInventory(), feeCoin) == 16 - campfirePrice() - price, "Duplicate registration consumed currency");
                    System.out.println("TOWN_CONNECTED_DUPLICATE_OK");
                    buildHouse(world);
                    player.teleport(world, HOUSE.getX() + 2.5, HOUSE.getY(), HOUSE.getZ() + 2.5, 0, 0);
                    BlueprintSessionService.clear(player.getUuid());
                    advance("residence_inspect");
                } else if (phase.equals("residence_inspect")) {
                    var session = BlueprintSessionService.get(player);
                    require(session.inspectionPassed() && session.inspectionType().equals("residence"),
                            "Residence inspection failed: " + session.primaryDetected());
                    BlockPos interior = HOUSE.add(2, 0, 2);
                    String nativeType = MCAIntegration.getBuildingTypeAt(world, interior).orElseThrow(
                            () -> new IllegalStateException("Native MCA failed to recognise air inside registered house"));
                    require(java.util.Set.of("house", "big_house", "building").contains(nativeType),
                            "Unexpected native house type: " + nativeType);
                    var nativeBounds = MCAIntegration.getBuildingBoundsAt(world, interior).orElseThrow();
                    require(nativeBounds.min().getX() <= interior.getX() && nativeBounds.max().getX() >= interior.getX()
                            && nativeBounds.min().getZ() <= interior.getZ() && nativeBounds.max().getZ() >= interior.getZ(),
                            "Native building bounds do not include air interior");
                    require(MCAIntegration.getBuildingTypeAt(world, HOUSE.add(2, 0, -3)).isEmpty(),
                            "Native house or grouped bell falsely matched outside");
                    System.out.println("TOWN_CONNECTED_NATIVE_HOUSE_OK " + nativeType);
                    advance("residence_register");
                } else if (phase.equals("residence_register")) {
                    require(data.getRegisteredBuildings().size() == 3, "Residence registration failed");
                    var home = data.getRegisteredBuildings().stream().filter(x -> x.type().equals("residence")).findFirst().orElseThrow();
                    var detected = TownBuildingService.describeDetectedStructure(world, home.anchor()).orElseThrow();
                    require(detected.enclosed() && detected.footprint().size() == 21,
                            "Wrong residence outline: " + detected.footprint().size() + " anchor=" + home.anchor());
                    require(data.getPopulationCapacity() >= 2, "Residence did not provide population capacity");
                    require(InventoryHelper.count(player.getInventory(), feeCoin) ==
                            16 - campfirePrice() - TownBuildingDefinition.get("farm").registrationCurrency()
                                    - TownBuildingDefinition.get("residence").registrationCurrency(), "Wrong residence currency");
                    System.out.println("TOWN_CONNECTED_RESIDENCE_OK " + home.id());
                    require(data.getBuildingFootprint(home.id()).size() == 21, "Residence geometry not persisted");
                    player.teleport(world, HOUSE.getX() + 6.5, HOUSE.getY(), HOUSE.getZ() + 2.5, 0, 0);
                    BlueprintSessionService.clear(player.getUuid());
                    advance("duplicate_home_inspect");
                } else if (phase.equals("duplicate_home_inspect")) {
                    require(BlueprintSessionService.get(player).inspectionPassed(), "Other room did not inspect");
                    advance("duplicate_home_register");
                } else if (phase.equals("duplicate_home_register")) {
                    require(data.getRegisteredBuildings().size() == 3, "Same house was registered twice");
                    require(InventoryHelper.count(player.getInventory(), feeCoin) ==
                            16 - campfirePrice() - TownBuildingDefinition.get("farm").registrationCurrency()
                                    - TownBuildingDefinition.get("residence").registrationCurrency(), "Duplicate residence charged currency");
                    System.out.println("TOWN_CONNECTED_DUPLICATE_HOME_OK");
                    advance("map");
                } else if (phase.equals("map")) {
                    foundedTownId = town.townId();
                    foundedName = data.getTownName();
                    foundedTax = data.getTaxRate();
                    foundedBuildings = data.getRegisteredBuildings().stream().map(RegisteredTownBuilding::id)
                            .collect(java.util.stream.Collectors.toSet());
                    System.out.println("TOWN_CONNECTED_SERVER_OK");
                    prepareStarterRequest(player, data);
                    advance("starter_shortage");
                } else if (phase.startsWith("starter_")) {
                    starterRequestPhase(player, data);
                } else if (phase.startsWith("recruit_")) {
                    recruitmentPhase(player, data);
                } else if (phase.equals("progression_recruit")) {
                    progression.finish(player,data);
                    progression=null;
                    prepareResearch(player,data);
                    advance("research_remote");
                } else if (phase.startsWith("research_")) {
                    researchPhase(player, data);
                } else if (phase.equals("furniture_screen")) {
                    System.out.println("TOWN_CONNECTED_FURNITURE_SCREEN_OK");
                    FurnitureFixture.verifyUpgrade(player,data);
                    RepairFixture.verify(player,data,BASE.add(0,8,-8),feeCoin);
                    ScholarFixture.verify(player,data,BASE.add(0,8,-8),feeCoin);
                    TownLootFixture.verify(player,BASE.add(0,8,-8));
                    questContract.requireComplete();
                    specialistSmith=new SpecialistClaimRestartFixture.SmithRegistration(player,data,BASE);
                    specialistSmith.start();
                    advance("specialist_invite_ui");
                }else if(phase.equals("specialist_invite_ui")){
                    specialistSmith.afterInvite();
                    advance("specialist_register_ui");
                }else if(phase.equals("specialist_register_ui")){
                    specialistSmith.afterRegistration();
                    advance("specialist_repair_ui");
                }else if(phase.equals("specialist_repair_ui")){
                    specialistSmith.afterRepair();
                    specialistSmith=null;
                    foundedBuildings=data.getRegisteredBuildings().stream().map(RegisteredTownBuilding::id)
                            .collect(java.util.stream.Collectors.toSet());
                    Files.write(shared.resolve("visitor-expected-buildings"),foundedBuildings.stream()
                            .map(java.util.UUID::toString).sorted().toList());
                    busyHamlet=new BusyHamletProfileFixture(player,data,town);
                    busyHamlet.start(player,shared);
                    advance("busy_hamlet");
                }
            } catch (Exception e) {
                throw new IllegalStateException("Connected Towns probe failed at " + phase, e);
            }
        });
    }

    private void visitorPhase(ServerPlayerEntity visitor) throws Exception {
        if (++age > 900) throw new IllegalStateException("Visitor phase timed out");
        var world = visitor.getServerWorld();
        var registry = PlayerTownRegistry.get(world);
        var town = registry.getTownById(foundedTownId).orElseThrow(() -> new IllegalStateException("Visitor removed town"));
        var data = TownSavedData.get(world, foundedTownId);
        if (phase.equals("visitor_research")) {
            if (!Files.exists(shared.resolve("ack-" + phase)) || ++acknowledged < 30) return;
            require(!data.isBuildingUnlocked("inn") && com.example.mcatowns.town.TownTokenService.count(visitor.getInventory(), data) == researchTokens,
                    "Visitor unlocked or charged owner research");
            require(InventoryHelper.count(visitor.getInventory(), feeCoin) == 16
                    && InventoryHelper.count(visitor.getInventory(), ModItems.BLUEPRINT_SCRAP) == 10,
                    "Unauthorized research consumed visitor materials");
            require(data.unregisterBuilding(researchOffice.anchor())
                    && data.unregisterBuilding(researchStorehouse.anchor()), "Remove temporary research fixtures");
            data.removeResident(architect.getUuid());
            architect.discard();
            TownBuildingService.refreshDerivedValues(data);
            System.out.println("TOWN_CONNECTED_RESEARCH_VISITOR_OK");
            startNaturalUa(visitor);
            return;
        }
        if (phase.startsWith("visitor_ua_")) {
            naturalUaPhase(visitor);
            return;
        }
        if (phase.equals("owner_complete")) {
            visitor.changeGameMode(GameMode.SURVIVAL);
            SpecialistClaimRestartFixture.rejectVisitor(visitor);
            require(!visitor.hasPermissionLevel(2) && !registry.isOwner(foundedTownId, visitor), "Visitor must not be privileged");
            visitor.getInventory().clear();
            visitor.getInventory().selectedSlot = 0;
            visitor.getInventory().setStack(0, new ItemStack(Registries.ITEM.get(new Identifier("mca", "blueprint"))));
            visitor.getInventory().setStack(1, new ItemStack(feeCoin, 16));
            visitor.getInventory().setStack(2, new ItemStack(crown));
            visitor.getInventory().setStack(3, new ItemStack(ModItems.BLUEPRINT_SCRAP, 10));
            visitor.teleport(world, BASE.getX() + .5, BASE.getY(), BASE.getZ() + .5, 0, 0);
            BlueprintSessionService.clear(visitor.getUuid());
            advance("visitor_map");
            return;
        }
        if (!Files.exists(shared.resolve("ack-" + phase))) return;
        if (++acknowledged < 30) return;
        require(registry.getOwnedTown(visitor.getUuid()).isEmpty(), "Visitor founded another town inside an existing town");
        require(data.getTownName().equals(foundedName) && data.getTaxRate() == foundedTax, "Visitor changed town name or tax");
        require(data.getRegisteredBuildings().stream().map(RegisteredTownBuilding::id)
                .collect(java.util.stream.Collectors.toSet()).equals(foundedBuildings), "Visitor changed town buildings");
        require(InventoryHelper.count(visitor.getInventory(), feeCoin) == 16
                && InventoryHelper.count(visitor.getInventory(), crown) == 1
                && InventoryHelper.count(visitor.getInventory(), ModItems.BLUEPRINT_SCRAP) == 10, "Rejected visitor action charged currency");
        require(!BlueprintSessionService.get(visitor).inspectionPassed(), "Unauthorized inspection succeeded");
        switch (phase) {
            case "visitor_map" -> advance("visitor_found");
            case "visitor_found" -> advance("visitor_rename");
            case "visitor_rename" -> advance("visitor_tax");
            case "visitor_tax" -> advance("visitor_remove_town");
            case "visitor_remove_town" -> {
                visitor.teleport(world, FARM.getX() + .5, FARM.getY(), FARM.getZ() + .5, 0, 0);
                advance("visitor_inspect");
            }
            case "visitor_inspect" -> advance("visitor_register");
            case "visitor_register" -> advance("visitor_remove_building");
            case "visitor_remove_building" -> {
                System.out.println("TOWN_CONNECTED_VISITOR_OK");
                require(data.registerBuilding(researchOffice.withStatus(BuildingStatus.UNDERSTAFFED))
                        && data.registerBuilding(researchStorehouse), "Restore research fixtures for visitor rejection");
                visitor.getInventory().setStack(4, com.example.mcatowns.town.TownTokenService.create(data, ModItems.TOWN_TOKEN, 20));
                researchTokens = com.example.mcatowns.town.TownTokenService.count(visitor.getInventory(), data);
                require(!data.isBuildingUnlocked("inn") && researchTokens >= 5
                        && data.getInfrastructureProvided(InfrastructureType.LOGISTICS) >= 2
                        && data.getInfrastructureProvided(InfrastructureType.COMMUNITY) >= 4,
                        "Visitor research fixture lacks prerequisite resources");
                require(architect.isAlive() && data.getSpecialists().containsKey(architect.getUuid()),
                        "Visitor research requires real employed architect");
                visitor.teleport(world, BASE.getX() + .5, BASE.getY(), BASE.getZ() + .5, 0, 0);
                require(visitor.squaredDistanceTo(architect) <= 36, "Visitor must be close to architect");
                advance("visitor_research");
            }
            default -> throw new IllegalStateException("Unexpected visitor phase " + phase);
        }
    }

    private com.example.mcatowns.town.TownRequest starterRequest;
    private int starterProsperity;
    private int starterCoins;
    private Item starterItem;
    private int starterAmount;

    private void prepareStarterRequest(ServerPlayerEntity player, TownSavedData data) throws Exception {
        require(!data.hasBuilding("storehouse") && data.getPendingTownTokens() == 0, "Starter must predate storehouse");
        var town = PlayerTownRegistry.get(player.getServerWorld()).getOwnedTown(player.getUuid()).orElseThrow();
        com.example.mcatowns.town.TownRequestService.ensureStarterRequest(player.getServerWorld(), town, data);
        starterRequest = data.getActiveRequest();
        require(starterRequest != null && starterRequest.requirements().size() == 1, "Starter request absent");
        var cost = starterRequest.requirements().entrySet().iterator().next();
        starterItem = Registries.ITEM.get(new Identifier(cost.getKey()));
        starterAmount = cost.getValue();
        starterProsperity = data.getProsperity();
        starterCoins = InventoryHelper.count(player.getInventory(), feeCoin);
        require(starterRequest.bevelReward() > 0, "Starter should offer native currency");
        InventoryHelper.remove(player.getInventory(), starterItem, InventoryHelper.count(player.getInventory(), starterItem));
        player.getInventory().setStack(5, new ItemStack(starterItem, starterAmount - 1));
        var bell = town.anchor();
        player.teleport(player.getServerWorld(), bell.getX() + .5, bell.getY(), bell.getZ() + 1.5, 0, 0);
        Files.writeString(shared.resolve("starter-request"), starterRequest.name() + "\n" + starterRequest.dueDay());
    }

    private void starterRequestPhase(ServerPlayerEntity player, TownSavedData data) throws Exception {
        switch (phase) {
            case "starter_shortage" -> {
                require(data.getActiveRequest() == starterRequest
                        && InventoryHelper.count(player.getInventory(), starterItem) == starterAmount - 1
                        && com.example.mcatowns.town.TownTokenService.count(player.getInventory(), data) == 0
                        && InventoryHelper.count(player.getInventory(), feeCoin) == starterCoins
                        && data.getPendingBevelRewards() == 0,
                        "Shortage changed starter request or awarded tokens/coins");
                player.getInventory().setStack(5, new ItemStack(starterItem, starterAmount));
                advance("starter_submit");
            }
            case "starter_submit" -> {
                require(data.getActiveRequest() == null && data.getPendingTownTokens() == 0
                        && InventoryHelper.count(player.getInventory(), starterItem) == 0
                        && com.example.mcatowns.town.TownTokenService.count(player.getInventory(), data) == starterRequest.tokenReward()
                        && data.getProsperity() == Math.min(data.getTownRank().maxProsperity(), starterProsperity + starterRequest.prosperityReward())
                        && InventoryHelper.count(player.getInventory(), feeCoin) == starterCoins + starterRequest.bevelReward()
                        && data.getPendingBevelRewards() == 0,
                        "Starter hand-in did not consume supplies and issue exact reward");
                player.getInventory().setStack(5, new ItemStack(starterItem, starterAmount));
                advance("starter_repeat");
            }
            case "starter_repeat" -> {
                require(InventoryHelper.count(player.getInventory(), starterItem) == starterAmount
                        && com.example.mcatowns.town.TownTokenService.count(player.getInventory(), data) == starterRequest.tokenReward()
                        && InventoryHelper.count(player.getInventory(), feeCoin) == starterCoins + starterRequest.bevelReward(),
                        "Repeated stale request charged materials or minted tokens/coins");
                require(com.example.mcatowns.town.TownTokenService.spend(player.getInventory(), data, starterRequest.tokenReward()), "Fixture token cleanup");
                var foreign = TownSavedData.create();
                var foreignStack = com.example.mcatowns.town.TownTokenService.create(foreign, ModItems.TOWN_TOKEN, 64);
                player.getInventory().setStack(5, foreignStack);
                require(!com.example.mcatowns.town.TownTokenService.spend(player.getInventory(), data, 1) && foreignStack.getCount() == 64,
                        "Wrong-town tokens spent");
                player.getInventory().setStack(5, ItemStack.EMPTY);
                InventoryHelper.remove(player.getInventory(), feeCoin, InventoryHelper.count(player.getInventory(), feeCoin));
                System.out.println("TOWN_CONNECTED_STARTER_TOKENS_OK");
                verifyRequestOverflow(player,data);
                BountifulRedemptionFixture.verify(player, data, BASE.add(5, 0, 3), feeCoin);
                prepareRecruitment(player, data);
                advance("recruit_blocked");
            }
            default -> throw new IllegalStateException("Unexpected starter phase " + phase);
        }
    }

    private void verifyRequestOverflow(ServerPlayerEntity player,TownSavedData data) {
        var inventory=player.getInventory();
        var original=new java.util.ArrayList<ItemStack>();
        for(int i=0;i<inventory.size();i++)original.add(inventory.getStack(i).copy());
        long nextDay=data.getNextRequestDay();
        long day=player.getServerWorld().getTimeOfDay()/24000;
        var bell=PlayerTownRegistry.get(player.getServerWorld()).getOwnedTown(player.getUuid()).orElseThrow().anchor();
        var request=new com.example.mcatowns.town.TownRequest("ci_payment","Payment overflow",
                com.example.mcatowns.town.TownRequest.Type.ROUTINE,
                java.util.Map.of("minecraft:oak_log",2,"oak_log",3),day+1,0,2,1);
        try {
            require(data.getPendingTownTokens()==0&&data.getPendingBevelRewards()==0,"Unexpected pending rewards");
            inventory.clear();
            for(int i=0;i<inventory.main.size();i++)inventory.setStack(i,new ItemStack(Items.COBBLESTONE,64));
            inventory.setStack(5,new ItemStack(Items.OAK_LOG,4));
            data.setActiveRequest(request);
            var preview = com.example.mcatowns.town.TownRequestService.requirementLines(player,data);
            require(preview.size()==1 && preview.get(0).contains("4 / 5") && !com.example.mcatowns.town.TownRequestService.materialsReady(preview),
                    "Aliased request materials preview disagrees with transaction: "+preview);
            com.example.mcatowns.town.TownRequestService.submit(player,bell,request.name(),request.dueDay());
            require(data.getActiveRequest()==request&&inventory.getStack(5).getCount()==4,
                    "Aliased material requirements allowed partial payment");
            inventory.setStack(5,new ItemStack(Items.OAK_LOG,6));
            require(com.example.mcatowns.town.TownRequestService.materialsReady(com.example.mcatowns.town.TownRequestService.requirementLines(player,data)),
                    "Aggregate request cost should now be ready");
            var storagePreview = com.example.mcatowns.town.TownRequestService.requirementLines(player.getServerWorld(),data);
            require(storagePreview.size()==1 && storagePreview.get(0).contains("storage unavailable"),
                    "Unavailable storehouse reported fictional stock: "+storagePreview);
            com.example.mcatowns.town.TownRequestService.submit(player,bell,request.name(),request.dueDay());
            require(data.getActiveRequest()==null&&inventory.getStack(5).getCount()==1
                    &&data.getPendingTownTokens()==2&&data.getPendingBevelRewards()==1,"Full inventory lost request rewards");
            var reopened=TownSavedData.fromNbt(data.snapshotNbt());
            require(reopened.getPendingTownTokens()==2&&reopened.getPendingBevelRewards()==1
                    &&reopened.getActiveRequest()==null,"Pending rewards or cleared request lost on save");
            com.example.mcatowns.town.TownRequestService.submit(player,bell,request.name(),request.dueDay());
            require(inventory.getStack(5).getCount()==1&&data.getPendingTownTokens()==2,"Stale request changed payment");
            inventory.setStack(6,ItemStack.EMPTY);
            inventory.setStack(7,ItemStack.EMPTY);
            com.example.mcatowns.town.TownTokenService.claimPending(player,data);
            com.example.mcatowns.town.TownTokenService.claimPending(player,data);
            require(data.getPendingTownTokens()==0&&data.getPendingBevelRewards()==0
                    &&com.example.mcatowns.town.TownTokenService.count(inventory,data)==2
                    &&InventoryHelper.count(inventory,feeCoin)==1,"Reward retry was not exactly once");
            System.out.println("TOWN_CONNECTED_REQUEST_OVERFLOW_OK");
        } finally {
            data.clearRequest(nextDay);
            for(int i=0;i<original.size();i++)inventory.setStack(i,original.get(i));
        }
    }

    private void prepareRecruitment(ServerPlayerEntity player, TownSavedData data) throws Exception {
        var world = player.getServerWorld();
        var config = com.example.mcatowns.config.MCATownsConfig.get();
        previousFriendship = config.residentFriendshipHearts;
        previousSpecialistChance = config.specialistChancePercent;
        config.residentFriendshipHearts = 0; // isolate housing/payment, not friendship progression
        config.specialistChancePercent = 0;
        recruitmentCost = config.residentRecruitmentCost;
        recruitResidence = data.getRegisteredBuildings().stream().filter(b -> b.type().equals("residence")).findFirst().orElseThrow();
        require(data.replaceBuilding(recruitResidence.withStatus(BuildingStatus.NEEDS_INSPECTION)), "Block recruitment residence");
        var entity = Registries.ENTITY_TYPE.get(new Identifier("mca", "male_villager")).create(world);
        require(entity instanceof net.minecraft.entity.passive.VillagerEntity, "Missing real MCA recruit");
        recruit = (net.minecraft.entity.passive.VillagerEntity) entity;
        recruit.setBreedingAge(0);
        recruit.setAiDisabled(true);
        recruit.setInvulnerable(true);
        recruit.setPersistent();
        recruit.refreshPositionAndAngles(BASE.getX() + 2.5, BASE.getY(), BASE.getZ() + 2.5, 0, 0);
        require(world.spawnEntity(recruit) && MCAIntegration.supportsRecruitment(recruit), "MCA recruit lacks residency support");
        player.teleport(world, BASE.getX() + .5, BASE.getY(), BASE.getZ() + .5, 0, 0);
        player.getInventory().setStack(2, new ItemStack(feeCoin, recruitmentCost));
        Files.writeString(shared.resolve("recruit-npc"), recruit.getUuid().toString());
    }

    private void recruitmentPhase(ServerPlayerEntity player, TownSavedData data) throws Exception {
        var world = player.getServerWorld();
        var id = recruit.getUuid();
        var homeMemory = net.minecraft.entity.ai.brain.MemoryModuleType.HOME;
        var bed = HOUSE.add(1, 0, 2);
        switch (phase) {
            case "recruit_blocked" -> {
                require(!data.getResidents().contains(id)
                        && InventoryHelper.count(player.getInventory(), feeCoin) == recruitmentCost
                        && recruit.getBrain().getOptionalMemory(homeMemory).isEmpty(),
                        "Blocked residence allowed recruitment or consumed currency");
                require(data.replaceBuilding(recruitResidence), "Restore registered residence");
                require(MCAIntegration.hasAvailableHome(world, bed), "Registered bed is not available as native POI");
                advance("recruit_buy");
            }
            case "recruit_buy" -> {
                require(data.getResidents().contains(id) && !data.getSpecialists().containsKey(id)
                        && InventoryHelper.count(player.getInventory(), feeCoin) == 0,
                        "Real resident recruitment did not commit once");
                var home = recruit.getBrain().getOptionalMemory(homeMemory).orElseThrow();
                require(home.getDimension().equals(world.getRegistryKey()) && home.getPos().equals(bed)
                        && !MCAIntegration.hasAvailableHome(world, bed),
                        "Recruitment did not reserve exact registered bed");
                player.teleport(world, recruit.getX(), recruit.getY(), recruit.getZ(), 0, 0);
                player.getInventory().setStack(2, new ItemStack(feeCoin, recruitmentCost));
                advance("recruit_repeat");
            }
            case "recruit_repeat" -> {
                require(data.getResidents().contains(id) && data.getResidents().size() == 1
                        && InventoryHelper.count(player.getInventory(), feeCoin) == recruitmentCost,
                        "Duplicate recruitment charged or duplicated resident");
                // Remove fixture-only resident and return its native bed ticket before the research test.
                recruit.releaseTicketFor(homeMemory);
                recruit.getBrain().forget(homeMemory);
                data.removeResident(id);
                recruit.discard();
                var config = com.example.mcatowns.config.MCATownsConfig.get();
                config.residentFriendshipHearts = previousFriendship;
                config.specialistChancePercent = previousSpecialistChance;
                System.out.println("TOWN_CONNECTED_RECRUITMENT_OK");
                progression=new ProgressionFixture(BASE);
                progression.prepare(player,data,feeCoin);
                advance("progression_recruit");
            }
            default -> throw new IllegalStateException("Unexpected recruitment phase " + phase);
        }
    }

    private void prepareResearch(ServerPlayerEntity player, TownSavedData data) throws Exception {
        var world = player.getServerWorld();
        var config = com.example.mcatowns.config.MCATownsConfig.get();
        require("numismatics:bevel".equals(config.currencyItemId), "Research fixture expects Numismatics currency");
        previousEssenceItem = config.greatEssenceItemId;
        // Deliberately overlap costs to exercise the combined payment check.
        config.greatEssenceItemId = "numismatics:bevel";
        var officePos = BASE.add(2, 0, 4);
        var storePos = BASE.add(4, 0, 4);
        researchOffice = new RegisteredTownBuilding(java.util.UUID.randomUUID(), "civic_office", 1,
                officePos, officePos, officePos, BuildingStatus.UNDERSTAFFED, 0, java.util.List.of(), 0, 0);
        researchStorehouse = new RegisteredTownBuilding(java.util.UUID.randomUUID(), "storehouse", 1,
                storePos, storePos, storePos, BuildingStatus.UNDERSTAFFED, 0, java.util.List.of(), 0, 0);
        require(data.registerBuilding(researchOffice) && data.registerBuilding(researchStorehouse),
                "Register temporary research workplaces");
        var type = Registries.ENTITY_TYPE.get(new Identifier("mca", "male_villager"));
        var entity = type.create(world);
        require(entity instanceof net.minecraft.entity.passive.VillagerEntity, "Installed MCA villager missing");
        architect = (net.minecraft.entity.passive.VillagerEntity) entity;
        architect.setBreedingAge(0);
        architect.setAiDisabled(true);
        architect.setInvulnerable(true);
        architect.setPersistent();
        architect.refreshPositionAndAngles(BASE.getX() + 12.5, BASE.getY(), BASE.getZ() + .5, 0, 0);
        require(world.spawnEntity(architect), "Spawn real MCA architect");
        require(data.addSpecialist(architect.getUuid(), "architect"), "Seed saved architect employment");
        // Employment is seeded; this fixture tests service packets, not recruitment/home assignment.
        Files.writeString(shared.resolve("research-npc"), architect.getUuid().toString());
        player.teleport(world, BASE.getX() + .5, BASE.getY(), BASE.getZ() + .5, 0, 0);
        player.getInventory().setStack(1, new ItemStack(ModItems.BLUEPRINT_SCRAP, 3));
        player.getInventory().setStack(2, new ItemStack(feeCoin, 11));
        data.addTownTokens(20);
        com.example.mcatowns.town.TownTokenService.claimPending(player, data);
        require(data.getPendingTownTokens() == 0, "Token reward not delivered");
        researchTokens = com.example.mcatowns.town.TownTokenService.count(player.getInventory(), data);
        require(researchTokens == 20, "Expected exact bound token reward");
        require(player.squaredDistanceTo(architect) > 36 && !data.isBuildingUnlocked("park"),
                "Remote research fixture is not actually remote/locked");
    }

    private void assertResearchUnchanged(ServerPlayerEntity player, TownSavedData data, int emeralds) {
        require(!data.isBuildingUnlocked("park") && com.example.mcatowns.town.TownTokenService.count(player.getInventory(), data) == researchTokens
                && InventoryHelper.count(player.getInventory(), ModItems.BLUEPRINT_SCRAP) == 3
                && InventoryHelper.count(player.getInventory(), feeCoin) == emeralds,
                "Rejected research changed unlock or payment at " + phase);
    }

    private void researchPhase(ServerPlayerEntity player, TownSavedData data) throws Exception {
        var world = player.getServerWorld();
        switch (phase) {
            case "research_remote" -> {
                assertResearchUnchanged(player, data, 11);
                architect.refreshPositionAndAngles(BASE.getX() + 2.5, BASE.getY(), BASE.getZ() + .5, 0, 0);
                require(player.squaredDistanceTo(architect) <= 36, "Architect not in interaction range");
                data.replaceBuilding(researchOffice.withStatus(BuildingStatus.NEEDS_INSPECTION));
                advance("research_blocked");
            }
            case "research_blocked" -> {
                assertResearchUnchanged(player, data, 11);
                data.replaceBuilding(researchOffice.withStatus(BuildingStatus.UNDERSTAFFED));
                player.getInventory().setStack(2, new ItemStack(feeCoin, 10));
                advance("research_cost");
            }
            case "research_cost" -> {
                assertResearchUnchanged(player, data, 10);
                player.getInventory().setStack(2, new ItemStack(feeCoin, 11));
                var config=com.example.mcatowns.config.MCATownsConfig.get();
                config.greatEssenceItemId="mcatowns:ci_missing_essence";
                TownResearchService.research(player,architect.getUuid(),"park");
                assertResearchUnchanged(player,data,11);
                config.greatEssenceItemId="numismatics:bevel";
                advance("research_buy");
            }
            case "research_buy" -> {
                require(data.isBuildingUnlocked("park") && com.example.mcatowns.town.TownTokenService.count(player.getInventory(), data) == researchTokens - 3
                        && InventoryHelper.count(player.getInventory(), ModItems.BLUEPRINT_SCRAP) == 0
                        && InventoryHelper.count(player.getInventory(), feeCoin) == 0,
                        "Research did not unlock or charge exact combined price");
                advance("research_repeat");
            }
            case "research_repeat" -> {
                require(data.isBuildingUnlocked("park") && com.example.mcatowns.town.TownTokenService.count(player.getInventory(), data) == researchTokens - 3
                        && InventoryHelper.count(player.getInventory(), ModItems.BLUEPRINT_SCRAP) == 0
                        && InventoryHelper.count(player.getInventory(), feeCoin) == 0,
                        "Repeat research charged or changed unlock");
                com.example.mcatowns.config.MCATownsConfig.get().greatEssenceItemId = previousEssenceItem;
                require(data.unregisterBuilding(researchOffice.anchor())
                        && data.unregisterBuilding(researchStorehouse.anchor()), "Remove temporary workplaces before visitor map");
                TownBuildingService.refreshDerivedValues(data);
                System.out.println("TOWN_CONNECTED_RESEARCH_OWNER_OK");
                FurnitureFixture.verify(player,data,BASE.add(0,4,4));
                advance("furniture_screen");
            }
            default -> throw new IllegalStateException("Unexpected research phase " + phase);
        }
    }

    private void startNaturalUa(ServerPlayerEntity visitor) throws Exception {
        var world = visitor.getServerWorld();
        require(com.example.mcatowns.integration.UnloadedActivityCompat.isChunkSimulationEnabled(),
                "Natural UA probe requires enabled installed chunk simulation");
        uaPreviousRandomTicks = world.getGameRules().getInt(GameRules.RANDOM_TICK_SPEED);
        world.getGameRules().get(GameRules.RANDOM_TICK_SPEED).set(3, world.getServer());
        visitor.changeGameMode(GameMode.CREATIVE);
        visitor.getAbilities().flying = true;
        visitor.sendAbilitiesUpdate();
        visitor.teleport(world, UA_FARM.getX() + .5, UA_FARM.getY() + 2, UA_FARM.getZ() + .5, 0, 0);
        advance("visitor_ua_seed");
    }

    /** Exercise installed UA's own chunk ticking path, without calling TimeMachine or changing world time. */
    private void naturalUaPhase(ServerPlayerEntity visitor) throws Exception {
        var world = visitor.getServerWorld();
        var chunk = new net.minecraft.util.math.ChunkPos(UA_FARM);
        if (phase.equals("visitor_ua_seed")) {
            if (!world.isChunkLoaded(UA_FARM) || age < 80) return;
            var data = TownSavedData.get(world, UA_TOWN);
            require(data.getRegisteredBuildings().isEmpty(), "Natural UA fixture must be fresh");
            var worker = java.util.UUID.randomUUID();
            data.setProgressionCapacities(4, 0);
            require(data.addResident(worker), "Register natural UA worker");
            var tiles = new java.util.ArrayList<BlockPos>();
            for (int x = 0; x < 6; x++) for (int z = 0; z < 3; z++) {
                BlockPos soil = UA_FARM.add(x, 0, z);
                world.setBlockState(soil.down(), Blocks.DIRT.getDefaultState());
                world.setBlockState(soil, Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7));
                world.setBlockState(soil.up(), Blocks.WHEAT.getDefaultState());
                tiles.add(soil);
            }
            world.setBlockState(UA_FARM.add(2, -1, -1), Blocks.DIRT.getDefaultState());
            world.setBlockState(UA_FARM.add(2, 0, -1), Blocks.WATER.getDefaultState());
            require(data.registerBuilding(new RegisteredTownBuilding(UA_FARM_ID, "farm", 1, UA_FARM,
                    UA_FARM, UA_FARM.add(5, 1, 2), BuildingStatus.ACTIVE, 50, java.util.List.of(worker), 0, 18)),
                    "Register natural UA field");
            data.setBuildingFootprint(UA_FARM_ID, tiles);
            com.example.mcatowns.integration.FarmWeedMaintenanceService.refreshTown(world,
                    new TownContext(UA_TOWN, UA_FARM, UA_FARM, "player_created", false), data);
            require(com.example.mcatowns.integration.FarmWeedMaintenanceService.staffedFarmsForChunk(world, chunk)
                    .stream().anyMatch(area -> area.containsSoil(UA_FARM)), "Missing natural UA staffed cache");
            if (Boolean.getBoolean("town.test.pairedCozy")) {
                require(com.example.mcatowns.integration.FarmWeedMaintenanceService.usesPhysicalCozyWeeding(),
                        "Paired Cozy must negotiate native weed ownership");
                world.setBlockState(COZY_SOIL.down(), Blocks.DIRT.getDefaultState());
                world.setBlockState(COZY_SOIL, Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7));
                world.setBlockState(COZY_SOIL.up(), Blocks.WHEAT.getDefaultState());
                world.setBlockState(COZY_SOIL.north().down(), Blocks.DIRT.getDefaultState());
                world.setBlockState(COZY_SOIL.north(), Blocks.WATER.getDefaultState());
            }
            // Remain in the field for ordinary simulation ticks before departing.
            advance("visitor_ua_depart");
        } else if (phase.equals("visitor_ua_depart")) {
            if (age < 100) return;
            require(world.isChunkLoaded(UA_FARM), "Farm unloaded while player present");
            if (Boolean.getBoolean("town.test.pairedCozy")) prepareCozyHistory(world);
            com.example.mcatowns.integration.UnloadedActivityCompat.watchNaturalProbeChunk(chunk);
            visitor.teleport(world, BASE.getX() + .5, BASE.getY() + 2, BASE.getZ() + .5, 0, 0);
            advance("visitor_ua_away");
        } else if (phase.equals("visitor_ua_away")) {
            if (world.isChunkLoaded(UA_FARM)) {
                require(uaUnloadedAt < 0, "Farm unexpectedly reloaded while player away");
                return;
            }
            if (uaUnloadedAt < 0) {
                uaUnloadedAt = world.getTime();
                System.out.println("TOWN_UA_NATURAL_UNLOADED " + chunk);
            }
            require(com.example.mcatowns.integration.UnloadedActivityCompat.naturalProbeCallbacks() == 0,
                    "UA callback occurred for unloaded farm before player returned");
            if (world.getTime() - uaUnloadedAt < 600) return;
            var data = TownSavedData.get(world, UA_TOWN);
            var farm = data.getRegisteredBuildings().get(0);
            require(TownBuildingService.mapFootprint(world, data, farm).size() == 18 && !world.isChunkLoaded(UA_FARM),
                    "Offline footprint lookup loaded or lost natural UA field");
            visitor.teleport(world, UA_FARM.getX() + .5, UA_FARM.getY() + 2, UA_FARM.getZ() + .5, 0, 0);
            advance("visitor_ua_return");
        } else if (phase.equals("visitor_ua_return")) {
            if (!world.isChunkLoaded(UA_FARM)) return;
            long calls = com.example.mcatowns.integration.UnloadedActivityCompat.naturalProbeCallbacks();
            if (calls == 0) return;
            require(calls == 1, "Historical UA callback repeated for returned farm: " + calls);
            if (uaCaughtUpAt < 0) uaCaughtUpAt = world.getTime();
            if (world.getTime() - uaCaughtUpAt < 60) return;
            long elapsed = com.example.mcatowns.integration.UnloadedActivityCompat.naturalProbeElapsed();
            long attempts = com.example.mcatowns.integration.UnloadedActivityCompat.naturalProbeAttempts();
            require(elapsed >= 600 && attempts > 0 && attempts <= 256,
                    "Natural UA elapsed/bounded work wrong: " + elapsed + " / " + attempts);
            var data = TownSavedData.get(world, UA_TOWN);
            require(data.getBuildingFootprint(UA_FARM_ID).size() == 18
                    && com.example.mcatowns.integration.FarmWeedMaintenanceService.staffedFarmsForChunk(world, chunk)
                    .stream().anyMatch(area -> area.containsSoil(UA_FARM) && !area.containsSoil(UA_FARM.south(3))),
                    "Natural reload lost exact staffed footprint");
            if (Boolean.getBoolean("town.test.pairedCozy")) verifyCozyHistory(world, elapsed);
            System.out.println("TOWN_UA_NATURAL_RETURN_OK callbacks=" + calls + " elapsed=" + elapsed + " attempts=" + attempts);
            world.getGameRules().get(GameRules.RANDOM_TICK_SPEED).set(uaPreviousRandomTicks, world.getServer());
            com.example.mcatowns.integration.FarmWeedMaintenanceService.removeTown(world, UA_TOWN);
            verifyNativeVillageFarmBootstrap(world);
            FarmCacheProfileFixture.verify(world);
            advance("complete");
        } else throw new IllegalStateException("Unexpected natural UA phase " + phase);
    }

    /** Verify first farm query before any periodic cache refresh. */
    private static void verifyNativeVillageFarmBootstrap(net.minecraft.server.world.ServerWorld world) {
        var worker = java.util.UUID.randomUUID();
        var nativeTown = NativeVillageFarmFixture.create(world, UA_FARM, java.util.UUID.randomUUID(), worker);
        com.example.mcatowns.integration.FarmWeedMaintenanceService.clearWorld(world);
        NativeVillageFarmFixture.verifyScope(world, UA_FARM, worker);
        System.out.println("TOWN_NATIVE_VILLAGE_FARM_BOOTSTRAP_OK " + nativeTown.townId());
    }

    // Test-only reflection against the pinned, previously verified Cozy revision.
    // Its existing odds observer sees the real UA invocation; we never invoke the simulator.
    private static java.lang.reflect.Method cozyMethod(Class<?> type, String name, Class<?>... args)
            throws ReflectiveOperationException {
        var method = type.getDeclaredMethod(name, args);
        method.setAccessible(true);
        return method;
    }

    @SuppressWarnings("unchecked")
    private void prepareCozyHistory(net.minecraft.server.world.ServerWorld world) throws Exception {
        require(world.getBlockState(COZY_SOIL).isOf(Blocks.FARMLAND)
                && world.getBlockState(COZY_SOIL.up()).isOf(Blocks.WHEAT), "Cozy test crop missing");
        // Reset only this disposable crop to avoid random maturity before the historical simulation.
        world.setBlockState(COZY_SOIL.up(), Blocks.WHEAT.getDefaultState());
        var type = Class.forName("dev.adadv.cozy.farming.SoilCare");
        cozyCare = cozyMethod(type, "get", net.minecraft.server.world.ServerWorld.class).invoke(null, world);
        long now = world.getTime();
        cozyExpiry = now + 300;
        var water = cozyMethod(type, "water", BlockPos.class, long.class, boolean.class);
        for (int i = 0; i < 5; i++) water.invoke(cozyCare, COZY_SOIL, cozyExpiry - 1200L, true);
        cozyMethod(type, "fertilize", BlockPos.class, long.class).invoke(cozyCare, COZY_SOIL, cozyExpiry - 24000L);
        require(cozyLevel("irrigation", now) == 5 && cozyLevel("fertilizer", now) == 1,
                "Could not prime Cozy history");
        cozyObserverField = Class.forName("dev.adadv.cozy.farming.FarmingCatchUp").getDeclaredField("PROBE");
        cozyObserverField.setAccessible(true);
        ((ThreadLocal<java.util.function.DoubleConsumer>) cozyObserverField.get(null))
                .set(cozyObservedOdds::add);
    }

    private int cozyLevel(String name, long now) throws Exception {
        return (Integer) cozyMethod(cozyCare.getClass(), name, BlockPos.class, long.class)
                .invoke(cozyCare, COZY_SOIL, now);
    }

    @SuppressWarnings("unchecked")
    private void verifyCozyHistory(net.minecraft.server.world.ServerWorld world, long elapsed) throws Exception {
        ((ThreadLocal<java.util.function.DoubleConsumer>) cozyObserverField.get(null)).remove();
        require(cozyLevel("irrigation", world.getTime()) == 4 && cozyLevel("fertilizer", world.getTime()) == 0,
                "Cozy did not retain elapsed irrigation and fertiliser decay");
        require(cozyObservedOdds.size() == 1, "Expected one native historical crop odds sample: " + cozyObservedOdds);
        double odds = cozyObservedOdds.get(0);
        // Single hydrated wheat has base factor four: both pre-decay bonuses give 1/6,
        // while post-decay gives 1/7. Compare weighted range, independent of callback ordering.
        require(odds > 1.0 / 7.0 && odds < 1.0 / 6.0,
                "Native UA did not include both sides of the Cozy decay boundary: " + odds);
        System.out.println("TOWN_COZY_NATURAL_HISTORY_OK samples=" + cozyObservedOdds.size()
                + " odds=" + odds + " elapsed=" + elapsed);
    }

    private static void buildHouse(net.minecraft.server.world.ServerWorld world) {
        for (int x = -1; x <= 9; x++) for (int z = -1; z <= 5; z++) {
            world.setBlockState(HOUSE.add(x, -1, z), Blocks.STONE.getDefaultState());
            world.setBlockState(HOUSE.add(x, 2, z), Blocks.OAK_PLANKS.getDefaultState());
        }
        for (int x = 0; x <= 8; x++) for (int z = 0; z <= 4; z++) {
            if (x == 0 || x == 4 || x == 8 || z == 0 || z == 4) {
                world.setBlockState(HOUSE.add(x, 0, z), Blocks.STONE_BRICKS.getDefaultState());
                world.setBlockState(HOUSE.add(x, 1, z), Blocks.STONE_BRICKS.getDefaultState());
            }
        }
        var door = Blocks.OAK_DOOR.getDefaultState()
                .with(net.minecraft.block.DoorBlock.FACING, net.minecraft.util.math.Direction.EAST);
        for (int x : new int[]{0, 4}) {
            BlockPos p = HOUSE.add(x, 0, 2);
            world.setBlockState(p, door);
            world.setBlockState(p.up(), door.with(net.minecraft.block.DoorBlock.HALF, net.minecraft.block.enums.DoubleBlockHalf.UPPER));
        }
        var bed = Blocks.RED_BED.getDefaultState()
                .with(net.minecraft.block.BedBlock.FACING, net.minecraft.util.math.Direction.SOUTH);
        world.setBlockState(HOUSE.add(1, 0, 1), bed);
        world.setBlockState(HOUSE.add(1, 0, 2), bed.with(net.minecraft.block.BedBlock.PART, net.minecraft.block.enums.BedPart.HEAD));
        world.setBlockState(HOUSE.add(6, 0, 1), Blocks.CRAFTING_TABLE.getDefaultState());
    }

    private static int campfirePrice() {
        return TownBuildingDefinition.get("campfire").registrationCurrency();
    }

    private void advance(String next) throws Exception {
        phase = next;
        age = 0;
        acknowledged = 0;
        Files.writeString(shared.resolve("phase"), phase);
        System.out.println("TOWN_CONNECTED_PHASE " + phase);
    }

    private static void require(boolean value, String reason) {
        if (!value) throw new IllegalStateException(reason);
    }
}
