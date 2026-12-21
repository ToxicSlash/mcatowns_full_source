package com.example.mcatowns.screen;

import com.example.mcatowns.network.ModNetworking;
import com.example.mcatowns.network.VillagerTownView;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public class VillagerTownScreen extends Screen {
    private static final int WIDTH = 330;
    private static final int HEIGHT = 240;
    private final VillagerTownView view;
    private boolean store;
    private boolean specialistScreen() { return view.employed() && !view.specialist().isBlank(); }

    public VillagerTownScreen(VillagerTownView view) {
        super(Text.literal(view.name()));
        this.view = view;
    }

    @Override
    protected void init() {
        int left = (width - WIDTH) / 2;
        int top = (height - HEIGHT) / 2;
        if (!view.employed()) {
            String phase=view.recruitmentPhase();
            boolean specialistAction=!phase.isBlank();
            boolean register="ARRIVED".equals(phase);
            // Pending, expired, and unavailable offers do not present an impossible action.
            if(specialistAction&&!register&&!"OFFER".equals(phase))return;
            if(!specialistAction&&!view.specialist().isBlank())return;
            ButtonWidget invite = ButtonWidget.builder(specialistAction
                            ?Text.literal(register?"Register specialist":"Invite specialist")
                            :Text.translatable("screen.mcatowns.villager.invite"),
                            ignored -> {
                                if(specialistAction)ModNetworking.sendSpecialistAction(view.villagerId(),register);
                                else ModNetworking.sendRecruitVillager(view.villagerId());
                            })
                    .dimensions(left + 95, top + 190, 140, 20)
                    .tooltip(Tooltip.of(!view.recruitmentFeedback().isBlank()?Text.literal(view.recruitmentFeedback())
                            :specialistAction&&!register?Text.literal("No fee until registration.")
                            :Text.translatable("screen.mcatowns.villager.invite_cost", view.recruitmentCost())))
                    .build();
            invite.active = view.canInvite();
            addDrawableChild(invite);
        } else if (specialistScreen()) {
            var speciality = ButtonWidget.builder(Text.literal("Speciality"), ignored -> selectTab(false))
                    .dimensions(left + 14, top + 96, 148, 20).build();
            speciality.active = store;
            addDrawableChild(speciality);
            var shop = ButtonWidget.builder(Text.literal("Store"), ignored -> selectTab(true))
                    .dimensions(left + 168, top + 96, 148, 20).build();
            shop.active = !store;
            addDrawableChild(shop);
            if (store) return;
            if("Blacksmith".equals(view.specialist())){
                var repair=ButtonWidget.builder(Text.literal(view.repairDamage()>0
                                ? "Repair held item ("+view.repairCost()+" currency)" : "Hold a damaged item"),
                        ignored->ModNetworking.sendRepairHeldItem(view.villagerId(),view.repairItemId(),
                                view.repairDamage(),view.repairCost()))
                        .dimensions(left+30,top+136,270,20)
                        .tooltip(Tooltip.of(Text.literal(view.repairFeedback().isBlank()
                                ? "Repair the held item. The server rechecks the quote." : view.repairFeedback()))).build();
                repair.active=view.repairEligible();
                addDrawableChild(repair);
            }
            if("Scholar".equals(view.specialist())){
                boolean hasItem=!view.studyInputId().isBlank();
                var study=ButtonWidget.builder(Text.literal(!hasItem?"Hold an ancient or studied item":
                                view.studyEssenceCost()>0?"Study held item ("+view.studyEssenceCost()+" Great Essence)":"Exchange for Research Token"),
                        ignored->ModNetworking.sendStudyHeldItem(view.villagerId(),view.studyInputId(),view.studyOutputId(),view.studyEssenceCost()))
                        .dimensions(left+14,top+136,302,20)
                        .tooltip(Tooltip.of(Text.literal(view.studyFeedback().isBlank()
                                ? "Exchange one held item. The server rechecks the quote." : view.studyFeedback()))).build();
                study.active=view.studyEligible();
                addDrawableChild(study);
            }
            for (int i = 0; i < view.research().size(); i++) {
                var research = view.research().get(i);
                ButtonWidget button = ButtonWidget.builder(Text.literal(research.name() + (research.unlocked() ? " ✓" : "")),
                                ignored -> ModNetworking.sendResearch(view.villagerId(), research.id()))
                        .dimensions(left + 14 + (i % 2) * 154, top + 124 + (i / 2) * 25, 148, 20)
                        .tooltip(Tooltip.of(Text.literal("Cost: " + research.scraps() + " Scraps, "
                                + research.essence() + " Great Essence, " + research.currency()
                                + " Currency, " + research.tokens() + " Town Tokens"))).build();
                button.active = !research.unlocked();
                addDrawableChild(button);
            }
        }
    }

    private void selectTab(boolean openStore) {
        if (store == openStore) return;
        store = openStore;
        clearChildren();
        init();
    }

    private static String tierLabel(int tier) { return tier == 0 ? "Unavailable" : "T" + tier; }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        int left = (width - WIDTH) / 2;
        int top = (height - HEIGHT) / 2;
        context.fill(left, top, left + WIDTH, top + HEIGHT, 0xEE252525);
        context.fill(left + 4, top + 4, left + WIDTH - 4, top + 28, 0xFF3A3A3A);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, top + 10, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, Text.literal(view.specialist().isBlank() ? "Resident" : view.specialist()), left + 16, top + 42, 0xFFE080);
        context.drawTextWithShadow(textRenderer, Text.literal("Friendship Hearts: " + view.hearts()), left + 16, top + 58, 0xFFFFFF);
        if (!view.specialist().isBlank()) context.drawTextWithShadow(textRenderer,
                Text.literal("Introductions: " + (view.introductionsComplete() ? "Complete" : "Incomplete")), left + 16, top + 73, 0xFFFFFF);
        if(!view.employed()&&!view.recruitmentPhase().isBlank()){
            String status=switch(view.recruitmentPhase()){
                case "OFFER" -> view.canInvite()?"Ready to invite":!view.introductionsComplete()?"Complete the introductory quest":"Invitation unavailable";
                case "INVITED","TRANSFER_INTENT" -> "Invited — travel 50 blocks to relocate";
                case "ARRIVED" -> "Arrived — waiting for registration";
                case "EXPIRED" -> "Registration deadline expired";
                default -> "Unavailable";
            };
            context.drawTextWithShadow(textRenderer,Text.literal(status),left+16,top+96,0xFFFFFF);
            if(!view.recruitmentFeedback().isBlank())
                drawFeedback(context,view.recruitmentFeedback(),left+16,top+112,298);
            if("ARRIVED".equals(view.recruitmentPhase())){
                long seconds=(view.remainingTicks()+19)/20;
                context.drawTextWithShadow(textRenderer,Text.literal("Time left: "+seconds/60+"m "+seconds%60+"s (at opening)"),left+16,top+112,0xD0D0D0);
                String requirement=switch(view.registrationRequirement()){
                    case "REGISTERED" -> view.canInvite()?"Ready to register":"Registration unavailable";
                    case "CAPACITY" -> "Requires town rank and available specialist slot";
                    case "WORKPLACE" -> "Requires a usable matching workplace";
                    case "HOME" -> "Requires an available registered residence";
                    case "PAYMENT" -> "Requires the registration fee ("+view.recruitmentCost()+" currency)";
                    case "EXPIRED" -> "Registration deadline expired";
                    default -> "Registration unavailable";
                };
                context.drawTextWithShadow(textRenderer,Text.literal(requirement),left+16,top+128,0xD0D0D0);
            }
        }
        if(!view.employed()&&view.recruitmentPhase().isBlank()&&!view.recruitmentFeedback().isBlank())
            drawFeedback(context,view.recruitmentFeedback(),left+16,top+96,298);
        if (view.employed()) context.drawTextWithShadow(textRenderer, Text.literal("Town status: Employed"), left + 190, top + 42, 0x80D080);
        if (specialistScreen()) {
            context.drawTextWithShadow(textRenderer, Text.literal("Level " + view.specialistLevel()), left + 190, top + 58, 0xFFFFFF);
            context.drawTextWithShadow(textRenderer, Text.literal("Home: " + tierLabel(view.homeTier())
                    + "  |  Work: " + tierLabel(view.workplaceTier())), left + 16, top + 84, 0xD0D0D0);
            if(!store&&"Blacksmith".equals(view.specialist())&&!view.repairFeedback().isBlank())
                drawFeedback(context,view.repairFeedback(),left+16,top+166,298);
            if(!store&&"Scholar".equals(view.specialist())&&!view.studyFeedback().isBlank())
                drawFeedback(context,view.studyFeedback(),left+16,top+166,298);
            if (store) context.drawCenteredTextWithShadow(textRenderer, Text.literal("No store offers available yet"), width / 2, top + 150, 0xC0C0C0);
            else if (view.research().isEmpty() && !"Blacksmith".equals(view.specialist()) && !"Scholar".equals(view.specialist())) context.drawCenteredTextWithShadow(textRenderer,
                    Text.literal("No speciality services available yet"), width / 2, top + 150, 0xC0C0C0);
        }
        super.render(context, mouseX, mouseY, delta);
    }

    private void drawFeedback(DrawContext context,String feedback,int x,int y,int maxWidth){
        var lines=textRenderer.wrapLines(Text.literal(feedback),maxWidth);
        for(int i=0;i<Math.min(3,lines.size());i++)
            context.drawTextWithShadow(textRenderer,lines.get(i),x,y+i*11,0xE0C080);
    }
}
