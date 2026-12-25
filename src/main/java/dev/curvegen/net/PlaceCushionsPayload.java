package dev.curvegen.net;

import dev.curvegen.CurveGen;
import dev.curvegen.PlacedCushion;
import dev.curvegen.core.Message;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;

public record PlaceCushionsPayload(BlockPos origin, List<PlacedCushion> cushions, boolean replace)
        implements CustomPacketPayload {
    public static final int MAX_PER_BATCH = 2500;
    public static final CustomPacketPayload.Type<PlaceCushionsPayload> ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(CurveGen.MOD_ID, "place_cushions"));
    public static final StreamCodec<FriendlyByteBuf, PlaceCushionsPayload> CODEC =
            StreamCodec.ofMember(PlaceCushionsPayload::write, PlaceCushionsPayload::read);

    private void write(FriendlyByteBuf buf) {
        buf.writeBlockPos(origin);
        buf.writeBoolean(replace);
        buf.writeVarInt(cushions.size());
        for (PlacedCushion c : cushions) {
            buf.writeBlockPos(c.cell());
            buf.writeByte(c.height());
            buf.writeByte(c.side() == null ? -1 : c.side().get3DDataValue());
            buf.writeByte(c.color().getId());
        }
    }

    private static PlaceCushionsPayload read(FriendlyByteBuf buf) {
        BlockPos origin = buf.readBlockPos();
        boolean replace = buf.readBoolean();
        int n = buf.readVarInt();
        if (n < 0 || n > MAX_PER_BATCH)
            throw new IllegalArgumentException(
                    Message.of("curvegen.diagnostic.batch_size", n).toString());
        List<PlacedCushion> cushions = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            BlockPos cell = buf.readBlockPos();
            int height = buf.readByte() & 15, side = buf.readByte();
            cushions.add(new PlacedCushion(
                    cell, height, side < 0 ? null : Direction.from3DDataValue(side), DyeColor.byId(buf.readByte())));
        }
        return new PlaceCushionsPayload(origin, cushions, replace);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
