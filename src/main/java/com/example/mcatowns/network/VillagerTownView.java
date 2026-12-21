package com.example.mcatowns.network;

import net.minecraft.network.PacketByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record VillagerTownView(
        UUID villagerId,
        String name,
        int hearts,
        String specialist,
        boolean introductionsComplete,
        boolean employed,
        boolean canInvite,
        int recruitmentCost,
        List<ResearchOption> research,
        int specialistLevel,
        int homeTier,
        int workplaceTier,
        String repairItemId,
        int repairDamage,
        int repairCost,
        boolean repairEligible,
        String studyInputId,
        String studyOutputId,
        int studyEssenceCost,
        boolean studyEligible,
        String recruitmentPhase,
        String registrationRequirement,
        long remainingTicks,
        String recruitmentFeedback,
        String repairFeedback,
        String studyFeedback
) {
    public VillagerTownView(UUID villagerId,String name,int hearts,String specialist,boolean introductionsComplete,
                            boolean employed,boolean canInvite,int recruitmentCost,List<ResearchOption> research,
                            int specialistLevel,int homeTier,int workplaceTier,String repairItemId,int repairDamage,
                            int repairCost,boolean repairEligible,String studyInputId,String studyOutputId,
                            int studyEssenceCost,boolean studyEligible,String recruitmentPhase,
                            String registrationRequirement,long remainingTicks) {
        this(villagerId,name,hearts,specialist,introductionsComplete,employed,canInvite,recruitmentCost,research,
                specialistLevel,homeTier,workplaceTier,repairItemId,repairDamage,repairCost,repairEligible,
                studyInputId,studyOutputId,studyEssenceCost,studyEligible,recruitmentPhase,registrationRequirement,remainingTicks,
                "","","");
    }
    public VillagerTownView(UUID villagerId,String name,int hearts,String specialist,boolean introductionsComplete,
                            boolean employed,boolean canInvite,int recruitmentCost,List<ResearchOption> research,
                            int specialistLevel,int homeTier,int workplaceTier) {
        this(villagerId,name,hearts,specialist,introductionsComplete,employed,canInvite,recruitmentCost,research,
                specialistLevel,homeTier,workplaceTier,"",0,0,false,"","",0,false,"","",0);
    }
    public VillagerTownView(UUID villagerId,String name,int hearts,String specialist,boolean introductionsComplete,
                            boolean employed,boolean canInvite,int recruitmentCost,List<ResearchOption> research,
                            int specialistLevel,int homeTier,int workplaceTier,String repairItemId,int repairDamage,
                            int repairCost,boolean repairEligible,String studyInputId,String studyOutputId,
                            int studyEssenceCost,boolean studyEligible) {
        this(villagerId,name,hearts,specialist,introductionsComplete,employed,canInvite,recruitmentCost,research,
                specialistLevel,homeTier,workplaceTier,repairItemId,repairDamage,repairCost,repairEligible,
                studyInputId,studyOutputId,studyEssenceCost,studyEligible,"","",0);
    }
    public void write(PacketByteBuf buf) {
        buf.writeUuid(villagerId);
        buf.writeString(name, 64);
        buf.writeVarInt(hearts);
        buf.writeString(specialist, 32);
        buf.writeBoolean(introductionsComplete);
        buf.writeBoolean(employed);
        buf.writeBoolean(canInvite);
        buf.writeVarInt(recruitmentCost);
        buf.writeCollection(research, (packet, option) -> option.write(packet));
        buf.writeVarInt(specialistLevel);
        buf.writeVarInt(homeTier);
        buf.writeVarInt(workplaceTier);
        buf.writeString(repairItemId,256);
        buf.writeVarInt(repairDamage);
        buf.writeVarInt(repairCost);
        buf.writeBoolean(repairEligible);
        buf.writeString(studyInputId,256);
        buf.writeString(studyOutputId,256);
        buf.writeVarInt(studyEssenceCost);
        buf.writeBoolean(studyEligible);
        buf.writeString(recruitmentPhase,32);
        buf.writeString(registrationRequirement,32);
        buf.writeVarLong(Math.max(0,Math.min(72_000L,remainingTicks)));
        buf.writeString(recruitmentFeedback,256);
        buf.writeString(repairFeedback,256);
        buf.writeString(studyFeedback,256);
    }

    public static VillagerTownView read(PacketByteBuf buf) {
        UUID id = buf.readUuid();
        String name = buf.readString(64);
        int hearts = buf.readVarInt();
        String specialist = buf.readString(32);
        boolean introduced = buf.readBoolean(), employed = buf.readBoolean(), invite = buf.readBoolean();
        int cost = buf.readVarInt();
        int size = buf.readVarInt();
        if (size < 0 || size > 64) throw new IllegalArgumentException("Invalid specialist research count");
        List<ResearchOption> research = new ArrayList<>(size);
        for (int i = 0; i < size; i++) research.add(ResearchOption.read(buf));
        // Append-only extension; older snapshots remain readable.
        int level = employed && !specialist.isBlank() ? 1 : 0, home = 0, workplace = 0;
        if (buf.isReadable()) {
            level = Math.max(0, buf.readVarInt());
            home = Math.max(0, Math.min(3, buf.readVarInt()));
            workplace = Math.max(0, Math.min(3, buf.readVarInt()));
        }
        String repairItem="";
        int damage=0,repairCost=0;
        boolean repairEligible=false;
        if(buf.isReadable()){
            repairItem=buf.readString(256);
            damage=Math.max(0,buf.readVarInt());
            repairCost=Math.max(0,buf.readVarInt());
            repairEligible=buf.readBoolean();
        }
        String studyInput="",studyOutput="";
        int essence=0;
        boolean studyEligible=false;
        if(buf.isReadable()){
            studyInput=buf.readString(256);
            studyOutput=buf.readString(256);
            essence=Math.max(0,buf.readVarInt());
            studyEligible=buf.readBoolean();
        }
        String phase="",requirement="";
        long remaining=0;
        if(buf.isReadable()){
            phase=buf.readString(32);
            requirement=buf.readString(32);
            remaining=Math.max(0,Math.min(72_000L,buf.readVarLong()));
        }
        String recruitmentFeedback="",repairFeedback="",studyFeedback="";
        if(buf.isReadable()){
            recruitmentFeedback=buf.readString(256);
            repairFeedback=buf.readString(256);
            studyFeedback=buf.readString(256);
        }
        return new VillagerTownView(id, name, hearts, specialist, introduced, employed, invite,
                cost, List.copyOf(research), level, home, workplace,repairItem,damage,repairCost,repairEligible,
                studyInput,studyOutput,essence,studyEligible,phase,requirement,remaining,
                recruitmentFeedback,repairFeedback,studyFeedback);
    }

    public record ResearchOption(String id, String name, boolean unlocked, int scraps, int essence,
                                 int currency, int tokens) {
        void write(PacketByteBuf buf) {
            buf.writeString(id, 64); buf.writeString(name, 64); buf.writeBoolean(unlocked);
            buf.writeVarInt(scraps); buf.writeVarInt(essence); buf.writeVarInt(currency); buf.writeVarInt(tokens);
        }
        static ResearchOption read(PacketByteBuf buf) {
            return new ResearchOption(buf.readString(64), buf.readString(64), buf.readBoolean(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
        }
    }
}
