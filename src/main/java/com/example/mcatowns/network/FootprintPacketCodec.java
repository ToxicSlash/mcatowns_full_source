package com.example.mcatowns.network;

import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** Lossless bounded map geometry. Compact relative coordinates where possible,
 * with an absolute fallback for wide or unusual existing shapes. */
public final class FootprintPacketCodec {
    private static final int MAX_CELLS = 2048;
    private FootprintPacketCodec() { }

    public static void write(PacketByteBuf buf, List<BlockPos> cells) {
        int size = cells.size();
        if (size > MAX_CELLS) throw new IllegalArgumentException("Footprint exceeds cell limit");
        buf.writeVarInt(size);
        if (size == 0) return;
        BlockPos origin = cells.get(0);
        int mode = 1;
        for (BlockPos pos : cells) {
            long x = (long) pos.getX() - origin.getX(), y = (long) pos.getY() - origin.getY(),
                    z = (long) pos.getZ() - origin.getZ();
            if (!fits(x, 32767) || !fits(y, 32767) || !fits(z, 32767)) { mode = 0; break; }
            if (!fits(x, 127) || !fits(y, 127) || !fits(z, 127)) mode = 2;
        }
        buf.writeByte(mode);
        if (mode != 0) buf.writeBlockPos(origin);
        for (BlockPos pos : cells) {
            if (mode == 0) buf.writeBlockPos(pos);
            else if (mode == 1) {
                buf.writeByte(pos.getX() - origin.getX());
                buf.writeByte(pos.getY() - origin.getY());
                buf.writeByte(pos.getZ() - origin.getZ());
            } else {
                buf.writeShort(pos.getX() - origin.getX());
                buf.writeShort(pos.getY() - origin.getY());
                buf.writeShort(pos.getZ() - origin.getZ());
            }
        }
    }

    public static List<BlockPos> read(PacketByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_CELLS) throw new IllegalArgumentException("Invalid footprint cell count");
        if (count == 0) return List.of();
        int mode = buf.readUnsignedByte();
        if (mode > 2) throw new IllegalArgumentException("Invalid footprint coordinate format");
        BlockPos origin = mode == 0 ? BlockPos.ORIGIN : buf.readBlockPos();
        List<BlockPos> cells = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            cells.add(switch (mode) {
                case 0 -> buf.readBlockPos();
                case 1 -> origin.add(buf.readByte(), buf.readByte(), buf.readByte());
                case 2 -> origin.add(buf.readShort(), buf.readShort(), buf.readShort());
                default -> throw new IllegalArgumentException("Unknown coordinate format");
            });
        }
        return List.copyOf(cells);
    }

    private static boolean fits(long value, int max) {
        return value >= -max - 1L && value <= max;
    }
}
