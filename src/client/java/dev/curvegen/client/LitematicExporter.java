package dev.curvegen.client;

import static dev.curvegen.client.Lang.tr;

import dev.curvegen.PlacedCushion;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.Cushions2D.Cushion;
import dev.curvegen.core.Layout;
import dev.curvegen.core.LitematicBits;
import dev.curvegen.core.Solver;
import dev.curvegen.core.paint.Painted;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class LitematicExporter {
    private LitematicExporter() {}

    private static final int SCHEMATIC_VERSION = 6, SUB_VERSION = 1;

    public static Path export(
            Solver.Result r, int depth, Painted painted, DyeColor cushion, String baseName, String author)
            throws IOException {
        Layout layout = Layout.of(r);
        int d = Math.max(1, depth);
        boolean floor = r.floor();
        int sx = layout.width(), sy = floor ? d : layout.height(), sz = floor ? layout.height() : d;
        List<PlacedCushion> cushions = new ArrayList<>();
        Direction forward = floor ? Direction.NORTH : Direction.SOUTH;
        PaintBlocks.Resolved paint = painted == null
                ? null
                : PaintBlocks.resolve(painted, PaintBlocks.viewer(Direction.EAST, floor ? forward : Direction.UP));
        for (int k = 0; k < d; k++)
            for (Cushion c : PaintBlocks.cushions2D(r, k, painted))
                cushions.add(new PlacedCushion(
                        new BlockPos(c.i() - layout.left(), c.y() / 16 - layout.bottom(), k),
                        c.y() % 16,
                        c.side() == 0 ? null : c.side() > 0 ? Direction.EAST : Direction.WEST,
                        PaintBlocks.cushionColor(r, c, k, painted, paint, BlockChoices.CHOICE, cushion)));
        Region region = new Region(BlockPos.ZERO, new BlockPos(sx - 1, sy - 1, sz - 1), cushions);
        for (Layout.Cell c : layout.cells())
            for (int k = 0; k < d; k++) {
                BlockState st = PaintBlocks.state2D(
                        r, c.cell() % r.nx(), c.cell() / r.nx(), k, d, Direction.EAST, forward, painted, paint);
                if (st != null) region.set(c.x(), floor ? k : c.y(), floor ? layout.height() - 1 - c.y() : k, st);
            }
        return region.write(baseName, author);
    }

    public static Path export(
            List<EditShape.Placed> blocks, List<PlacedCushion> cushions, String baseName, String author)
            throws IOException {
        BlockPos lo = new BlockPos(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE),
                hi = new BlockPos(Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE);
        for (EditShape.Placed p : blocks) {
            BlockPos at = new BlockPos(p.dx(), p.dy(), p.dz());
            lo = BlockPos.min(lo, at);
            hi = BlockPos.max(hi, at);
        }
        Region region = new Region(lo, hi, cushions);
        for (EditShape.Placed p : blocks) region.set(p.dx(), p.dy(), p.dz(), p.state());
        return region.write(baseName, author);
    }

    private static final class Region {
        final BlockPos lo;
        final int sx, sy, sz;
        final int[] values;
        final ListTag entities = new ListTag();
        final List<BlockState> palette = new ArrayList<>();
        final Map<BlockState, Integer> index = new HashMap<>();
        int total;

        Region(BlockPos lo, BlockPos hi, List<PlacedCushion> cushions) {
            for (PlacedCushion c : cushions) {
                lo = BlockPos.min(lo, c.cell());
                hi = BlockPos.max(hi, c.cell());
            }
            this.lo = lo;
            sx = hi.getX() - lo.getX() + 1;
            sy = hi.getY() - lo.getY() + 1;
            sz = hi.getZ() - lo.getZ() + 1;
            for (PlacedCushion c : cushions)
                entities.add(c.offset(lo.multiply(-1)).save());
            values = new int[Math.multiplyExact(Math.multiplyExact(sx, sy), sz)];
            BlockState air = Blocks.AIR.defaultBlockState();
            palette.add(air);
            index.put(air, 0);
        }

        void set(int x, int y, int z, BlockState st) {
            int cell = ((y - lo.getY()) * sz + z - lo.getZ()) * sx + x - lo.getX();
            values[cell] = index.computeIfAbsent(st, s -> {
                palette.add(s);
                return palette.size() - 1;
            });
            total++;
        }

        Path write(String baseName, String author) throws IOException {
            int volume = values.length;
            int bits = LitematicBits.bitsFor(palette.size());

            ListTag paletteNbt = new ListTag();
            for (BlockState st : palette) paletteNbt.add(NbtUtils.writeBlockState(st));

            CompoundTag region = new CompoundTag();
            region.put("Position", vec(0, 0, 0));
            region.put("Size", vec(sx, sy, sz));
            region.put("BlockStatePalette", paletteNbt);
            region.put("BlockStates", new LongArrayTag(LitematicBits.pack(values, bits)));
            region.put("TileEntities", new ListTag());
            region.put("Entities", entities);
            region.put("PendingBlockTicks", new ListTag());
            region.put("PendingFluidTicks", new ListTag());

            long now = System.currentTimeMillis();
            CompoundTag meta = new CompoundTag();
            meta.putString("Name", baseName);
            meta.putString("Author", author);
            meta.putString("Description", tr("curvegen.export.description"));
            meta.putInt("RegionCount", 1);
            meta.putInt("TotalVolume", volume);
            meta.putInt("TotalBlocks", total);
            meta.putLong("TimeCreated", now);
            meta.putLong("TimeModified", now);
            meta.put("EnclosingSize", vec(sx, sy, sz));

            CompoundTag regions = new CompoundTag();
            regions.put(baseName, region);

            CompoundTag root = new CompoundTag();
            root.putInt(
                    "MinecraftDataVersion",
                    SharedConstants.getCurrentVersion().dataVersion().version());
            root.putInt("Version", SCHEMATIC_VERSION);
            root.putInt("SubVersion", SUB_VERSION);
            root.put("Metadata", meta);
            root.put("Regions", regions);

            Path dir = CurveGenClient.platform.gameDir().resolve("schematics");
            Files.createDirectories(dir);
            Path file = dir.resolve(baseName + ".litematic");
            NbtIo.writeCompressed(root, file);
            return file;
        }
    }

    public static String defaultName(String kind) {
        return "curvegen_" + kind + "_"
                + LocalDateTime.now(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
    }

    private static CompoundTag vec(int x, int y, int z) {
        CompoundTag c = new CompoundTag();
        c.putInt("x", x);
        c.putInt("y", y);
        c.putInt("z", z);
        return c;
    }
}
