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

record AxiomPlan(List<Change> changes, int cleared, int masked) {
    record Change(BlockPos pos, BlockState before, BlockState after) {}

    static AxiomPlan make(
            EditShape.Content shape,
            BlockPos origin,
            boolean replace,
            boolean carve,
            Function<BlockPos, BlockState> world,
            Predicate<BlockPos> allowed) {
        List<Change> changes = new ArrayList<>();
        int masked = 0;
        if (carve) {
            for (BlockPos offset : shape.carve()) {
                BlockPos pos = origin.offset(offset);
                BlockState before = world.apply(pos);
                if (before.isAir()) continue;
                if (allowed.test(pos)) changes.add(new Change(pos, before, Blocks.AIR.defaultBlockState()));
                else masked++;
            }
        }
        int cleared = changes.size();
        for (EditShape.Placed block : shape.blocks()) {
            BlockPos pos = origin.offset(block.dx(), block.dy(), block.dz());
            BlockState before = world.apply(pos);
            if (before == block.state() || !replace && !Hologram.free(before)) continue;
            if (allowed.test(pos)) changes.add(new Change(pos, before, block.state()));
            else masked++;
        }
        return new AxiomPlan(changes, cleared, masked);
    }
}
