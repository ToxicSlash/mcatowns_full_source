package com.example.mcatowns.gametest;

import com.example.mcatowns.client.McaBlueprintScreenBridge;
import com.example.mcatowns.network.ModNetworking;
import com.example.mcatowns.screen.TownBlueprintScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import java.nio.file.Files;
import java.nio.file.Path;

public final class TownConnectedClientProbe implements ClientModInitializer {
    private String current = "";
    private int ticks;
    private boolean sent;
    private boolean done;
    private int furnitureStep;
    private boolean specialistEntryStarted;
    private boolean specialistInteractionSent;
    private static boolean click(TownBlueprintScreen screen,String label,boolean prefix){
        for(var child:((net.minecraft.client.gui.screen.Screen)screen).children()) {
            if(!(child instanceof net.minecraft.client.gui.widget.ButtonWidget))continue;
            var b=(net.minecraft.client.gui.widget.ClickableWidget)child;
            if(!b.active||!b.visible)continue;
            String message=b.getMessage().getString();
            if(prefix?!message.startsWith(label):!message.equals(label))continue;
            if(label.isEmpty() && b.getWidth()!=150)continue;
            // Don't click the left catalogue's icon buttons when selecting a furniture variant.
            if(label.isEmpty() && b.getX()<((net.minecraft.client.gui.screen.Screen)screen).width/2)continue;
            return ((net.minecraft.client.gui.Element)screen).mouseClicked(b.getX()+b.getWidth()/2.0,b.getY()+b.getHeight()/2.0,0);
        }
        return false;
    }

    @Override public void onInitializeClient() {
        String path = System.getProperty("town.test.connected");
        if (path == null) return;
        Path shared = Path.of(path);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (done || client.player == null || client.world == null || client.getOverlay() != null) return;
            try {
                if (!Files.exists(shared.resolve("phase"))) return;
                String phase = Files.readString(shared.resolve("phase")).trim();
                if (phase.isEmpty()) return;
                boolean visitor = client.player.getGameProfile().getName().equals("TownVisitorCI");
                if (visitor && !phase.startsWith("visitor_") && !phase.equals("complete")) return;
                if (!phase.equals(current)) {
                    current = phase;
                    ticks = 0;
                    sent = false;
                    specialistEntryStarted = false;
                    specialistInteractionSent = false;
                }
                if (++ticks < 20) return;
                if (!sent) {
                    switch (phase) {
                        case "deny", "found" -> ModNetworking.sendFoundTown();
                        case "inspect", "farm_inspect", "duplicate_inspect" -> ModNetworking.sendInspectTownBuilding("farm");
                        case "blocked_register", "register", "duplicate_register" -> ModNetworking.sendRegisterTownBuilding("farm");
                        case "campfire_inspect" -> ModNetworking.sendInspectTownBuilding("campfire");
                        case "campfire_register" -> ModNetworking.sendRegisterTownBuilding("campfire");
                        case "residence_inspect", "duplicate_home_inspect" -> ModNetworking.sendInspectTownBuilding("residence");
                        case "residence_register", "duplicate_home_register" -> ModNetworking.sendRegisterTownBuilding("residence");
                        case "map", "visitor_map", "busy_hamlet" -> ModNetworking.sendOpenTownBlueprint();
                        case "furniture_screen" -> {
                            McaBlueprintScreenBridge.openNextOn("buildings");
                            ModNetworking.sendOpenTownBlueprint();
                        }
                        case "visitor_found" -> ModNetworking.sendFoundTown();
                        case "visitor_rename" -> ModNetworking.sendRenameTown(McaBlueprintScreenBridge.getView().anchorPos(), "UnauthorizedName");
                        case "visitor_tax" -> ModNetworking.sendBlueprintTaxRate(McaBlueprintScreenBridge.getView().anchorPos(),
                                McaBlueprintScreenBridge.getView().taxRate() == 3 ? 0 : 3);
                        case "visitor_remove_town" -> ModNetworking.sendRemoveTown(McaBlueprintScreenBridge.getView().anchorPos());
                        case "visitor_inspect" -> ModNetworking.sendInspectTownBuilding("farm");
                        case "visitor_register" -> ModNetworking.sendRegisterTownBuilding("farm");
                        case "visitor_remove_building" -> ModNetworking.sendRemoveTownBuilding();
                        case "starter_shortage", "starter_submit", "starter_repeat" -> {
                            var lines = Files.readAllLines(shared.resolve("starter-request"));
                            ModNetworking.sendSubmitTownRequest(McaBlueprintScreenBridge.getView().anchorPos(),
                                    lines.get(0), Long.parseLong(lines.get(1)));
                        }
                        case "recruit_blocked", "recruit_buy", "recruit_repeat" ->
                                ModNetworking.sendRecruitVillager(java.util.UUID.fromString(Files.readString(shared.resolve("recruit-npc"))));
                        case "progression_recruit", "specialist_unloaded_travel" -> { /* Server-driven observation. */ }
                        case "specialist_invite_ui", "specialist_register_ui", "specialist_repair_ui" -> {
                            var npcId=java.util.UUID.fromString(Files.readString(shared.resolve("specialist-npc")));
                            boolean repair=phase.equals("specialist_repair_ui");
                            boolean sneak=!repair;
                            // Exercise vanilla entity interaction, including the client/server
                            // UseEntityCallback, rather than the server fixture opening the UI.
                            if(!specialistEntryStarted){
                                client.setScreen(null);
                                specialistEntryStarted=true;
                                return;
                            }
                            if(!specialistInteractionSent){
                                if(client.interactionManager==null||client.player.input==null){
                                    if(ticks>100)throw new IllegalStateException("Client interaction unavailable: "+phase);
                                    return;
                                }
                                var nearby=client.world.getEntitiesByClass(net.minecraft.entity.passive.VillagerEntity.class,
                                        client.player.getBoundingBox().expand(3),e->e.getUuid().equals(npcId));
                                if(nearby.isEmpty()||client.player.squaredDistanceTo(nearby.get(0))>9.0){
                                    if(ticks>100)throw new IllegalStateException("Actual specialist interaction target not nearby: "+phase);
                                    return;
                                }
                                // The unattended framebuffer client can lose physical key state
                                // on focus changes. Inject the input and entity flag only for the
                                // synchronous vanilla interaction; the packet carries isSneaking().
                                boolean previousInput=client.player.input.sneaking;
                                boolean previousSneak=client.player.isSneaking();
                                try{
                                    client.player.input.sneaking=sneak;
                                    client.player.setSneaking(sneak);
                                    if(client.player.isSneaking()!=sneak)
                                        throw new IllegalStateException("Fixture could not set interaction sneak state: "+phase);
                                    var result=client.interactionManager.interactEntity(client.player,nearby.get(0),
                                            net.minecraft.util.Hand.MAIN_HAND);
                                    if(sneak&&!result.isAccepted())throw new IllegalStateException("Sneak interaction not accepted: "+phase);
                                }finally{
                                    client.player.input.sneaking=previousInput;
                                    client.player.setSneaking(previousSneak);
                                }
                                specialistInteractionSent=true;
                                System.out.println("TOWN_SPECIALIST_ENTITY_INTERACT phase="+phase+" sneak="+sneak);
                                return;
                            }
                            if(!(client.currentScreen instanceof com.example.mcatowns.screen.VillagerTownScreen screen)){
                                if(ticks>160)throw new IllegalStateException("Entity interaction did not open Towns view: "+phase+" screen="+client.currentScreen);
                                return;
                            }
                            var field=com.example.mcatowns.screen.VillagerTownScreen.class.getDeclaredField("view");
                            field.setAccessible(true);
                            var view=(com.example.mcatowns.network.VillagerTownView)field.get(screen);
                            boolean register=phase.equals("specialist_register_ui");
                            if(!view.villagerId().equals(npcId))return;
                            if(repair){
                                if(!view.repairFeedback().isEmpty())
                                    throw new IllegalStateException("Eligible repair displayed a blocking reason: "+view.repairFeedback());
                                if(!view.employed()||!view.specialist().equals("Blacksmith")
                                        ||!view.repairEligible()||view.repairDamage()!=100
                                        ||!view.repairItemId().equals("minecraft:iron_sword")||view.repairCost()<=0)
                                    throw new IllegalStateException("Employed specialist interaction did not quote valid repair: "+view);
                            }else{
                                if(!view.recruitmentPhase().equals(register?"ARRIVED":"OFFER"))return;
                                if(!view.recruitmentFeedback().isEmpty())
                                    throw new IllegalStateException("Eligible invitation/registration displayed a blocking reason: "+view.recruitmentFeedback());
                                if(!view.canInvite()||!view.introductionsComplete()||view.employed())
                                    throw new IllegalStateException("Specialist view denied valid player action: "+view);
                            }
                            String label=repair?"Repair held item ("+view.repairCost()+" currency)":register?"Register specialist":"Invite specialist";
                            boolean clicked=false;
                            for(var child:((net.minecraft.client.gui.screen.Screen)screen).children()){
                                if(child instanceof net.minecraft.client.gui.widget.ButtonWidget button&&button.active
                                        &&button.getMessage().getString().equals(label)){
                                    clicked=((net.minecraft.client.gui.Element)screen).mouseClicked(button.getX()+button.getWidth()/2.0,button.getY()+button.getHeight()/2.0,0);
                                    break;
                                }
                            }
                            if(!clicked)throw new IllegalStateException("Specialist button unavailable: "+label);
                            System.out.println("TOWN_SPECIALIST_CLIENT_CLICK "+label);
                            if(repair)System.out.println("TOWN_SPECIALIST_REPAIR_CLIENT_OK");
                        }
                        case "research_remote", "research_blocked", "research_cost", "research_buy" ->
                                ModNetworking.sendResearch(java.util.UUID.fromString(Files.readString(shared.resolve("research-npc"))), "park");
                        case "research_repeat" -> {
                            if (!(client.currentScreen instanceof com.example.mcatowns.screen.VillagerTownScreen)) return;
                            var field = com.example.mcatowns.screen.VillagerTownScreen.class.getDeclaredField("view");
                            field.setAccessible(true);
                            var view = (com.example.mcatowns.network.VillagerTownView) field.get(client.currentScreen);
                            if (!view.employed() || !view.specialist().equals("Architect")
                                    || view.research().stream().noneMatch(option -> option.id().equals("park") && option.unlocked())) {
                                throw new IllegalStateException("Research screen did not refresh saved role and unlock");
                            }
                            ModNetworking.sendResearch(view.villagerId(), "park");
                            System.out.println("TOWN_CONNECTED_RESEARCH_SCREEN_OK");
                        }
                        case "visitor_research" -> ModNetworking.sendResearch(
                                java.util.UUID.fromString(Files.readString(shared.resolve("research-npc"))), "inn");
                        case "visitor_ua_seed", "visitor_ua_depart", "visitor_ua_away", "visitor_ua_return" -> {
                            // Real movement and chunk ticking are driven by the server fixture.
                            // No client packet or manual catch-up is sent.
                        }
                        case "owner_complete", "complete" -> {
                            done = true;
                            client.scheduleStop();
                            return;
                        }
                        default -> throw new IllegalStateException("Unexpected phase " + phase);
                    }
                    sent = true;
                    System.out.println("TOWN_CONNECTED_PACKET " + phase);
                    if (!phase.equals("map") && !phase.equals("visitor_map") && !phase.equals("furniture_screen") && !phase.equals("busy_hamlet")) Files.writeString(shared.resolve("ack-" + phase), "sent");
                    return;
                }
                if (phase.equals("busy_hamlet") && !Files.exists(shared.resolve("ack-busy_hamlet"))
                        && client.currentScreen instanceof TownBlueprintScreen screen) {
                    var view=McaBlueprintScreenBridge.getView();
                    if(view==null||view.founding())return;
                    var expectedBuildings=new java.util.HashSet<>(Files.readAllLines(shared.resolve("busy-buildings")));
                    var expectedResidents=new java.util.HashSet<>(Files.readAllLines(shared.resolve("busy-residents")));
                    var buildings=view.registeredBuildings().stream().map(b->b.id().toString())
                            .collect(java.util.stream.Collectors.toSet());
                    var residents=view.residents().stream().map(r->r.id().toString())
                            .collect(java.util.stream.Collectors.toSet());
                    if(!buildings.equals(expectedBuildings)||!residents.containsAll(expectedResidents)){
                        if(ticks<120)return;
                        throw new IllegalStateException("Busy Hamlet view missing buildings/residents: "+buildings.size()+"/"+residents.size());
                    }
                    if(!view.canManage()||view.rank()!=com.example.mcatowns.town.TownRank.HAMLET)
                        throw new IllegalStateException("Busy Hamlet permissions or rank incorrect");
                    if (!click(screen, "Town", false)) throw new IllegalStateException("Town rank page unavailable");
                    if (((net.minecraft.client.gui.screen.Screen)screen).children().stream().anyMatch(child ->
                            child instanceof net.minecraft.client.gui.widget.ButtonWidget button
                                    && button.getMessage().getString().equals("Advance Town")))
                        throw new IllegalStateException("Released Hamlet incorrectly exposes an advance action");
                    if (!click(screen, "Buildings", false)) throw new IllegalStateException("Building list unavailable");
                    var offset = TownBlueprintScreen.class.getDeclaredField("buildingOffset");
                    offset.setAccessible(true);
                    var selection = TownBlueprintScreen.class.getDeclaredField("selectedRegisteredBuilding");
                    selection.setAccessible(true);
                    Object initial = selection.get(screen);
                    if (!click(screen, "Next >", false) || offset.getInt(screen) != 9 || !java.util.Objects.equals(initial, selection.get(screen)))
                        throw new IllegalStateException("Building pagination snapped back or lost selection");
                    // Click the final visible entry by position, even when several buildings share a name.
                    int visibleSlot = view.registeredBuildings().size() - 1 - offset.getInt(screen);
                    int left = Math.max(128, ((net.minecraft.client.gui.screen.Screen)screen).width / 2 - 180);
                    int top = (((net.minecraft.client.gui.screen.Screen)screen).height - 220) / 2;
                    if (!((net.minecraft.client.gui.Element)screen).mouseClicked(left + 91, top + 63 + visibleSlot * 15, 0)
                            || !view.registeredBuildings().get(view.registeredBuildings().size()-1).equals(selection.get(screen)))
                        throw new IllegalStateException("Last registered building not selectable");
                    Object last = selection.get(screen);
                    if (!click(screen, "< Prev", false) || offset.getInt(screen) != 0)
                        throw new IllegalStateException("Previous building page unavailable");
                    if (!click(screen, "Overview / Map", false) || !click(screen, "Info", false)
                            || !last.equals(selection.get(screen)) || offset.getInt(screen) != 9)
                        throw new IllegalStateException("Map Info lost selected building");
                    if (!((net.minecraft.client.gui.Element)screen).mouseScrolled(left + 70, top + 100, 1)
                            || offset.getInt(screen) != 0 || !last.equals(selection.get(screen)))
                        throw new IllegalStateException("Mouse wheel did not page independently of selection");
                    System.out.println("TOWN_BUSY_HAMLET_BUILDING_PAGINATION_OK");
                    if (!click(screen, "Residents", false)) throw new IllegalStateException("Resident list unavailable");
                    var residentOffset = TownBlueprintScreen.class.getDeclaredField("residentOffset"); residentOffset.setAccessible(true);
                    var selectedResident = TownBlueprintScreen.class.getDeclaredField("selectedResident"); selectedResident.setAccessible(true);
                    var ordinary = view.residents().stream().filter(entry -> !entry.specialist()).toList();
                    if (ordinary.stream().anyMatch(entry -> !entry.homeBuildingName().equals("Not tracked") || entry.status().equals("Working")))
                        throw new IllegalStateException("Resident snapshot falsely claims a tracked home or current activity");
                    if (ordinary.size() <= 7 || !click(screen, "Next >", false) || residentOffset.getInt(screen) != 7)
                        throw new IllegalStateException("Later residents not accessible");
                    int residentSlot = ordinary.size() - 1 - residentOffset.getInt(screen);
                    if (!((net.minecraft.client.gui.Element)screen).mouseClicked(left + 90, top + 76 + residentSlot * 18, 0)
                            || !ordinary.get(ordinary.size()-1).equals(selectedResident.get(screen)))
                        throw new IllegalStateException("Final ordinary resident not selectable");
                    if (!click(screen, "Workplaces", false)) throw new IllegalStateException("Workplaces unavailable");
                    var jobOffset = TownBlueprintScreen.class.getDeclaredField("workplaceOffset"); jobOffset.setAccessible(true);
                    if (!click(screen, "Jobs >", false) || jobOffset.getInt(screen) != 5)
                        throw new IllegalStateException("Later workplaces not accessible");
                    // Restore after a server-fed snapshot without sending a mutating assignment.
                    var refreshed = new TownBlueprintScreen(view, "residents");
                    refreshed.restoreResidentNavigation(screen);
                    if (residentOffset.getInt(refreshed) != 7 || jobOffset.getInt(refreshed) != 5
                            || !selectedResident.get(screen).equals(selectedResident.get(refreshed)))
                        throw new IllegalStateException("Resident selection lost during refresh");
                    if (!click(screen, "Details", false) || !click(screen, "< Prev", false) || residentOffset.getInt(screen) != 0)
                        throw new IllegalStateException("Resident detail/back navigation failed");
                    System.out.println("TOWN_BUSY_HAMLET_RESIDENT_PAGINATION_OK");
                    Files.writeString(shared.resolve("ack-busy_hamlet"),"verified");
                    System.out.println("TOWN_BUSY_HAMLET_CLIENT_OK buildings="+buildings.size()
                            +" residents="+residents.size()+" response_ticks="+(ticks-20));
                }
                if (phase.equals("furniture_screen") && ticks>=45 && ticks%20==5
                        && !Files.exists(shared.resolve("ack-furniture_screen")) && client.currentScreen instanceof TownBlueprintScreen screen) {
                    switch(furnitureStep){
                        case 0 -> {
                            var field=TownBlueprintScreen.class.getDeclaredField("selectedRegisteredBuilding");field.setAccessible(true);
                            var selected=(com.example.mcatowns.network.TownBlueprintView.BuildingEntry)field.get(screen);
                            if(selected==null||!selected.type().equals("residence")){
                                if(!click(screen,"Residence",false))return;
                            }
                            furnitureStep++;
                        }
                        case 1 -> { if(!click(screen,"Furniture",false))return; furnitureStep++; }
                        case 2 -> {
                            if(!click(screen,"Bedding",true))return;
                            furnitureStep++;
                        }
                        case 3 -> {
                            var field=TownBlueprintScreen.class.getDeclaredField("furniture");
                            field.setAccessible(true);
                            var view=(com.example.mcatowns.network.FurnitureView)field.get(screen);
                            if(view==null || !view.inspected() || !view.type().equals("residence")
                                    || view.categories().stream().noneMatch(c->c.id().equals("bedding") && c.score()>=1))
                                throw new IllegalStateException("Missing actual inspected bed contribution");
                            if(!click(screen,"",false))return;
                            furnitureStep++;
                        }
                        case 4 -> {
                            var field=TownBlueprintScreen.class.getDeclaredField("furnitureOption");field.setAccessible(true);
                            if(field.getInt(screen)<0)throw new IllegalStateException("Variant page not opened");
                            try(NativeImage image=ScreenshotRecorder.takeScreenshot(client.getFramebuffer())){
                                image.writeTo(shared.resolve("town-connected-furniture.png"));
                            }
                            if(!click(screen,"< Back",false))return;
                            furnitureStep++;
                        }
                        case 5 -> { if(!click(screen,"< Back",false))return; furnitureStep++; }
                        case 6 -> {
                            if(!click(screen,"Overview",false))return;
                            Files.writeString(shared.resolve("ack-furniture_screen"),"verified");
                            System.out.println("TOWN_CONNECTED_FURNITURE_CLIENT_OK");furnitureStep++;
                        }
                    }
                }
                if (phase.equals("visitor_map") && ticks >= 60 && !Files.exists(shared.resolve("ack-visitor_map"))
                        && client.currentScreen instanceof TownBlueprintScreen) {
                    var view = McaBlueprintScreenBridge.getView();
                    if (view == null || view.founding()) return;
                    var expected=new java.util.HashSet<>(Files.readAllLines(shared.resolve("visitor-expected-buildings")));
                    var actual=view.registeredBuildings().stream().map(b->b.id().toString())
                            .collect(java.util.stream.Collectors.toSet());
                    if(expected.isEmpty()||!actual.equals(expected)||view.registeredBuildings().size()!=expected.size()){
                        if(ticks<120)return;
                        throw new IllegalStateException("Visitor map building IDs mismatch: expected="+expected+" actual="+actual);
                    }
                    if (view.canManage() || view.canRemove()) throw new IllegalStateException("Visitor received management permissions");
                    Files.writeString(shared.resolve("ack-visitor_map"), "verified");
                    System.out.println("TOWN_CONNECTED_VISITOR_MAP_OK");
                }
                if (phase.equals("map") && ticks >= 60 && !Files.exists(shared.resolve("ack-map"))
                        && client.currentScreen instanceof TownBlueprintScreen) {
                    var view = McaBlueprintScreenBridge.getView();
                    if (view == null || view.founding() || view.registeredBuildings().size() != 3) return;
                    var farm = view.registeredBuildings().stream().filter(x -> x.type().equals("farm")).findFirst().orElseThrow();
                    if (!farm.type().equals("farm") || farm.enclosed() || farm.cropState() != 18
                            || farm.footprint().size() != 18 || !view.canManage()) {
                        throw new IllegalStateException("Server-fed farm view wrong: " + farm);
                    }
                    var home = view.registeredBuildings().stream().filter(x -> x.type().equals("residence")).findFirst().orElseThrow();
                    if (!home.enclosed() || home.footprint().size() != 21 || home.status().equals("NEEDS_INSPECTION")) {
                        throw new IllegalStateException("Server-fed residence outline wrong: " + home);
                    }
                    try (NativeImage image = ScreenshotRecorder.takeScreenshot(client.getFramebuffer())) {
                        int background = 0;
                        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                            if ((image.getColor(x, y) & 0xFFFFFF) == 0x151515) background++;
                        }
                        image.writeTo(shared.resolve("town-connected-map.png"));
                        if (background < 500) throw new IllegalStateException("Connected map not visible");
                    }
                    Files.writeString(shared.resolve("ack-map"), "verified");
                    System.out.println("TOWN_CONNECTED_CLIENT_MAP_OK");
                }
            } catch (Exception e) {
                throw new IllegalStateException("Connected client phase failed " + current, e);
            }
        });
    }
}
