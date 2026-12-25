package dev.curvegen.startup;

import dev.curvegen.PlacedCushion;
import dev.curvegen.client.CushionOptions;
import dev.curvegen.client.LitematicExporter;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.LitematicBits;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.ShapeSettings.CushionLevel;
import dev.curvegen.core.ShapeSettings.EllipseMode;
import dev.curvegen.core.ShapeSettings.Gen;
import dev.curvegen.core.Solver;
import dev.curvegen.core.edit.Orient;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.TagValueInput;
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
        s.cushionColor = ShapeSettings.MATCH_BLOCKS;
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

    static Path export(Gen gen, CushionLevel level) {
        ShapeSettings s = new ShapeSettings();
        choose(s, gen, level);
        try {
            return LitematicExporter.export(Solver.run(s), s.depth, null, CushionOptions.color(s), "menu", "startup");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void checkExport(ServerPlayer player, Path file, int reach) {
        ServerLevel level = player.level();
        CompoundTag root;
        try {
            root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        CompoundTag regions = root.getCompoundOrEmpty("Regions");
        CompoundTag region =
                regions.getCompoundOrEmpty(regions.keySet().iterator().next());
        List<Cushion> saved = region.getListOrEmpty("Entities")
                .compoundStream()
                .map(tag -> TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag))
                .map(tag -> EntityType.loadEntityRecursive(tag, level, EntitySpawnReason.LOAD, EntityProcessor.NOP))
                .map(Cushion.class::cast)
                .toList();
        List<Cushion> placed = level.getEntitiesOfClass(Cushion.class, new AABB(player.blockPosition()).inflate(reach));
        Vec3 from = corner(saved), to = corner(placed);
        if (!spots(saved, from).equals(spots(placed, to)))
            throw new IllegalStateException(file + " has " + spots(saved, from) + " instead of " + spots(placed, to));
        checkBlocks(level, BlockPos.containing(to.subtract(from).add(0.5)), region, player.getBlockY());
    }

    private static void checkBlocks(ServerLevel level, BlockPos origin, CompoundTag region, int ground) {
        List<BlockState> palette = region.getListOrEmpty("BlockStatePalette")
                .compoundStream()
                .map(tag -> NbtUtils.readBlockState(BuiltInRegistries.BLOCK, tag))
                .toList();
        long[] states = region.getLongArray("BlockStates").orElseThrow();
        CompoundTag size = region.getCompoundOrEmpty("Size");
        int bits = LitematicBits.bitsFor(palette.size()), cell = 0;
        for (int y = 0; y < size.getIntOr("y", 0); y++)
            for (int z = 0; z < size.getIntOr("z", 0); z++)
                for (int x = 0; x < size.getIntOr("x", 0); x++) {
                    BlockState saved = palette.get(LitematicBits.get(states, bits, cell++));
                    BlockState built = level.getBlockState(origin.offset(x, y, z));
                    if (saved != built && !(saved.isAir() && origin.getY() + y < ground))
                        throw new IllegalStateException(
                                "The export has " + saved + " instead of " + built + " at " + x + " " + y + " " + z);
                }
    }

    private static Vec3 corner(List<Cushion> cushions) {
        return new Vec3(
                cushions.stream().mapToDouble(Cushion::getX).min().orElseThrow(),
                cushions.stream().mapToDouble(Cushion::getY).min().orElseThrow(),
                cushions.stream().mapToDouble(Cushion::getZ).min().orElseThrow());
    }

    private static List<String> spots(List<Cushion> cushions, Vec3 corner) {
        return cushions.stream()
                .map(c -> {
                    Vec3 at = c.position().subtract(corner);
                    return String.format(Locale.ROOT, "%.3f %.3f %.3f %s", at.x, at.y, at.z, c.getColor());
                })
                .sorted()
                .toList();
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
