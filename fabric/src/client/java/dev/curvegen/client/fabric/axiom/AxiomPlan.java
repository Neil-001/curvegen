package dev.curvegen.client.fabric.axiom;

import dev.curvegen.client.edit.EditShape;
import dev.curvegen.client.edit.Hologram;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

record AxiomPlan(List<Change> changes, int cleared, int masked, List<Skipped> skipped, int size) {
    static final int MAX_SNAPSHOT = 262144;

    record Change(BlockPos pos, BlockState before, BlockState after) {}

    record Skipped(BlockPos pos, BlockState before, boolean masked) {}

    boolean matches(AxiomPlan fresh, boolean stamped) {
        return stamped ? equals(fresh) : masked == fresh.masked && changes.equals(fresh.changes);
    }

    boolean valid(Function<BlockPos, BlockState> world, Predicate<BlockPos> allowed) {
        for (Change c : changes) {
            if (world.apply(c.pos) != c.before || !allowed.test(c.pos)) return false;
        }
        for (Skipped s : skipped) {
            if (world.apply(s.pos) != s.before || s.masked && allowed.test(s.pos)) return false;
        }
        return true;
    }

    static AxiomPlan make(
            EditShape.Content shape,
            BlockPos origin,
            boolean replace,
            boolean carve,
            Function<BlockPos, BlockState> world,
            Predicate<BlockPos> allowed) {
        int size = shape.blocks().size() + (carve ? shape.carve().size() : 0);
        List<Change> changes = new ArrayList<>();
        List<Skipped> skipped = size <= MAX_SNAPSHOT ? new ArrayList<>() : null;
        int masked = 0;
        if (carve) {
            for (BlockPos offset : shape.carve()) {
                BlockPos pos = origin.offset(offset);
                BlockState before = world.apply(pos);
                boolean wanted = !before.isAir();
                if (wanted && allowed.test(pos)) changes.add(new Change(pos, before, Blocks.AIR.defaultBlockState()));
                else {
                    if (skipped != null) skipped.add(new Skipped(pos, before, wanted));
                    if (wanted) masked++;
                }
            }
        }
        int cleared = changes.size();
        for (EditShape.Placed block : shape.blocks()) {
            if (block.state().isAir()) continue;
            BlockPos pos = origin.offset(block.dx(), block.dy(), block.dz());
            BlockState before = world.apply(pos);
            boolean wanted = before != block.state() && (replace || Hologram.free(before));
            if (wanted && allowed.test(pos)) changes.add(new Change(pos, before, block.state()));
            else {
                if (skipped != null) skipped.add(new Skipped(pos, before, wanted));
                if (wanted) masked++;
            }
        }
        return new AxiomPlan(changes, cleared, masked, skipped == null ? List.of() : skipped, size);
    }
}
