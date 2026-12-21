package com.example.mcatowns.screen;

import com.example.mcatowns.client.McaBlueprintScreenBridge;
import com.example.mcatowns.client.TownMapFootprint;
import com.example.mcatowns.event.BlueprintTownCreationHandler;
import com.example.mcatowns.network.ModNetworking;
import com.example.mcatowns.network.TownBlueprintView;
import com.example.mcatowns.town.BuildingPerformance;
import com.example.mcatowns.town.TownBuildingCategory;
import com.example.mcatowns.town.TownBuildingDefinition;
import com.example.mcatowns.util.TownTextHelper;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.HoveredTooltipPositioner;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class TownBlueprintScreen extends Screen {
    private static final int PANEL_WIDTH = 360;
    private static final int PANEL_HEIGHT = 220;
    private static final int TAB_WIDTH = 92;
    private static final int BUILDINGS_PER_PAGE = 9;
    private int buildingOffset;
    private static final int RESIDENTS_PER_PAGE = 7, WORKPLACES_PER_PAGE = 5;
    private int residentOffset, workplaceOffset;
    private boolean choosingWorkplace;
    private static final java.util.UUID NO_WORKPLACE = new java.util.UUID(0L, 0L);
    private final TownBlueprintView view;
    private final Map<ButtonWidget, ItemStack> icons = new LinkedHashMap<>();
    private TownBuildingCategory category = TownBuildingCategory.RESIDENTIAL;
    private TownBlueprintView.BuildingOption selectedBuilding;
    private TownBlueprintView.ResidentEntry selectedResident;
    private TownBlueprintView.BuildingEntry selectedRegisteredBuilding;
    private boolean showOutputBonuses;
    private boolean furnitureTab;
    private com.example.mcatowns.network.FurnitureView furniture;
    private int furnitureCategory=-1, furnitureOffset=0, furnitureTier=1;
    private int furnitureOption=-1, variantOffset=0, categoryReturnOffset=0;
    private String furnitureType="";
    private java.util.UUID furnitureBuilding=new java.util.UUID(0,0);
    private boolean showSpecialists;
    private boolean showBuildingCatalog;
    private boolean advancedControls;
    private String page = "map";

    public TownBlueprintScreen(TownBlueprintView view) {
        super(Text.translatable(view.founding() ? "screen.mcatowns.blueprint.start_title" : "screen.mcatowns.blueprint.town_title"));
        this.view = view;
    }

    public TownBlueprintScreen(TownBlueprintView view, String initialPage) {
        this(view);
        if (initialPage != null && !initialPage.isBlank()) {
            showBuildingCatalog = "catalog".equals(initialPage);
            this.page = normalizePage(initialPage);
        }
        this.advancedControls = "map".equals(this.page) && McaBlueprintScreenBridge.mapAdvancedControls();
    }

    public TownBlueprintScreen(TownBlueprintView view, String initialPage, TownBuildingCategory initialCategory) {
        this(view, initialPage);
        if (initialCategory != null) this.category = initialCategory;
    }

    /** Restore the same resident selection and list positions after a server refresh. */
    public void restoreResidentNavigation(TownBlueprintScreen previous) {
        if (!page.equals("residents") || !previous.page.equals("residents")
                || view.founding() || previous.view.founding() || !view.anchorPos().equals(previous.view.anchorPos())) return;
        showSpecialists = previous.showSpecialists;
        residentOffset = previous.residentOffset;
        workplaceOffset = previous.workplaceOffset;
        choosingWorkplace = previous.choosingWorkplace;
        if (previous.selectedResident != null) {
            var id = previous.selectedResident.id();
            selectedResident = view.residents().stream().filter(entry -> entry.id().equals(id)
                    && entry.specialist() == showSpecialists).findFirst().orElse(null);
        }
        if (selectedResident == null) choosingWorkplace = false;
    }

    @Override
    protected void init() {
        icons.clear();
        int left = panelLeft();
        int top = panelTop();
        if (view.founding()) {
            ButtonWidget start = ButtonWidget.builder(Text.translatable("screen.mcatowns.blueprint.start"), button -> ModNetworking.sendFoundTown())
                    .dimensions(left + 90, top + 162, 120, 20)
                    .tooltip(Tooltip.of(Text.translatable("screen.mcatowns.blueprint.start_cost", BlueprintTownCreationHandler.FOUNDING_SCRAP_COST)))
                    .build();
            start.active = view.hasCrown() && view.blueprintScraps() >= BlueprintTownCreationHandler.FOUNDING_SCRAP_COST;
            addDrawableChild(start);
            addBackButton(left, top);
            return;
        }

        addBackButton(left, top);
        addTabs(left, top);
        if (page.equals("residents")) addVillagerButtons(left, top);
        if (page.equals("rules")) addRuleButtons(left, top);
        if (page.equals("map")) addMapButtons(left, top);
        if (page.equals("buildings")) {
            addBuildingModeButtons(left, top);
            if (showBuildingCatalog) addCatalogButtons(left, top);
            else addBuildingButtons(left, top);
            addFurnitureButtons(left,top);
        }
        if (page.equals("town")) addTownButtons(left, top);
        if (page.equals("requests") && view.canManage() && !view.requestName().isBlank()) {
            boolean ready = com.example.mcatowns.town.TownRequestService.materialsReady(view.requestRequirements());
            var submit = ButtonWidget.builder(Text.literal("Submit carried supplies"), ignored -> {
                McaBlueprintScreenBridge.openNextOn("requests");
                ModNetworking.sendSubmitTownRequest(view.anchorPos(), view.requestName(), view.requestDueDay());
            }).dimensions(left + 188, top + 40, 154, 18)
                .tooltip(Tooltip.of(Text.literal((ready ? "All carried materials ready." : "Gather all missing materials and refresh.")
                        + "\nOptional request: owner hand-in within 8 blocks of the town bell."
                        + "\n" + String.join("\n", view.requestRequirements())))).build();
            submit.active = ready && currentDay() <= view.requestDueDay();
            addDrawableChild(submit);
        }

        if (view.canManage()) {
            addDrawableChild(ButtonWidget.builder(Text.literal("E"), button -> client.setScreen(new RenameTownScreen(this, view.anchorPos(), view.name())))
                    .dimensions(left + 8, top + 7, 16, 14)
                    .tooltip(Tooltip.of(Text.literal("Rename town")))
                    .build());
        }
        addDrawableChild(ButtonWidget.builder(Text.literal("R"), button -> {
                    if(page.equals("buildings")&&furnitureTab){openFurniture();return;}
                    McaBlueprintScreenBridge.openNextOn(page.equals("buildings") && showBuildingCatalog ? "catalog" : page);
                    ModNetworking.sendOpenTownBlueprint();
                })
                .dimensions(left + PANEL_WIDTH - 24, top + 7, 16, 14)
                .tooltip(Tooltip.of(Text.literal("Refresh town data")))
                .build());
        if (view.canRemove()) {
            addDrawableChild(ButtonWidget.builder(Text.translatable("screen.mcatowns.town_manager.remove"), button -> confirmRemoval())
                    .dimensions(Math.min(width - 84, left + PANEL_WIDTH + 8), top + 2, 76, 18)
                    .build());
        }
    }

    private void addBackButton(int left, int top) {
        addDrawableChild(ButtonWidget.builder(Text.literal("Back"), button -> close())
                .dimensions(left - TAB_WIDTH - 12, top + 8, TAB_WIDTH, 18)
                .tooltip(Tooltip.of(Text.literal("Close")))
                .build());
    }

    private void addTabs(int left, int top) {
        String[] pages = {"map", "town", "buildings", "residents", "requests", "trade", "rules"};
        String[] labels = {"Overview / Map", "Town", "Buildings", "Residents", "Requests", "Trade", "Rules"};
        for (int i = 0; i < pages.length; i++) {
            String target = pages[i];
            ButtonWidget button = ButtonWidget.builder(Text.literal(labels[i]), ignored -> {
                        page = target;
                        if (!"buildings".equals(target)) {
                            showBuildingCatalog = false;
                            resetFurniture();
                            showOutputBonuses = false;
                        }
                        clearChildren();
                        init();
                    })
                    .dimensions(left - TAB_WIDTH - 12, top + 48 + i * 22, TAB_WIDTH, 18)
                    .build();
            button.active = !target.equals(page);
            addDrawableChild(button);
        }
    }

    private void addBuildingModeButtons(int left, int top) {
        ButtonWidget registered = ButtonWidget.builder(Text.literal("Building List"), ignored -> {
                    showBuildingCatalog = false;
                    resetFurniture();
                    clearChildren();
                    init();
                })
                .dimensions(left + 16, top + 30, 86, 18)
                .tooltip(Tooltip.of(Text.literal("View and manage registered town buildings."))).build();
        registered.active = showBuildingCatalog;
        addDrawableChild(registered);

        ButtonWidget catalog = ButtonWidget.builder(Text.literal("Catalogue"), ignored -> {
                    showBuildingCatalog = true;
                    resetFurniture();
                    showOutputBonuses = false;
                    clearChildren();
                    init();
                })
                .dimensions(left + 106, top + 30, 74, 18)
                .tooltip(Tooltip.of(Text.literal("Browse building types, inspect a target, then register it."))).build();
        catalog.active = !showBuildingCatalog;
        addDrawableChild(catalog);
    }

    private void addCatalogButtons(int left, int top) {
        TownBuildingCategory[] categories = TownBuildingCategory.values();
        for (int i = 0; i < categories.length; i++) {
            TownBuildingCategory value = categories[i];
            ButtonWidget button = ButtonWidget.builder(Text.literal(shortCategory(value)), ignored -> {
                        category = value;
                        selectedBuilding = null;
                        resetFurniture();
                        clearChildren();
                        init();
                    })
                    .dimensions(left + 12 + i * 48, top + 54, 46, 18)
                    .build();
            button.active = value != category;
            addDrawableChild(button);
        }

        List<TownBlueprintView.BuildingOption> options = view.buildingOptions().stream()
                .filter(option -> option.category() == category).toList();
        if (selectedBuilding == null && !options.isEmpty()) selectedBuilding = options.get(0);
        for (int i = 0; i < options.size(); i++) {
            TownBlueprintView.BuildingOption option = options.get(i);
            ButtonWidget button = ButtonWidget.builder(Text.empty(), ignored -> {
                        selectedBuilding = option;
                        resetFurniture();
                        clearChildren(); init();
                    })
                    .dimensions(left + 16 + (i % 5) * 28, top + 80 + (i / 5) * 30, 24, 24)
                    .tooltip(Tooltip.of(Text.literal(option.name())))
                    .build();
            button.active = option != selectedBuilding;
            addDrawableChild(button);
            icons.put(button, buildingIcon(option));
        }
        if (selectedBuilding != null) {
            ButtonWidget inspect = ButtonWidget.builder(Text.literal("Inspect"),
                            ignored -> {
                                McaBlueprintScreenBridge.openNextOn("catalog");
                                ModNetworking.sendInspectTownBuilding(selectedBuilding.id());
                            })
                    .dimensions(left + 190, top + 190, 72, 18)
                    .build();
            inspect.active = view.canManage() && !selectedBuilding.legacy();
            addDrawableChild(inspect);

            ButtonWidget register = ButtonWidget.builder(Text.literal(selectedBuilding.legacy() ? "MCA Building" : "Register"),
                            ignored -> {
                                McaBlueprintScreenBridge.openNextOn("catalog");
                                ModNetworking.sendRegisterTownBuilding(selectedBuilding.id());
                            })
                    .dimensions(left + 268, top + 190, 74, 18)
                    .tooltip(Tooltip.of(Text.literal(cost(selectedBuilding)
                            + "\nRegistration rechecks costs, town limits and the physical target.")))
                    .build();
            register.active = view.canManage() && selectedBuilding.unlocked() && !selectedBuilding.legacy()
                    && selectedBuilding.id().equals(view.inspectionType()) && view.inspectionPassed();
            addDrawableChild(register);
        }
    }

    private List<TownBlueprintView.ResidentEntry> residentsInTab() {
        return view.residents().stream().filter(entry -> entry.specialist() == showSpecialists).toList();
    }

    private List<TownBlueprintView.BuildingEntry> workplaces() {
        return view.registeredBuildings().stream().filter(building -> building.workerSlots() > 0).toList();
    }

    private static int pageOffset(int offset, int count, int pageSize) {
        return Math.max(0, Math.min(offset, Math.max(0, (count - 1) / pageSize * pageSize)));
    }

    private void rebuildResidentPage() {
        clearChildren();
        init();
    }

    private void selectResidentTab(boolean specialists) {
        showSpecialists = specialists;
        selectedResident = null;
        residentOffset = workplaceOffset = 0;
        choosingWorkplace = false;
        rebuildResidentPage();
    }

    private void addVillagerButtons(int left, int top) {
        var residents = ButtonWidget.builder(Text.literal("Residents"), ignored -> selectResidentTab(false))
                .dimensions(left + 16, top + 44, 80, 18).build();
        residents.active = showSpecialists;
        addDrawableChild(residents);
        var specialists = ButtonWidget.builder(Text.literal("Specialists"), ignored -> selectResidentTab(true))
                .dimensions(left + 100, top + 44, 82, 18).build();
        specialists.active = !showSpecialists;
        addDrawableChild(specialists);

        List<TownBlueprintView.ResidentEntry> entries = residentsInTab();
        residentOffset = pageOffset(residentOffset, entries.size(), RESIDENTS_PER_PAGE);
        if (selectedResident == null || !entries.contains(selectedResident)) {
            selectedResident = entries.isEmpty() ? null : entries.get(0);
            choosingWorkplace = false;
            workplaceOffset = 0;
        }
        for (int i = residentOffset; i < Math.min(entries.size(), residentOffset + RESIDENTS_PER_PAGE); i++) {
            var entry = entries.get(i);
            var select = ButtonWidget.builder(Text.literal(textRenderer.trimToWidth(entry.name(), 158)), ignored -> {
                        selectedResident = entry;
                        workplaceOffset = 0;
                        choosingWorkplace = false;
                        rebuildResidentPage();
                    })
                    .dimensions(left + 16, top + 68 + (i - residentOffset) * 18, 166, 16)
                    .tooltip(Tooltip.of(Text.literal(entry.name() + "\nStatus: " + entry.status()
                            + "\nWorkplace: " + entry.assignedBuildingName() + "\nHome: " + entry.homeBuildingName())))
                    .build();
            select.active = !entry.equals(selectedResident);
            addDrawableChild(select);
        }
        if (entries.size() > RESIDENTS_PER_PAGE) {
            var prev = ButtonWidget.builder(Text.literal("< Prev"), ignored -> {
                residentOffset -= RESIDENTS_PER_PAGE; rebuildResidentPage();
            }).dimensions(left + 16, top + 198, 42, 16).build();
            prev.active = residentOffset > 0;
            addDrawableChild(prev);
            var next = ButtonWidget.builder(Text.literal("Next >"), ignored -> {
                residentOffset += RESIDENTS_PER_PAGE; rebuildResidentPage();
            }).dimensions(left + 140, top + 198, 42, 16).build();
            next.active = residentOffset + RESIDENTS_PER_PAGE < entries.size();
            addDrawableChild(next);
        }

        var autoAssign = ButtonWidget.builder(Text.literal("Auto Assign"), ignored -> {
                    McaBlueprintScreenBridge.openNextOn("residents");
                    ModNetworking.sendAutoAssignTownWorkers();
                })
                .dimensions(left + 256, top + 44, 86, 18)
                .tooltip(Tooltip.of(Text.literal("Fill empty worker slots without changing valid assignments.")))
                .build();
        autoAssign.active = view.canManage() && !view.residents().isEmpty() && !showSpecialists;
        addDrawableChild(autoAssign);
        if (selectedResident == null) return;

        if (!choosingWorkplace) {
            var choose = ButtonWidget.builder(Text.literal("Workplaces"), ignored -> {
                choosingWorkplace = true;
                workplaceOffset = 0;
                rebuildResidentPage();
            }).dimensions(left + 192, top + 176, 150, 17)
                    .tooltip(Tooltip.of(Text.literal("View all workplaces, including unavailable ones."))).build();
            addDrawableChild(choose);
        } else {
            var places = workplaces();
            workplaceOffset = pageOffset(workplaceOffset, places.size(), WORKPLACES_PER_PAGE);
            for (int i = workplaceOffset; i < Math.min(places.size(), workplaceOffset + WORKPLACES_PER_PAGE); i++) {
                var building = places.get(i);
                boolean current = building.id().equals(selectedResident.assignedBuildingId());
                boolean compatible = com.example.mcatowns.town.TownWorkforceSystem.matchesWorkplace(selectedResident.specialistType(), building.type());
                boolean full = building.workerCount() >= building.workerSlots();
                String reason = current ? "Current workplace"
                        : !compatible ? "Specialist requires a matching workplace"
                        : full ? "No free worker slots" : !view.canManage() ? "Town management permission required" : "Assign to " + building.name();
                String label = building.name() + " " + building.workerCount() + "/" + building.workerSlots();
                if (current) label = "* " + label;
                var assign = ButtonWidget.builder(Text.literal(textRenderer.trimToWidth(label, 144)), ignored -> {
                            McaBlueprintScreenBridge.openNextOn("residents");
                            ModNetworking.sendAssignTownWorker(selectedResident.id(), building.id());
                        })
                        .dimensions(left + 192, top + 84 + (i - workplaceOffset) * 18, 150, 16)
                        .tooltip(Tooltip.of(Text.literal(building.name() + " (" + posText(building.pos()) + ")\n"
                                + reason + "\nStatus: " + titleCase(building.status())))).build();
                assign.active = view.canManage() && !current && compatible && !full;
                addDrawableChild(assign);
            }
            if (places.size() > WORKPLACES_PER_PAGE) {
                var prev = ButtonWidget.builder(Text.literal("< Jobs"), ignored -> {
                    workplaceOffset -= WORKPLACES_PER_PAGE; rebuildResidentPage();
                }).dimensions(left + 192, top + 178, 42, 16).build();
                prev.active = workplaceOffset > 0;
                addDrawableChild(prev);
                var next = ButtonWidget.builder(Text.literal("Jobs >"), ignored -> {
                    workplaceOffset += WORKPLACES_PER_PAGE; rebuildResidentPage();
                }).dimensions(left + 300, top + 178, 42, 16).build();
                next.active = workplaceOffset + WORKPLACES_PER_PAGE < places.size();
                addDrawableChild(next);
            }
            addDrawableChild(ButtonWidget.builder(Text.literal("Details"), ignored -> {
                choosingWorkplace = false; rebuildResidentPage();
            }).dimensions(left + 192, top + 198, 72, 16).build());
        }

        var unassign = ButtonWidget.builder(Text.literal("Unassign"), ignored -> {
                    McaBlueprintScreenBridge.openNextOn("residents");
                    ModNetworking.sendAssignTownWorker(selectedResident.id(), NO_WORKPLACE);
                })
                .dimensions(left + (choosingWorkplace ? 270 : 192), top + 198, choosingWorkplace ? 72 : 150, 16)
                .tooltip(Tooltip.of(Text.literal("Remove the current workplace assignment."))).build();
        unassign.active = view.canManage() && !NO_WORKPLACE.equals(selectedResident.assignedBuildingId());
        addDrawableChild(unassign);
    }

    private void addRuleButtons(int left, int top) {
        ButtonWidget down = ButtonWidget.builder(Text.literal("-"), button ->
                ModNetworking.sendBlueprintTaxRate(view.anchorPos(), view.taxRate() - 1))
                .dimensions(left + 18, top + 82, 22, 18)
                .build();
        down.active = view.canManage() && view.taxRate() > 0;
        addDrawableChild(down);

        ButtonWidget up = ButtonWidget.builder(Text.literal("+"), button ->
                ModNetworking.sendBlueprintTaxRate(view.anchorPos(), view.taxRate() + 1))
                .dimensions(left + 118, top + 82, 22, 18)
                .build();
        up.active = view.canManage() && view.taxRate() < 3;
        addDrawableChild(up);
    }

    private void addBuildingButtons(int left, int top) {
        List<TownBlueprintView.BuildingEntry> buildings = view.registeredBuildings();
        int lastPage = Math.max(0, (buildings.size() - 1) / BUILDINGS_PER_PAGE * BUILDINGS_PER_PAGE);
        buildingOffset = Math.max(0, Math.min(lastPage, buildingOffset));
        if (selectedRegisteredBuilding == null || !buildings.contains(selectedRegisteredBuilding)) {
            selectedRegisteredBuilding = buildings.isEmpty() ? null : buildings.get(0);
        }
        int end = Math.min(buildings.size(), buildingOffset + BUILDINGS_PER_PAGE);
        for (int i = buildingOffset; i < end; i++) {
            TownBlueprintView.BuildingEntry building = buildings.get(i);
            ButtonWidget button = ButtonWidget.builder(Text.literal(building.name()), ignored -> {
                        selectedRegisteredBuilding = building;
                        resetFurniture();
                        showOutputBonuses = false;
                        clearChildren();
                        init();
                    })
                    .dimensions(left + 16, top + 56 + (i - buildingOffset) * 15, 150, 14)
                    .tooltip(Tooltip.of(Text.literal(outputLine(building))))
                    .build();
            button.active = !building.equals(selectedRegisteredBuilding);
            addDrawableChild(button);
        }
        if (buildings.size() > BUILDINGS_PER_PAGE) {
            var previous = ButtonWidget.builder(Text.literal("< Prev"), ignored -> changeBuildingPage(-1))
                    .dimensions(left + 16, top + 194, 42, 16).build();
            previous.active = buildingOffset > 0;
            addDrawableChild(previous);
            var next = ButtonWidget.builder(Text.literal("Next >"), ignored -> changeBuildingPage(1))
                    .dimensions(left + 124, top + 194, 42, 16).build();
            next.active = end < buildings.size();
            addDrawableChild(next);
        }
        if (selectedRegisteredBuilding != null && !furnitureTab) {
            ButtonWidget bonuses = ButtonWidget.builder(Text.literal(showOutputBonuses ? "Overview" : "Bonuses"), ignored -> {
                        showOutputBonuses = !showOutputBonuses;
                        clearChildren();
                        init();
                    })
                    .dimensions(left + 250, top + 188, 82, 18).build();
            addDrawableChild(bonuses);
        }
    }

    private void focusBuildingPage(int index) {
        buildingOffset = Math.max(0, index / BUILDINGS_PER_PAGE * BUILDINGS_PER_PAGE);
    }

    private void changeBuildingPage(int direction) {
        int lastPage = Math.max(0, (view.registeredBuildings().size() - 1) / BUILDINGS_PER_PAGE * BUILDINGS_PER_PAGE);
        int next = Math.max(0, Math.min(lastPage, buildingOffset + direction * BUILDINGS_PER_PAGE));
        if (next == buildingOffset) return;
        buildingOffset = next;
        clearChildren();
        init();
    }

    private void resetFurniture() {
        furnitureTab=false; furniture=null; furnitureCategory=-1; furnitureOffset=0; furnitureTier=1;
        furnitureOption=-1;variantOffset=0;categoryReturnOffset=0;
    }

    private void openFurniture() {
        furnitureTab=true; furnitureCategory=-1; furnitureOffset=0; furnitureOption=-1;variantOffset=0;categoryReturnOffset=0;
        furnitureType=showBuildingCatalog?selectedBuilding.id():selectedRegisteredBuilding.type();
        furnitureBuilding=showBuildingCatalog?new java.util.UUID(0,0):selectedRegisteredBuilding.id();
        furnitureTier=showBuildingCatalog?1:Math.min(3,selectedRegisteredBuilding.tier()+1);
        furniture=null;
        ModNetworking.sendFurniture(furnitureType,furnitureBuilding);
        clearChildren();init();
    }

    public void acceptFurniture(com.example.mcatowns.network.FurnitureView incoming) {
        if(!furnitureTab||!page.equals("buildings")||!incoming.type().equals(furnitureType)||!incoming.building().equals(furnitureBuilding))return;
        furniture=incoming; furnitureCategory=-1; furnitureOffset=0; furnitureOption=-1;variantOffset=0;categoryReturnOffset=0;
        clearChildren();init();
    }

    private void addFurnitureButtons(int left,int top) {
        if(showBuildingCatalog?(selectedBuilding==null||selectedBuilding.legacy()):selectedRegisteredBuilding==null)return;
        int x=left+190;
        // Catalogue uses the original left-side category grid; sidebar tabs stay on the right.
        var overview=ButtonWidget.builder(Text.literal("Overview"),ignored->{resetFurniture();clearChildren();init();})
                .dimensions(x,top+54,73,18).build();
        overview.active=furnitureTab;addDrawableChild(overview);
        var tab=ButtonWidget.builder(Text.literal("Furniture"),ignored->openFurniture())
                .dimensions(x+77,top+54,73,18).build();
        tab.active=!furnitureTab;addDrawableChild(tab);
        if(!furnitureTab)return;
        if(furniture==null){
            addDrawableChild(ButtonWidget.builder(Text.literal("Retry"),ignored->openFurniture()).dimensions(x,top+102,150,18).build());
            return;
        }
        if(!showBuildingCatalog && furniture.upgrade()!=null){
            var q=furniture.upgrade();
            if(q.target()<=3){
                var button=ButtonWidget.builder(Text.literal("Upgrade to T"+q.target()),ignored->{
                    ModNetworking.sendBuildingUpgrade(furnitureType,furnitureBuilding,q.purchased());
                    furniture=null;clearChildren();init();
                }).dimensions(x,top+190,150,18)
                    .tooltip(Tooltip.of(Text.literal(q.tokens()+" Town Tokens, "+q.coins()+" currency, "+q.prosperity()
                            +" Prosperity, "+q.rank()+ (q.reason().isEmpty()?"":"\n"+q.reason())))).build();
                button.active=q.eligible();addDrawableChild(button);
            }
        }
        for(int i=1;i<=3;i++){
            final int tier=i;
            var button=ButtonWidget.builder(Text.literal("T"+i),ignored->{furnitureTier=tier;clearChildren();init();})
                    .dimensions(x+(i-1)*50,top+75,46,16).build();
            button.active=i!=furnitureTier;addDrawableChild(button);
        }
        if(furnitureCategory<0){
            for(int i=furnitureOffset;i<Math.min(furniture.categories().size(),furnitureOffset+4);i++){
                final int index=i;var cat=furniture.categories().get(i);
                var button=ButtonWidget.builder(Text.literal(titleCase(cat.id())+" "+(furniture.inspected()?cat.score():"?")+"/"+cat.cap()+" >"),
                        ignored->{categoryReturnOffset=furnitureOffset;furnitureCategory=index;furnitureOffset=0;clearChildren();init();})
                        .dimensions(x,top+108+(i-furnitureOffset)*17,150,16).build();
                addDrawableChild(button);
            }
        } else {
            var cat=furniture.categories().get(furnitureCategory);
            addDrawableChild(ButtonWidget.builder(Text.literal("< Back"),ignored->{if(furnitureOption>=0){furnitureOption=-1;variantOffset=0;}else{furnitureCategory=-1;furnitureOffset=categoryReturnOffset;}clearChildren();init();})
                    .dimensions(x,top+94,50,16).build());
            if(furnitureOption>=0){
                var option=cat.options().get(furnitureOption);
                for(int i=variantOffset;i<Math.min(option.variants().size(),variantOffset+18);i++){
                    int slot=i-variantOffset;
                    var stack=itemStack(option.variants().get(i));
                    var icon=ButtonWidget.builder(Text.empty(),ignored->{})
                            .dimensions(x+(slot%6)*25,top+112+(slot/6)*21,23,20)
                            .tooltip(Tooltip.of(stack.getName())).build();
                    addDrawableChild(icon);icons.put(icon,stack);
                }
                if(option.variants().size()>18){
                    var prev=ButtonWidget.builder(Text.literal("<"),ignored->{variantOffset=Math.max(0,variantOffset-18);clearChildren();init();}).dimensions(x,top+176,22,13).build();
                    prev.active=variantOffset>0;addDrawableChild(prev);
                    var next=ButtonWidget.builder(Text.literal(">"),ignored->{variantOffset+=18;clearChildren();init();}).dimensions(x+128,top+176,22,13).build();
                    next.active=variantOffset+18<option.variants().size();addDrawableChild(next);
                }
                return;
            }
            for(int i=furnitureOffset;i<Math.min(cat.options().size(),furnitureOffset+3);i++){
                final int index=i;
                var option=cat.options().get(i);
                int y=top+112+(i-furnitureOffset)*21;
                var tooltip=new ArrayList<Text>();
                tooltip.add(Text.literal(option.name()+" · quality "+option.quality()));
                tooltip.add(Text.literal("+"+option.points()+" each · maximum "+option.max()));
                tooltip.add(Text.literal("Family: "+option.family()+" (highest quality replaces lower)"));
                tooltip.add(Text.literal(furniture.inspected()?"Found "+option.count()+" · +"+option.contributes()+" · "+option.state():"Not inspected"));
                tooltip.add(Text.literal("Accepted variants: "+option.variants().size()));
                for(String id:option.variants().stream().limit(8).toList())tooltip.add(itemStack(id).getName());
                if(option.variants().size()>8)tooltip.add(Text.literal("More colour/material variants share this cap."));
                var tip=Text.empty();
                for(int line=0;line<tooltip.size();line++){if(line>0)tip.append("\n");tip.append(tooltip.get(line));}
                var button=ButtonWidget.builder(Text.literal(""),ignored->{furnitureOption=index;variantOffset=0;clearChildren();init();})
                        .dimensions(x,y,150,20).tooltip(Tooltip.of(tip)).build();
                addDrawableChild(button);
                if(!option.variants().isEmpty())icons.put(button,itemStack(option.variants().get(0)));
            }
        }
        int count=furnitureCategory<0?furniture.categories().size():furniture.categories().get(furnitureCategory).options().size();
        int pageSize=furnitureCategory<0?4:3;
        if(count>pageSize){
            var prev=ButtonWidget.builder(Text.literal("<"),ignored->{furnitureOffset=Math.max(0,furnitureOffset-pageSize);clearChildren();init();})
                    .dimensions(x,top+176,22,13).build();prev.active=furnitureOffset>0;addDrawableChild(prev);
            var next=ButtonWidget.builder(Text.literal(">"),ignored->{furnitureOffset+=pageSize;clearChildren();init();})
                    .dimensions(x+128,top+176,22,13).build();next.active=furnitureOffset+pageSize<count;addDrawableChild(next);
        }
    }

    private void drawFurniture(DrawContext context,int left,int top) {
        int x=left+192;
        if(furniture==null){context.drawTextWithShadow(textRenderer,Text.literal("Loading furniture..."),x,top+82,0xAAAAAA);return;}
        if(furnitureCategory<0){
            String score=furniture.inspected()?String.valueOf(furniture.total()):"?";
            context.drawTextWithShadow(textRenderer,Text.literal("Score "+score+" / "+furniture.thresholds().get(furnitureTier-1)),x,top+96,0xFFE080);
            if(furniture.upgrade()!=null && furniture.upgrade().effective()<furniture.upgrade().purchased())
                context.drawTextWithShadow(textRenderer,Text.literal("T"+furniture.upgrade().purchased()+" suspended"),x+68,top+96,0xE08080);
        }else{
            var cat=furniture.categories().get(furnitureCategory);
            String name=furnitureOption<0?titleCase(cat.id()):cat.options().get(furnitureOption).name();
            context.drawTextWithShadow(textRenderer,Text.literal(textRenderer.trimToWidth(name,94)),x+55,top+98,0xFFE080);
        }
    }

    private void addMapButtons(int left, int top) {
        ButtonWidget detect = ButtonWidget.builder(Text.literal("Detect"), button -> {
                    McaBlueprintScreenBridge.openNextOn("map");
                    ModNetworking.sendDetectTownBuilding();
                })
                .dimensions(left + 188, top + 58, 74, 18)
                .tooltip(Tooltip.of(Text.literal("Detect the current building or room for inspection.")))
                .build();
        detect.active = view.canManage();
        addDrawableChild(detect);

        if (selectedRegisteredBuilding != null) {
            addDrawableChild(ButtonWidget.builder(Text.literal("Info"), button -> {
                        page = "buildings";
                        showBuildingCatalog = false;
                        resetFurniture();
                        showOutputBonuses = false;
                        focusBuildingPage(view.registeredBuildings().indexOf(selectedRegisteredBuilding));
                        clearChildren();
                        init();
                    })
                    .dimensions(left + 268, top + 58, 74, 18)
                    .tooltip(Tooltip.of(Text.literal("Open this building's full details.")))
                    .build());
        }

        ButtonWidget advanced = ButtonWidget.builder(Text.literal(advancedControls ? "Basic" : "Advanced"), button -> {
                    advancedControls = !advancedControls;
                    clearChildren();
                    init();
                })
                .dimensions(left + 188, top + 174, 76, 18)
                .build();
        addDrawableChild(advanced);

        if (!advancedControls) return;

        ButtonWidget remove = ButtonWidget.builder(Text.literal("Remove Building"), button -> {
                    McaBlueprintScreenBridge.openNextOn("map");
                    ModNetworking.sendRemoveTownBuilding();
                })
                .dimensions(left + 268, top + 174, 74, 18)
                .tooltip(Tooltip.of(Text.literal("Removes the nearest registered building within 12 blocks.")))
                .build();
        remove.active = view.canManage();
        addDrawableChild(remove);
    }

    private void addTownButtons(int left, int top) {
        var next = com.example.mcatowns.town.TownProgressionService.nextReleaseRank(view.rank());
        if (next == null) return;
        ButtonWidget advance = ButtonWidget.builder(Text.literal("Advance Town"), button -> ModNetworking.sendAdvanceTown(view.anchorPos()))
                .dimensions(left + 242, top + 194, 100, 18)
                .tooltip(Tooltip.of(Text.literal(com.example.mcatowns.town.TownProgressionService.advancementTooltip(view.rank(), view.rankChecklist()))))
                .build();
        advance.active = view.canManage() && com.example.mcatowns.town.TownProgressionService.checklistComplete(view.rankChecklist());
        addDrawableChild(advance);
    }

    private void confirmRemoval() {
        if (client == null) return;
        client.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) {
                ModNetworking.sendRemoveTown(view.anchorPos());
                client.setScreen(null);
            } else {
                client.setScreen(this);
            }
        }, Text.translatable("screen.mcatowns.town_manager.remove_confirm"), Text.translatable("screen.mcatowns.town_manager.remove_warning")));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        int left = panelLeft();
        int top = panelTop();
        context.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, 0xEE252525);
        context.fill(left + 4, top + 4, left + PANEL_WIDTH - 4, top + 28, 0xFF3A3A3A);

        if (view.founding()) drawFounding(context, left, top);
        else drawEstablished(context, left, top);
        super.render(context, mouseX, mouseY, delta);
        if (page.equals("buildings") && (showBuildingCatalog || furnitureTab)) {
            icons.forEach((button, stack) -> context.drawItem(stack, button.getX() + 3, button.getY() + 2));
        }
        if(page.equals("buildings")&&furnitureTab&&furniture!=null&&furnitureCategory>=0&&furnitureOption<0){
            var options=furniture.categories().get(furnitureCategory).options();
            for(int i=furnitureOffset;i<Math.min(options.size(),furnitureOffset+3);i++){
                var o=options.get(i);int x=left+212,y=top+114+(i-furnitureOffset)*21;
                String label=textRenderer.trimToWidth(o.name()+" T"+o.quality(),124);
                context.drawTextWithShadow(textRenderer,Text.literal(label),x,y,0xFFFFFF);
                context.drawTextWithShadow(textRenderer,Text.literal("+"+o.points()+" · max "+o.max()+(furniture.inspected()?" · "+o.contributes()+" pts":"")),x,y+9,0xCCCCCC);
            }
        }
        if (!view.founding() && page.equals("buildings") && !showBuildingCatalog
                && view.registeredBuildings().size() > BUILDINGS_PER_PAGE) {
            int total = view.registeredBuildings().size();
            context.drawCenteredTextWithShadow(textRenderer,
                    Text.literal((buildingOffset + 1) + "-" + Math.min(total, buildingOffset + BUILDINGS_PER_PAGE) + "/" + total),
                    left + 91, top + 198, 0xCCCCCC);
        }
        drawRequirementTooltip(context, mouseX, mouseY);
    }

    private void drawFounding(DrawContext context, int left, int top) {
        context.drawCenteredTextWithShadow(textRenderer, title, left + PANEL_WIDTH / 2, top + 10, 0xFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer, Text.translatable("screen.mcatowns.blueprint.start_description"), left + PANEL_WIDTH / 2, top + 55, 0xDDDDDD);
        context.drawCenteredTextWithShadow(textRenderer, Text.translatable("screen.mcatowns.blueprint.start_result"), left + PANEL_WIDTH / 2, top + 75, 0xAAAAAA);
        context.drawCenteredTextWithShadow(textRenderer, Text.translatable("screen.mcatowns.blueprint.inventory", view.blueprintScraps()), left + PANEL_WIDTH / 2, top + 102, 0xFFFFFF);
    }

    private void drawEstablished(DrawContext context, int left, int top) {
        context.drawTextWithShadow(textRenderer, Text.literal(view.name()).styled(style -> style.withBold(true)), left + 28, top + 8, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, Text.literal("Prosperity " + view.prosperity() + "/" + view.rank().maxProsperity()
                + "  Base " + view.prosperityBase()), left + 10, top + 19, 0xFFE080);
        context.drawTextWithShadow(textRenderer, Text.literal("Food " + view.food() + "/" + view.foodCapacity()), left + 110, top + 8, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, Text.literal("Population " + view.population() + "/" + view.populationCapacity()), left + 166, top + 8, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, Text.literal("Specialists " + view.specialists() + "/" + view.rank().maxSpecialists()), left + 244, top + 8, 0xFFFFFF);

        switch (page) {
            case "town" -> drawTown(context, left, top);
            case "residents" -> drawResidents(context, left, top);
            case "buildings" -> {
                if (furnitureTab) drawFurniture(context,left,top);
                else if (showBuildingCatalog) drawCatalog(context, left, top);
                else drawBuildings(context, left, top);
            }
            case "requests" -> drawRequests(context, left, top);
            case "trade" -> drawTrade(context, left, top);
            case "rules" -> drawRules(context, left, top);
            default -> drawMap(context, left, top);
        }
    }

    private void drawTown(DrawContext context, int left, int top) {
        var next = com.example.mcatowns.town.TownProgressionService.nextReleaseRank(view.rank());
        context.drawTextWithShadow(textRenderer, Text.literal(textRenderer.trimToWidth("Town Rank: " + view.rank().displayName(), 158)), left + 18, top + 44, 0xFFE080);
        context.drawTextWithShadow(textRenderer, Text.literal(next == null ? "Release cap reached" : "Next: " + next.displayName()), left + 18, top + 58, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, Text.literal("Happiness: " + view.happiness()), left + 180, top + 44, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, Text.literal("Mayor Role: " + view.playerRank()), left + 180, top + 58, 0xFFFFFF);

        context.drawTextWithShadow(textRenderer, Text.literal("Infrastructure"), left + 18, top + 78, 0xFFE080);
        for (int i = 0; i < view.infrastructure().size(); i++) {
            TownBlueprintView.InfrastructureEntry entry = view.infrastructure().get(i);
            String line = entry.type().displayName() + ": " + entry.available() + " free (" + entry.provided() + "/" + entry.reserved() + ")";
            context.drawTextWithShadow(textRenderer, Text.literal(textRenderer.trimToWidth(line, 156)), left + 18, top + 92 + i * 12,
                    entry.available() > 0 ? 0xB8D8FF : 0xAAAAAA);
        }
        if (next == null) {
            context.drawTextWithShadow(textRenderer, Text.literal("Release progression complete"), left + 180, top + 78, 0x80D080);
            return;
        }
        context.drawTextWithShadow(textRenderer, Text.literal("Next-rank requirements"), left + 180, top + 78, 0xFFE080);
        for (int i = 0; i < view.rankChecklist().size(); i++) {
            String line = view.rankChecklist().get(i);
            context.drawTextWithShadow(textRenderer, Text.literal(textRenderer.trimToWidth(line, 164)), left + 180, top + 92 + i * 12,
                    line.startsWith("✓ ") ? 0x80D080 : 0xE08080);
        }
        String caps = "Next limits: " + next.maxBuildings() + " buildings, " + next.maxOccupancy() + " residents, "
                + next.maxSpecialists() + " specialists";
        context.drawTextWithShadow(textRenderer, Text.literal(caps), left + 18, top + 166, 0xFFE080);
        String reward = next == com.example.mcatowns.town.TownRank.CAMP ? "Huntsman decree eligibility" : "Expedition decree + Hamlet research eligibility";
        context.drawTextWithShadow(textRenderer, Text.literal(reward), left + 18, top + 179, 0xB8D8FF);
        boolean ready = com.example.mcatowns.town.TownProgressionService.checklistComplete(view.rankChecklist());
        context.drawTextWithShadow(textRenderer, Text.literal(ready ? "Ready: advance at your town bell" : "Complete the remaining requirements"),
                left + 18, top + 198, ready ? 0x80D080 : 0xAAAAAA);
    }

    private void drawCatalog(DrawContext context, int left, int top) {
        context.drawTextWithShadow(textRenderer, Text.literal("Building Catalog"), left + 190, top + 34, 0xFFE080);
        if (selectedBuilding == null) return;
        int x = left + 192;
        int y = top + 82;
        context.drawTextWithShadow(textRenderer, Text.literal(selectedBuilding.name()), x, y, 0xFFE080);
        List<OrderedText> lines = textRenderer.wrapLines(Text.literal(selectedBuilding.description()), 146);
        for (int i = 0; i < Math.min(4, lines.size()); i++) {
            context.drawTextWithShadow(textRenderer, lines.get(i), x, y + 14 + i * 11, 0xDDDDDD);
        }
        if (selectedBuilding.legacy()) {
            context.drawTextWithShadow(textRenderer, Text.literal("MCA building type"), x, y + 62, 0xAAAAAA);
            return;
        }
        context.drawTextWithShadow(textRenderer, Text.literal(selectedBuilding.unlocked() ? "Unlocked" : "Locked"), x, y + 62,
                selectedBuilding.unlocked() ? 0x80D080 : 0xE08080);
        context.drawTextWithShadow(textRenderer, Text.literal("Registration Requirements"), x, y + 74, requirementColor(selectedBuilding, true));
        context.drawTextWithShadow(textRenderer, Text.literal("Physical Requirements"), x, y + 90, requirementColor(selectedBuilding, false));
    }

    private void drawResidents(DrawContext context, int left, int top) {
        int count = residentsInTab().size();
        if (count > RESIDENTS_PER_PAGE)
            context.drawCenteredTextWithShadow(textRenderer, Text.literal((residentOffset + 1) + "-"
                    + Math.min(count, residentOffset + RESIDENTS_PER_PAGE) + "/" + count), left + 99, top + 202, 0xCCCCCC);
        int x = left + 192;
        if (selectedResident == null) {
            context.drawTextWithShadow(textRenderer, Text.literal(showSpecialists ? "No specialists recruited" : "No residents recruited"), x, top + 74, 0xAAAAAA);
            return;
        }
        residentLine(context, selectedResident.name(), x, top + 68, 0xFFE080);
        if (choosingWorkplace) {
            int places = workplaces().size();
            if (places == 0) residentLine(context, "No workplaces registered", x, top + 90, 0xAAAAAA);
            if (places > WORKPLACES_PER_PAGE)
                context.drawCenteredTextWithShadow(textRenderer, Text.literal((workplaceOffset + 1) + "-"
                        + Math.min(places, workplaceOffset + WORKPLACES_PER_PAGE) + "/" + places), left + 267, top + 182, 0xCCCCCC);
            return;
        }
        residentLine(context, "Occupation: " + selectedResident.occupation(), x, top + 84, 0xFFFFFF);
        residentLine(context, "Status: " + selectedResident.status(), x, top + 100, 0xCCCCCC);
        residentLine(context, "Workplace: " + selectedResident.assignedBuildingName(), x, top + 116, 0xB8D8FF);
        residentLine(context, "Home: " + selectedResident.homeBuildingName(), x, top + 132, 0xCCCCCC);
        String happiness = selectedResident.happiness() < 0 ? "Unavailable" : selectedResident.happiness() + "/100";
        residentLine(context, "Happiness: " + happiness, x, top + 148, 0xFFFFFF);
    }

    private void residentLine(DrawContext context, String label, int x, int y, int color) {
        context.drawTextWithShadow(textRenderer, Text.literal(textRenderer.trimToWidth(label, 150)), x, y, color);
    }

    private void drawBuildings(DrawContext context, int left, int top) {
        if (selectedRegisteredBuilding == null) {
            context.drawTextWithShadow(textRenderer, Text.literal("No buildings registered"), left + 190, top + 72, 0xAAAAAA);
            return;
        }
        TownBlueprintView.BuildingEntry building = selectedRegisteredBuilding;
        int x = left + 188;
        int y = top + 78;
        context.drawTextWithShadow(textRenderer, Text.literal(building.name()), x, y, 0xFFE080);
        context.drawTextWithShadow(textRenderer, Text.literal("Tier " + building.tier() + "  ·  " + titleCase(building.status())), x, y + 15, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, Text.literal(outputLine(building)), x, y + 30, 0x80D080);
        context.drawTextWithShadow(textRenderer, Text.literal("Workers " + building.workerCount() + "/" + building.workerSlots()), x, y + 45, 0xFFFFFF);

        List<String> workers = view.residents().stream()
                .filter(resident -> resident.assignedBuildingId().equals(building.id()))
                .map(TownBlueprintView.ResidentEntry::name)
                .limit(3).toList();
        if (!workers.isEmpty()) {
            context.drawTextWithShadow(textRenderer, Text.literal(String.join(", ", workers)), x, y + 59, 0xB8D8FF);
        }
        if ("farm".equals(building.type())) {
            context.drawTextWithShadow(textRenderer, Text.literal("Crops: " + building.cropState()), x, y + 74, 0xB8D8FF);
        }
    }

    private void drawRequests(DrawContext context, int left, int top) {
        long day = currentDay();
        int y = top + 44;
        context.drawTextWithShadow(textRenderer, Text.literal("Town Requests"), left + 18, y, 0xFFE080);
        if (view.requestName().isBlank()) {
            context.drawTextWithShadow(textRenderer, Text.literal("No active community request."), left + 18, y + 16, 0xCCCCCC);
        } else {
            context.drawTextWithShadow(textRenderer, Text.literal(view.requestName() + " · " + view.requestType()), left + 18, y + 16, 0xFFFFFF);
            long remaining = view.requestDueDay() - day;
            String deadline = remaining < 0 ? "Hand-in deadline passed" : remaining == 0 ? "Due today" : "Due in " + remaining + " days";
            context.drawTextWithShadow(textRenderer, Text.literal(deadline + " · Optional"), left + 18, y + 30, remaining < 0 ? 0xE08080 : 0xCCCCCC);
            for (int i = 0; i < Math.min(4, view.requestRequirements().size()); i++) {
                String line = view.requestRequirements().get(i);
                int color = line.startsWith("✓ ") ? 0x80D080 : line.startsWith("✗ ") ? 0xE08080 : 0xCCCCCC;
                context.drawTextWithShadow(textRenderer, Text.literal(textRenderer.trimToWidth(line, 320)), left + 18, y + 46 + i * 12, color);
            }
            if (view.requestRequirements().size() > 4)
                context.drawTextWithShadow(textRenderer, Text.literal("+" + (view.requestRequirements().size() - 4) + " more materials"), left + 18, y + 88, 0xCCCCCC);
            context.drawTextWithShadow(textRenderer, Text.literal("Reward: +" + view.requestProsperity() + " Prosperity, +"
                    + view.requestTokens() + " Town Tokens"), left + 18, y + 100, 0x80D080);
        }

        int eventY = top + 158;
        context.drawTextWithShadow(textRenderer, Text.literal("Events & Festivals"), left + 18, eventY, 0xFFE080);
        if (view.eventName().isBlank()) {
            context.drawTextWithShadow(textRenderer, Text.literal("No active disaster or town event."), left + 18, eventY + 15, 0xCCCCCC);
        } else {
            int color = "Disaster".equals(view.eventKind()) ? 0xE08080 : 0x80D080;
            context.drawTextWithShadow(textRenderer, Text.literal(view.eventKind() + ": " + view.eventName()), left + 18, eventY + 15, color);
            context.drawTextWithShadow(textRenderer, Text.literal("Remaining: " + Math.max(0, view.eventUntilDay() - day) + " days"), left + 18, eventY + 29, 0xCCCCCC);
        }
        String festival = day >= view.festivalReadyDay() ? "Festival: Available" : "Festival: Ready in " + (view.festivalReadyDay() - day) + " days";
        context.drawTextWithShadow(textRenderer, Text.literal(festival), left + 188, eventY + 15, 0xCCCCCC);
    }

    private void drawTrade(DrawContext context, int left, int top) {
        long day = currentDay();
        context.drawTextWithShadow(textRenderer, Text.literal("Trade"), left + 18, top + 48, 0xFFE080);
        String network = view.tradingPostLinked() ? "Connected to another town" : view.tradingPostBuildings() > 0
                ? "Trading Post present · no town route" : "No Trading Post";
        context.drawTextWithShadow(textRenderer, Text.literal("Trade Network: " + network), left + 18, top + 68,
                view.tradingPostLinked() ? 0x80D080 : 0xCCCCCC);

        context.drawTextWithShadow(textRenderer, Text.literal("Town Caravans"), left + 18, top + 98, 0xFFE080);
        context.drawTextWithShadow(textRenderer, Text.literal("No active town-to-town trade."), left + 18, top + 114, 0xCCCCCC);
        context.drawTextWithShadow(textRenderer, Text.literal("One active trade at a time will use this page."), left + 18, top + 128, 0xAAAAAA);

        context.drawTextWithShadow(textRenderer, Text.literal("Wandering Caravan"), left + 18, top + 158, 0xFFE080);
        String last = view.lastWanderingCaravanType().isBlank() ? "None yet" : titleCase(view.lastWanderingCaravanType());
        context.drawTextWithShadow(textRenderer, Text.literal("Last theme: " + last), left + 18, top + 174, 0xCCCCCC);
        if (view.nextWanderingCaravanDay() >= 0) {
            context.drawTextWithShadow(textRenderer, Text.literal("Next possible visit in "
                    + Math.max(0, view.nextWanderingCaravanDay() - day) + " days"), left + 188, top + 174, 0xCCCCCC);
        }
    }

    private void drawMap(DrawContext context, int left, int top) {
        int mapX = left + 24;
        int mapY = top + 48;
        int size = 136;
        context.drawCenteredTextWithShadow(textRenderer, Text.literal("Town Map"), mapX + size / 2, top + 34, 0xFFE080);
        context.fill(mapX, mapY, mapX + size, mapY + size, 0xFF151515);
        context.drawBorder(mapX, mapY, size, size, 0xFFFFFF80);
        int centerX = mapX + size / 2;
        int centerY = mapY + size / 2;
        context.drawItem(itemStack("minecraft:bell"), centerX - 8, centerY - 8);
        context.drawBorder(centerX - 10, centerY - 10, 20, 20, 0xFFFFE080);
        for (TownBlueprintView.BuildingEntry building : view.registeredBuildings()) {
            int color = building.equals(selectedRegisteredBuilding) ? 0xFFFFFFFF : 0xFFD8D8D0;
            drawBuildingFootprint(context, building, mapX, mapY, size, centerX, centerY, color);
        }
        for (TownBlueprintView.BuildingEntry building : view.detectedBuildings()) {
            drawBuildingFootprint(context, building, mapX, mapY, size, centerX, centerY, 0xFFE0C060);
        }
        int playerX = centerX + clampMapOffset(view.playerPos().getX() - view.centerPos().getX(), size);
        int playerY = centerY + clampMapOffset(view.playerPos().getZ() - view.centerPos().getZ(), size);
        context.fill(playerX - 2, playerY - 2, playerX + 3, playerY + 3, 0xFF40A0FF);
        context.drawBorder(playerX - 3, playerY - 3, 6, 6, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal("Center " + posText(view.centerPos())), mapX + size / 2, mapY + size + 4, 0xFFE080);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal("Player " + posText(view.playerPos())), mapX + size / 2, mapY + size + 15, 0x40A0FF);

        int x = left + 188;
        int y = top + 86;
        if (selectedRegisteredBuilding == null) {
            context.drawTextWithShadow(textRenderer, Text.literal("Select a building on the map"), x, y, 0xCCCCCC);
            context.drawTextWithShadow(textRenderer, Text.literal("Registered: " + view.registeredBuildings().size()), x, y + 18, 0xFFFFFF);
            context.drawTextWithShadow(textRenderer, Text.literal("Detected: " + view.detectedBuildings().size()), x, y + 32, 0xE0C060);
        } else {
            TownBlueprintView.BuildingEntry building = selectedRegisteredBuilding;
            context.drawTextWithShadow(textRenderer, Text.literal(building.name()), x, y, 0xFFE080);
            context.drawTextWithShadow(textRenderer, Text.literal("Residents / Workers: " + building.workerCount() + "/" + building.workerSlots()), x, y + 16, 0xFFFFFF);
            context.drawTextWithShadow(textRenderer, Text.literal("Tier: " + building.tier()), x, y + 30, 0xFFFFFF);
            context.drawTextWithShadow(textRenderer, Text.literal("Status: " + titleCase(building.status())), x, y + 44, 0xCCCCCC);
            context.drawTextWithShadow(textRenderer, Text.literal(outputLine(building)), x, y + 58, 0x80D080);
        }
        if (advancedControls) {
            drawWrapped(context, "Advanced controls include direct unregister for nearby buildings.", left + 188, top + 198, 154, 2, 0xCCCCCC);
        }
    }

    private String outputLine(TownBlueprintView.BuildingEntry building) {
        String line = "Output: " + building.output() + "%";
        if ("farm".equals(building.type())) {
            int base = Math.max(3, building.tier() * 3);
            int food = BuildingPerformance.roundOutput(base, building.output());
            line += " (+" + food + " Food/Day)";
        }
        return line;
    }

    private void drawBuildingFootprint(DrawContext context, TownBlueprintView.BuildingEntry building,
                                       int mapX, int mapY, int size, int centerX, int centerY, int color) {
        TownMapFootprint.draw(context, building, view.centerPos(), mapX, mapY, size, color);
    }

    private void drawRules(DrawContext context, int left, int top) {
        context.drawTextWithShadow(textRenderer, Text.literal("Town Rules"), left + 18, top + 52, 0xFFE080);
        context.drawTextWithShadow(textRenderer, Text.literal("Tax Rate"), left + 18, top + 70, 0xFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal(TownTextHelper.taxRateName(view.taxRate())),
                left + 79, top + 87, 0xFFE080);
        drawWrapped(context, "Tax rate affects weekly taxes, happiness, and unrest.", left + 18, top + 114, 300, 3, 0xCCCCCC);
    }

    private void drawWrapped(DrawContext context, String text, int x, int y, int width, int maxLines, int color) {
        List<OrderedText> lines = textRenderer.wrapLines(Text.literal(text), width);
        for (int i = 0; i < Math.min(maxLines, lines.size()); i++) {
            context.drawTextWithShadow(textRenderer, lines.get(i), x, y + i * 11, color);
        }
    }

    private List<TownBlueprintView.RequirementLine> inspectionLines(TownBlueprintView.BuildingOption option, boolean cost) {
        if (option.id().equals(view.inspectionType())) {
            return cost ? view.inspectionCost() : view.inspectionFurniture();
        }
        TownBuildingDefinition definition = TownBuildingDefinition.get(option.id());
        if (definition == null) return List.of();
        return (cost ? neutralCostLines(definition) : neutralFurnitureLines(definition)).stream()
                .map(line -> new TownBlueprintView.RequirementLine(line.text(), line.state()))
                .toList();
    }

    private List<com.example.mcatowns.town.BlueprintSessionService.RequirementLine> neutralCostLines(TownBuildingDefinition definition) {
        return com.example.mcatowns.town.TownBuildingService.neutralCostRequirementLines(definition);
    }

    private List<com.example.mcatowns.town.BlueprintSessionService.RequirementLine> neutralFurnitureLines(TownBuildingDefinition definition) {
        return com.example.mcatowns.town.TownBuildingService.neutralFurnitureRequirementLines(definition);
    }

    private int requirementColor(TownBlueprintView.BuildingOption option, boolean cost) {
        if (!option.id().equals(view.inspectionType())) return 0xAAAAAA;
        List<TownBlueprintView.RequirementLine> lines = cost ? view.inspectionCost() : view.inspectionFurniture();
        if (lines.stream().anyMatch(line -> line.state() < 0)) return 0xE08080;
        return lines.stream().anyMatch(line -> line.state() > 0) ? 0x80D080 : 0xAAAAAA;
    }

    private static int colorForState(int state) {
        if (state > 0) return 0x80D080;
        if (state < 0) return 0xE08080;
        return 0xAAAAAA;
    }

    private void drawRequirementTooltip(DrawContext context, int mouseX, int mouseY) {
        if (furnitureTab || !page.equals("buildings") || !showBuildingCatalog || view.founding() || selectedBuilding == null || selectedBuilding.legacy()) return;
        int left = panelLeft();
        int top = panelTop();
        drawRequirementTooltip(context, mouseX, mouseY, left + 192, top + 154, 150, 14, selectedBuilding, true);
        drawRequirementTooltip(context, mouseX, mouseY, left + 192, top + 170, 150, 14, selectedBuilding, false);
    }

    private void drawRequirementTooltip(DrawContext context, int mouseX, int mouseY, int x, int y, int width, int height,
                                        TownBlueprintView.BuildingOption option, boolean cost) {
        if (mouseX < x || mouseX > x + width || mouseY < y || mouseY > y + height) return;
        List<OrderedText> lines = new ArrayList<>();
        for (TownBlueprintView.RequirementLine line : inspectionLines(option, cost)) {
            lines.add(Text.literal(line.text()).styled(style -> style.withColor(colorForState(line.state()))).asOrderedText());
        }
        context.drawTooltip(textRenderer, lines, HoveredTooltipPositioner.INSTANCE, mouseX, mouseY);
    }

    private int panelLeft() {
        return Math.max(128, width / 2 - 180);
    }

    private int panelTop() {
        return (height - PANEL_HEIGHT) / 2;
    }

    private long currentDay() {
        return client == null || client.world == null ? 0L : client.world.getTimeOfDay() / 24_000L;
    }

    private static String shortCategory(TownBuildingCategory category) {
        return switch (category) {
            case RESIDENTIAL -> "Homes";
            case COMMUNITY -> "Social";
            default -> titleCase(category.name());
        };
    }

    private static ItemStack buildingIcon(TownBlueprintView.BuildingOption option) {
        if (!option.icon().isBlank()) return itemStack(option.icon());
        String itemId = switch (option.id()) {
            case "residence" -> "minecraft:red_bed";
            case "farm" -> "minecraft:wheat";
            case "granary" -> "mcatowns:silo";
            case "campfire" -> "minecraft:campfire";
            case "park" -> "minecraft:oak_sapling";
            case "inn" -> "minecraft:barrel";
            case "storehouse" -> "mcatowns:storehouse";
            case "bounty_board" -> "bountiful:bountyboard";
            case "civic_office" -> "mcatowns:mayor_desk";
            case "guard_post" -> "mcatowns:barracks";
            case "blacksmith" -> "minecraft:anvil";
            case "jeweler" -> "minecraft:smithing_table";
            case "scholar" -> "minecraft:lectern";
            default -> "minecraft:paper";
        };
        return itemStack(itemId);
    }

    private static String posText(net.minecraft.util.math.BlockPos pos) {
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    private static int clampMapOffset(int blocks, int mapSize) {
        int clamped = Math.max(-64, Math.min(64, blocks));
        return clamped * (mapSize / 2 - 5) / 64;
    }

    private static ItemStack itemStack(String itemId) {
        Item item = Registries.ITEM.get(new Identifier(itemId));
        return new ItemStack(Registries.ITEM.getId(item).equals(Registries.ITEM.getDefaultId()) ? Items.PAPER : item);
    }

    private static String cost(TownBlueprintView.BuildingOption option) {
        return option.tokens() + " Tokens, " + option.currency() + " Currency"
                + (option.prosperity() > 0 ? ", " + option.prosperity() + " Prosperity" : "");
    }

    private static String normalizePage(String value) {
        return switch (value) {
            case "rank" -> "town";
            case "villagers" -> "residents";
            case "catalog" -> "buildings";
            default -> value;
        };
    }

    private static String titleCase(String value) {
        if (value == null || value.isBlank()) return "";
        String text = value.toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
