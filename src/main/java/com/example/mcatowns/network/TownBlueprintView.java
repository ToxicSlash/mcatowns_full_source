package com.example.mcatowns.network;

import com.example.mcatowns.town.TownRank;
import com.example.mcatowns.town.TownBuildingCategory;
import com.example.mcatowns.town.InfrastructureType;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record TownBlueprintView(
        boolean founding,
        String name,
        String playerRank,
        TownRank rank,
        int prosperity,
        int prosperityBase,
        List<InfrastructureEntry> infrastructure,
        int happiness,
        int population,
        int populationCapacity,
        int food,
        int foodCapacity,
        int buildings,
        int specialists,
        int taxRate,
        boolean canManage,
        boolean canRemove,
        BlockPos anchorPos,
        BlockPos centerPos,
        BlockPos playerPos,
        boolean hasCrown,
        int blueprintScraps,
        List<BuildingEntry> detectedBuildings,
        String inspectionType,
        boolean inspectionPassed,
        List<RequirementLine> inspectionCost,
        List<RequirementLine> inspectionFurniture,
        List<BuildingOption> buildingOptions,
        List<String> rankChecklist,
        List<ResidentEntry> residents,
        List<BuildingEntry> registeredBuildings,
        String requestName,
        String requestType,
        long requestDueDay,
        int requestProsperity,
        int requestTokens,
        List<String> requestRequirements,
        String eventName,
        String eventKind,
        long eventUntilDay,
        long festivalReadyDay,
        boolean tradingPostLinked,
        int tradingPostBuildings,
        String lastWanderingCaravanType,
        long nextWanderingCaravanDay
) {
    public void write(PacketByteBuf buf) { write(buf, false); }

    public void writeCompact(PacketByteBuf buf) { write(buf, true); }

    private void write(PacketByteBuf buf, boolean compact) {
        buf.writeBoolean(founding);
        buf.writeString(name, 64);
        buf.writeString(playerRank, 32);
        buf.writeEnumConstant(rank);
        buf.writeVarInt(prosperity);
        buf.writeVarInt(prosperityBase);
        buf.writeCollection(infrastructure, (packet, entry) -> entry.write(packet));
        buf.writeVarInt(happiness);
        buf.writeVarInt(population);
        buf.writeVarInt(populationCapacity);
        buf.writeVarInt(food);
        buf.writeVarInt(foodCapacity);
        buf.writeVarInt(buildings);
        buf.writeVarInt(specialists);
        buf.writeVarInt(taxRate);
        buf.writeBoolean(canManage);
        buf.writeBoolean(canRemove);
        buf.writeBlockPos(anchorPos);
        buf.writeBlockPos(centerPos);
        buf.writeBlockPos(playerPos);
        buf.writeBoolean(hasCrown);
        buf.writeVarInt(blueprintScraps);
        buf.writeCollection(detectedBuildings, (packet, building) -> building.write(packet, compact));
        buf.writeString(inspectionType, 64);
        buf.writeBoolean(inspectionPassed);
        buf.writeCollection(inspectionCost, (packet, line) -> line.write(packet));
        buf.writeCollection(inspectionFurniture, (packet, line) -> line.write(packet));
        buf.writeCollection(buildingOptions, (packet, option) -> option.write(packet));
        buf.writeCollection(rankChecklist, (packet, line) -> packet.writeString(line, 128));
        buf.writeCollection(residents, (packet, resident) -> resident.write(packet));
        buf.writeCollection(registeredBuildings, (packet, building) -> building.write(packet, compact));
        buf.writeString(requestName, 64);
        buf.writeString(requestType, 32);
        buf.writeLong(requestDueDay);
        buf.writeVarInt(requestProsperity);
        buf.writeVarInt(requestTokens);
        buf.writeCollection(requestRequirements, (packet, line) -> packet.writeString(line, 128));
        buf.writeString(eventName, 64);
        buf.writeString(eventKind, 32);
        buf.writeLong(eventUntilDay);
        buf.writeLong(festivalReadyDay);
        buf.writeBoolean(tradingPostLinked);
        buf.writeVarInt(tradingPostBuildings);
        buf.writeString(lastWanderingCaravanType, 32);
        buf.writeLong(nextWanderingCaravanDay);
    }

    public static TownBlueprintView read(PacketByteBuf buf) { return read(buf, false); }

    public static TownBlueprintView readCompact(PacketByteBuf buf) { return read(buf, true); }

    private static TownBlueprintView read(PacketByteBuf buf, boolean compact) {
        return new TownBlueprintView(
                buf.readBoolean(),
                buf.readString(64),
                buf.readString(32),
                buf.readEnumConstant(TownRank.class),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readCollection(ArrayList::new, InfrastructureEntry::read),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readBlockPos(),
                buf.readBlockPos(),
                buf.readBlockPos(),
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readCollection(ArrayList::new, packet -> BuildingEntry.read(packet, compact)),
                buf.readString(64),
                buf.readBoolean(),
                buf.readCollection(ArrayList::new, RequirementLine::read),
                buf.readCollection(ArrayList::new, RequirementLine::read),
                buf.readCollection(ArrayList::new, BuildingOption::read),
                buf.readCollection(ArrayList::new, packet -> packet.readString(128)),
                buf.readCollection(ArrayList::new, ResidentEntry::read),
                buf.readCollection(ArrayList::new, packet -> BuildingEntry.read(packet, compact)),
                buf.readString(64),
                buf.readString(32),
                buf.readLong(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readCollection(ArrayList::new, packet -> packet.readString(128)),
                buf.readString(64),
                buf.readString(32),
                buf.readLong(),
                buf.readLong(),
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readString(32),
                buf.readLong()
        );
    }

    public record BuildingOption(
            String id,
            String name,
            TownBuildingCategory category,
            String description,
            boolean unlocked,
            int tokens,
            int currency,
            int prosperity,
            String icon,
            boolean legacy
    ) {
        void write(PacketByteBuf buf) {
            buf.writeString(id, 64);
            buf.writeString(name, 64);
            buf.writeEnumConstant(category);
            buf.writeString(description, 256);
            buf.writeBoolean(unlocked);
            buf.writeVarInt(tokens);
            buf.writeVarInt(currency);
            buf.writeVarInt(prosperity);
            buf.writeString(icon, 64);
            buf.writeBoolean(legacy);
        }

        static BuildingOption read(PacketByteBuf buf) {
            return new BuildingOption(buf.readString(64), buf.readString(64),
                    buf.readEnumConstant(TownBuildingCategory.class), buf.readString(256),
                    buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readString(64), buf.readBoolean());
        }
    }

    public record ResidentEntry(
            UUID id,
            String name,
            int happiness,
            String occupation,
            String specialistType,
            String homeBuildingName,
            UUID assignedBuildingId,
            String assignedBuildingName,
            String status,
            boolean guard
    ) {
        void write(PacketByteBuf buf) {
            buf.writeUuid(id);
            buf.writeString(name, 64);
            buf.writeVarInt(happiness);
            buf.writeString(occupation, 64);
            buf.writeString(specialistType, 32);
            buf.writeString(homeBuildingName, 64);
            buf.writeUuid(assignedBuildingId);
            buf.writeString(assignedBuildingName, 64);
            buf.writeString(status, 32);
            buf.writeBoolean(guard);
        }

        static ResidentEntry read(PacketByteBuf buf) {
            return new ResidentEntry(
                    buf.readUuid(),
                    buf.readString(64),
                    buf.readVarInt(),
                    buf.readString(64),
                    buf.readString(32),
                    buf.readString(64),
                    buf.readUuid(),
                    buf.readString(64),
                    buf.readString(32),
                    buf.readBoolean()
            );
        }

        public boolean specialist() {
            return !specialistType.isBlank();
        }
    }

    public record InfrastructureEntry(InfrastructureType type, int provided, int reserved, int available) {
        void write(PacketByteBuf buf) {
            buf.writeEnumConstant(type);
            buf.writeVarInt(provided);
            buf.writeVarInt(reserved);
            buf.writeVarInt(available);
        }

        static InfrastructureEntry read(PacketByteBuf buf) {
            return new InfrastructureEntry(buf.readEnumConstant(InfrastructureType.class), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt());
        }
    }

    public record RequirementLine(String text, int state) {
        void write(PacketByteBuf buf) {
            buf.writeString(text, 128);
            buf.writeVarInt(state);
        }

        static RequirementLine read(PacketByteBuf buf) {
            return new RequirementLine(buf.readString(128), buf.readVarInt());
        }
    }

    public record BuildingEntry(UUID id, String type, String name, BlockPos pos, String icon,
                                BlockPos minPos, BlockPos maxPos, int tier, String status,
                                int output, int workerCount, int workerSlots, int cropState,
                                int staffingPercent, int tierBonus, int furnitureBonus, int synergyBonus,
                                int furnitureCount, int synergyCount,
                                boolean enclosed, List<BlockPos> footprint) {
        public BuildingEntry {
            footprint = List.copyOf(footprint);
        }

        void write(PacketByteBuf buf, boolean compact) {
            buf.writeUuid(id);
            buf.writeString(type, 64);
            buf.writeString(name, 64);
            buf.writeBlockPos(pos);
            buf.writeString(icon, 64);
            buf.writeBlockPos(minPos);
            buf.writeBlockPos(maxPos);
            buf.writeVarInt(tier);
            buf.writeString(status, 32);
            buf.writeVarInt(output);
            buf.writeVarInt(workerCount);
            buf.writeVarInt(workerSlots);
            buf.writeVarInt(cropState);
            buf.writeVarInt(staffingPercent);
            buf.writeVarInt(tierBonus);
            buf.writeVarInt(furnitureBonus);
            buf.writeVarInt(synergyBonus);
            buf.writeVarInt(furnitureCount);
            buf.writeVarInt(synergyCount);
            buf.writeBoolean(enclosed);
            if (compact) FootprintPacketCodec.write(buf, footprint);
            else buf.writeCollection(footprint, PacketByteBuf::writeBlockPos);
        }

        static BuildingEntry read(PacketByteBuf buf, boolean compact) {
            return new BuildingEntry(buf.readUuid(), buf.readString(64), buf.readString(64), buf.readBlockPos(),
                    buf.readString(64), buf.readBlockPos(), buf.readBlockPos(), buf.readVarInt(),
                    buf.readString(32), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readBoolean(), compact ? FootprintPacketCodec.read(buf) : buf.readCollection(ArrayList::new, PacketByteBuf::readBlockPos));
        }
    }
}
