package dev.curvegen;

import dev.curvegen.net.PlaceBlocksPayload;
import dev.curvegen.net.PlaceCushionsPayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CurveGen {
    private CurveGen() {}

    public static final String MOD_ID = "curvegen";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final int MAX_DISTANCE = 512, MAX_COLUMN = 65;

    private static final Map<UUID, List<BlockPos>> RESTORED = new HashMap<>();

    static boolean reaches(ServerPlayer player, BlockPos pos) {
        return player.level().isInWorldBounds(pos)
                && player.level().isLoaded(pos)
                && pos.closerThan(player.blockPosition(), MAX_DISTANCE);
    }

    public static void place(ServerPlayer player, PlaceCushionsPayload payload) {
        Cushions.place(player, payload);
    }

    public static void place(ServerPlayer player, PlaceBlocksPayload payload) {
        if (!player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            if (payload.last())
                player.sendOverlayMessage(
                        Component.translatable("curvegen.placement.permission").withStyle(ChatFormatting.RED));
            return;
        }
        ServerLevel world = player.level();
        int flags = payload.undo() ? Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS : Block.UPDATE_ALL;
        if (!payload.undo()) RESTORED.remove(player.getUUID());
        List<BlockPos> restored =
                payload.undo() ? RESTORED.computeIfAbsent(player.getUUID(), _ -> new ArrayList<>()) : null;
        int skipped = 0;
        Map<BlockPos, BlockState> changing = new LinkedHashMap<>();
        for (int i = 0; i < payload.states().length; i++) {
            BlockPos pos = payload.origin()
                    .offset(payload.offsets()[3 * i], payload.offsets()[3 * i + 1], payload.offsets()[3 * i + 2]);
            if (!reaches(player, pos)) {
                skipped++;
                continue;
            }
            changing.put(pos, Block.stateById(payload.states()[i]));
        }
        if (restored == null) Cushions.remember(player, changing.keySet(), payload.last());
        else {
            Cushions.remove(player);
            restored.addAll(changing.keySet());
        }
        changing.forEach((pos, state) -> world.setBlock(pos, state, flags));
        if (payload.last() && restored != null) {
            RESTORED.remove(player.getUUID());
            for (BlockPos pos : restored) {
                BlockState state = world.getBlockState(pos);
                world.updateNeighborsAt(pos, state.getBlock());
                state.updateIndirectNeighbourShapes(world, pos, Block.UPDATE_ALL);
                state.updateNeighbourShapes(world, pos, Block.UPDATE_ALL);
                state.updateIndirectNeighbourShapes(world, pos, Block.UPDATE_ALL);
            }
            Cushions.restore(player);
        }
        if (payload.last()) {
            String key = payload.undo() ? "curvegen.placement.undone" : "curvegen.placement.placed";
            if (skipped > 0) key += ".skipped";
            player.sendOverlayMessage(Component.translatable(key, payload.total(), skipped));
        }
    }
}
