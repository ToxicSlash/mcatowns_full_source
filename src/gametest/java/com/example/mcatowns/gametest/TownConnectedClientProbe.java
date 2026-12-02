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
                        case "map", "visitor_map" -> ModNetworking.sendOpenTownBlueprint();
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
                    if (!phase.equals("map") && !phase.equals("visitor_map")) Files.writeString(shared.resolve("ack-" + phase), "sent");
                    return;
                }
                if (phase.equals("visitor_map") && ticks >= 60 && !Files.exists(shared.resolve("ack-visitor_map"))
                        && client.currentScreen instanceof TownBlueprintScreen) {
                    var view = McaBlueprintScreenBridge.getView();
                    if (view == null || view.founding() || view.registeredBuildings().size() != 3) return;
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
