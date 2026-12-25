package dev.curvegen.startup;

import dev.curvegen.PlacedCushion;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.ShapeSettings.CushionLevel;
import dev.curvegen.core.ShapeSettings.EllipseMode;
import dev.curvegen.core.ShapeSettings.Gen;
import dev.curvegen.core.edit.Orient;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class CushionBuilder {
    private CushionBuilder() {}

    static void choose(ShapeSettings s, Gen gen, CushionLevel level) {
        s.gen = gen;
        s.eMode = EllipseMode.OUTWARDS;
        s.e3Mode = EllipseMode.OUTWARDS;
        s.e3W = s.e3H = s.e3D = 35;
        s.floor = false;
        s.depth = 2;
        s.cushions = true;
        s.cushionLevel = level;
    }

    static EditShape.Content shape(Gen gen, CushionLevel level) {
        ShapeSettings s = new ShapeSettings();
        choose(s, gen, level);
        EditShape shape = EditShape.of(s);
        Orient at = new Orient(Orient.EAST, Orient.UP, Orient.SOUTH);
        return shape.build(shape.solve(s, at, () -> false), at);
    }

    static void build(ServerPlayer player, BlockPos origin, EditShape.Content shape, boolean temporary) {
        if (!temporary) placeBlocks(player.level(), origin, shape);
        for (PlacedCushion relative : shape.cushions()) {
            PlacedCushion c = relative.offset(origin);
            BlockHitResult click = temporary ? onTemporaryBlock(player, c) : onFinishedBlock(player, c);
            ItemStack item = new ItemStack(Items.CUSHION.pick(c.color()));
            player.setItemInHand(InteractionHand.MAIN_HAND, item);
            if (!item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, click))
                    .consumesAction()) throw new IllegalStateException("The item can't place " + c);
        }
        if (temporary) placeBlocks(player.level(), origin, shape);
    }

    static void clear(ServerLevel level, BlockPos middle, int reach) {
        clearCushions(level, middle, reach);
        for (BlockPos p : BlockPos.betweenClosed(middle.offset(-reach, 0, -reach), middle.offset(reach, reach, reach)))
            if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    static void clearCushions(ServerLevel level, BlockPos middle, int reach) {
        level.getEntitiesOfClass(Cushion.class, new AABB(middle).inflate(reach)).forEach(Cushion::discard);
    }

    static void bury(ServerLevel level, BlockPos origin, EditShape.Content shape) {
        for (PlacedCushion c : shape.cushions())
            for (BlockPos cell : BlockPos.betweenClosed(c.offset(origin).box()))
                if (level.getBlockState(cell).isAir())
                    level.setBlock(cell, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static void placeBlocks(ServerLevel level, BlockPos origin, EditShape.Content shape) {
        for (EditShape.Placed p : shape.blocks())
            level.setBlock(origin.offset(p.dx(), p.dy(), p.dz()), p.state(), Block.UPDATE_ALL);
    }

    private static BlockHitResult onFinishedBlock(ServerPlayer player, PlacedCushion c) {
        for (int x = 1; x < 32; x += 2)
            for (int z = 1; z < 32; z += 2) {
                BlockHitResult hit = lookDown(player, c, x / 32.0, z / 32.0);
                if (hit != null) return hit;
            }
        throw new IllegalStateException("Nothing to click under " + c);
    }

    private static BlockHitResult onTemporaryBlock(ServerPlayer player, PlacedCushion c) {
        List<BlockState> blocks = Stream.of(
                        Blocks.STONE,
                        Blocks.CARPET.white(),
                        Blocks.IRON_TRAPDOOR,
                        Blocks.LARGE_AMETHYST_BUD,
                        Blocks.SOUL_CAMPFIRE,
                        Blocks.STONECUTTER,
                        Blocks.CONDUIT,
                        Blocks.END_PORTAL_FRAME,
                        Blocks.DIRT_PATH)
                .map(b -> b.defaultBlockState().trySetValue(BlockStateProperties.LIT, false))
                .collect(Collectors.toList());
        for (int n : BlockStateProperties.LAYERS.getPossibleValues())
            blocks.add(Blocks.SNOW.defaultBlockState().setValue(BlockStateProperties.LAYERS, n));
        for (BlockState block : blocks) {
            player.level().setBlock(c.holder(), block, Block.UPDATE_CLIENTS);
            BlockHitResult hit = lookDown(player, c, 0.5, 0.5);
            if (hit != null) return hit;
        }
        throw new IllegalStateException("No temporary block is the right height for " + c);
    }

    private static BlockHitResult lookDown(ServerPlayer player, PlacedCushion c, double x, double z) {
        double y = c.position().y;
        Vec3 at = new Vec3(c.cell().getX() + x, y, c.cell().getZ() + z);
        BlockHitResult hit = player.level()
                .clip(new ClipContext(
                        at.add(0, 1 / 64.0, 0),
                        at.add(0, -1 / 64.0, 0),
                        ClipContext.Block.OUTLINE,
                        ClipContext.Fluid.NONE,
                        player));
        return hit.getType() == HitResult.Type.BLOCK
                        && hit.getDirection() == Direction.UP
                        && !hit.isInside()
                        && hit.getBlockPos().equals(c.holder())
                        && Math.abs(hit.getLocation().y - y) < 1e-6
                ? hit
                : null;
    }
}
