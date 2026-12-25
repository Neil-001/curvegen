package dev.curvegen;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;

final class Cushions {
    private Cushions() {}

    private record Nearby(WeakReference<ServerLevel> level, Map<UUID, CompoundTag> saved) {}

    private static final Map<UUID, Nearby> LAST = new HashMap<>();
    private static final Set<UUID> PLACING = new HashSet<>();

    static void remember(ServerPlayer player, Set<BlockPos> changing, boolean last) {
        ServerLevel level = player.level();
        Nearby nearby = LAST.get(player.getUUID());
        if (PLACING.add(player.getUUID()) || nearby == null || nearby.level.get() != level) {
            nearby = new Nearby(new WeakReference<>(level), new HashMap<>());
            LAST.put(player.getUUID(), nearby);
        }
        if (last) PLACING.remove(player.getUUID());
        if (changing.isEmpty()) return;
        int reach = CurveGen.MAX_COLUMN + 1;
        AABB area = AABB.of(BoundingBox.encapsulatingPositions(changing).orElseThrow());
        for (Cushion cushion : level.getEntitiesOfClass(Cushion.class, area.inflate(1, reach, 1))) {
            if (BlockPos.betweenClosedStream(cushion.getBoundingBox().inflate(1, reach, 1))
                    .noneMatch(changing::contains)) continue;
            TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
            cushion.saveWithoutId(out);
            nearby.saved.putIfAbsent(cushion.getUUID(), out.buildResult());
        }
    }

    static void restore(ServerPlayer player) {
        ServerLevel level = player.level();
        Nearby nearby = LAST.remove(player.getUUID());
        if (nearby == null || nearby.level.get() != level) return;
        List<Cushion> broken = new ArrayList<>();
        nearby.saved.forEach((id, tag) -> {
            if (level.getEntity(id) != null) return;
            Cushion cushion = new Cushion(EntityTypes.CUSHION, level);
            cushion.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
            if (level.isLoaded(cushion.blockPosition())
                    && cushion.survives()
                    && level.getEntitiesOfClass(Cushion.class, cushion.getBoundingBox())
                            .isEmpty()) broken.add(cushion);
        });
        broken.forEach(level::addFreshEntity);
    }
}
