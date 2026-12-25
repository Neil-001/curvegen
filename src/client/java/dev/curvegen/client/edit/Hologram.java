package dev.curvegen.client.edit;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.curvegen.PlacedCushion;
import dev.curvegen.client.ColorIndex;
import dev.curvegen.core.Message;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class Hologram {
    private record Entry(int dx, int dy, int dz, BlockState state, float[] quads, byte[] sides, int rgb) {}

    private static final float[] NO_QUADS = new float[0];
    private static final byte[] NO_SIDES = new byte[0];

    private record Held(PlacedCushion cushion, Entry holder, Entry box) {}

    private final List<Entry> entries;
    private final List<Held> cushions;
    private final Long2ObjectOpenHashMap<Entry> at = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet cleared = new LongOpenHashSet();
    private final List<BlockPos> carve;
    private final boolean drawn;
    private final int blockLimit;
    public final Message error;

    private List<Entry> toPlace = List.of();
    private List<BlockPos> toBreak = List.of();
    private int cushionsToPlace;
    private List<Entry> placeWet = List.of(), placeDry = List.of();
    private List<BlockPos> breakWet = List.of(), breakDry = List.of();

    public Hologram(EditShape.Content content, int blockLimit) {
        error = content.error();
        this.blockLimit = blockLimit;
        carve = content.carve();
        drawn = content.blocks().size() <= blockLimit;
        List<Entry> out = new ArrayList<>(content.blocks().size());
        Map<BlockState, VoxelShape> shapes = new IdentityHashMap<>();
        LongOpenHashSet cubes = new LongOpenHashSet();
        if (drawn)
            for (EditShape.Placed p : content.blocks()) {
                VoxelShape shape =
                        shapes.computeIfAbsent(p.state(), st -> st.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
                if (Block.isShapeFullBlock(shape)) cubes.add(BlockPos.asLong(p.dx(), p.dy(), p.dz()));
            }
        List<float[]> quads = new ArrayList<>();
        List<Byte> sides = new ArrayList<>();
        for (EditShape.Placed p : content.blocks()) {
            quads.clear();
            sides.clear();
            if (drawn) {
                int x = p.dx(), y = p.dy(), z = p.dz();
                boolean[] hidden = {
                    cubes.contains(BlockPos.asLong(x, y - 1, z)),
                    cubes.contains(BlockPos.asLong(x, y + 1, z)),
                    cubes.contains(BlockPos.asLong(x, y, z - 1)),
                    cubes.contains(BlockPos.asLong(x, y, z + 1)),
                    cubes.contains(BlockPos.asLong(x - 1, y, z)),
                    cubes.contains(BlockPos.asLong(x + 1, y, z))
                };
                for (AABB b : shapes.get(p.state()).toAabbs()) addBox(quads, sides, b, x, y, z, hidden);
            }
            out.add(entry(
                    p.dx(),
                    p.dy(),
                    p.dz(),
                    p.state(),
                    quads,
                    sides,
                    ColorIndex.of(p.state().getBlock(), content.topColours())));
        }
        entries = out;
        if (!content.cushions().isEmpty()) {
            for (Entry e : entries) at.put(BlockPos.asLong(e.dx, e.dy, e.dz), e);
            for (BlockPos p : carve) cleared.add(p.asLong());
        }
        cushions = new ArrayList<>(content.cushions().size());
        for (PlacedCushion c : content.cushions()) {
            quads.clear();
            sides.clear();
            BlockPos cell = c.cell();
            if (drawn) addBox(quads, sides, c.box(), 0, 0, 0, new boolean[6]);
            cushions.add(new Held(
                    c,
                    at.get(c.holder().asLong()),
                    entry(cell.getX(), cell.getY(), cell.getZ(), null, quads, sides, ColorIndex.of(c.color()))));
        }
    }

    private static void addBox(List<float[]> quads, List<Byte> sides, AABB b, int x, int y, int z, boolean[] hidden) {
        float a = (float) (x + b.minX), c = (float) (y + b.minY), d = (float) (z + b.minZ);
        float e = (float) (x + b.maxX), f = (float) (y + b.maxY), g = (float) (z + b.maxZ);
        if (!(hidden[0] && b.minY <= 0)) {
            quads.add(new float[] {a, c, d, e, c, d, e, c, g, a, c, g});
            sides.add((byte) 0);
        }
        if (!(hidden[1] && b.maxY >= 1)) {
            quads.add(new float[] {a, f, d, a, f, g, e, f, g, e, f, d});
            sides.add((byte) 1);
        }
        if (!(hidden[2] && b.minZ <= 0)) {
            quads.add(new float[] {a, c, d, a, f, d, e, f, d, e, c, d});
            sides.add((byte) 2);
        }
        if (!(hidden[3] && b.maxZ >= 1)) {
            quads.add(new float[] {a, c, g, e, c, g, e, f, g, a, f, g});
            sides.add((byte) 3);
        }
        if (!(hidden[4] && b.minX <= 0)) {
            quads.add(new float[] {a, c, d, a, c, g, a, f, g, a, f, d});
            sides.add((byte) 4);
        }
        if (!(hidden[5] && b.maxX >= 1)) {
            quads.add(new float[] {e, c, d, e, f, d, e, f, g, e, c, g});
            sides.add((byte) 5);
        }
    }

    private static Entry entry(int x, int y, int z, BlockState state, List<float[]> quads, List<Byte> sides, int rgb) {
        float[] flat = quads.isEmpty() ? NO_QUADS : new float[quads.size() * 12];
        byte[] side = quads.isEmpty() ? NO_SIDES : new byte[quads.size()];
        for (int q = 0; q < side.length; q++) {
            System.arraycopy(quads.get(q), 0, flat, q * 12, 12);
            side[q] = sides.get(q);
        }
        return new Entry(x, y, z, state, flat, side, rgb);
    }

    public int size() {
        return entries.size();
    }

    public List<EditShape.Placed> blocks() {
        List<EditShape.Placed> out = new ArrayList<>(entries.size());
        for (Entry e : entries) out.add(new EditShape.Placed(e.dx, e.dy, e.dz, e.state));
        return out;
    }

    public boolean isDrawn() {
        return drawn;
    }

    public int placing() {
        return toPlace.size();
    }

    public int clearing() {
        return toBreak.size();
    }

    public int placingCushions() {
        return cushionsToPlace;
    }

    public List<PlacedCushion> cushions() {
        return cushions.stream().map(Held::cushion).toList();
    }

    public List<PlacedCushion> cushions(Minecraft mc, BlockPos origin, boolean overwrite, boolean carving) {
        return placeable(mc, origin, overwrite, carving).stream()
                .map(h -> h.cushion.offset(origin))
                .toList();
    }

    private List<Held> placeable(Minecraft mc, BlockPos origin, boolean overwrite, boolean carving) {
        return cushions.stream()
                .filter(h -> (overwrite || fits(mc, origin, h)) && !covered(mc, origin, h, overwrite, carving))
                .toList();
    }

    private static boolean fits(Minecraft mc, BlockPos origin, Held h) {
        BlockState now = mc.level.getBlockState(origin.offset(h.holder.dx, h.holder.dy, h.holder.dz));
        return (free(now) || now == h.holder.state)
                && mc.level
                        .getEntitiesOfClass(
                                Cushion.class, h.cushion.box().move(origin).deflate(0.01))
                        .isEmpty();
    }

    private boolean covered(Minecraft mc, BlockPos origin, Held h, boolean overwrite, boolean carving) {
        for (BlockPos cell : BlockPos.betweenClosed(h.cushion.box().nextDeflated())) {
            BlockPos p = origin.offset(cell);
            BlockState now = mc.level.getBlockState(p);
            Entry ours = at.get(cell.asLong());
            if (ours != null && (overwrite || free(now))) now = ours.state;
            else if (carving && cleared.contains(cell.asLong())) return false;
            if (!now.isSuffocating(mc.level, p)) return false;
        }
        return true;
    }

    public static boolean free(BlockState current) {
        return current.isAir() || current.canBeReplaced();
    }

    private static boolean underWater(Minecraft mc, BlockPos p) {
        return mc.level.getFluidState(p).getType().getFogType() == FogType.WATER;
    }

    public void refresh(Minecraft mc, BlockPos origin, boolean overwrite, boolean carving) {
        List<Entry> place = new ArrayList<>(), wet = new ArrayList<>(), dry = new ArrayList<>();
        for (Entry e : entries) {
            BlockPos p = origin.offset(e.dx, e.dy, e.dz);
            if (!overwrite && !free(mc.level.getBlockState(p))) continue;
            place.add(e);
            if (drawn && e.sides.length > 0) (underWater(mc, p) ? wet : dry).add(e);
        }
        List<Held> held = placeable(mc, origin, overwrite, carving);
        cushionsToPlace = held.size();
        if (drawn) for (Held h : held) (underWater(mc, origin.offset(h.cushion.cell())) ? wet : dry).add(h.box);
        List<BlockPos> brk = new ArrayList<>(), brkWet = new ArrayList<>(), brkDry = new ArrayList<>();
        if (carving)
            for (BlockPos o : carve) {
                BlockPos p = origin.offset(o);
                if (mc.level.getBlockState(p).isAir()) continue;
                brk.add(o);
                if (drawn) (underWater(mc, p) ? brkWet : brkDry).add(o);
            }
        toPlace = place;
        toBreak = brk;
        placeWet = wet;
        placeDry = dry;
        breakWet = brkWet;
        breakDry = brkDry;
    }

    public void collect(
            Minecraft mc,
            BlockPos origin,
            boolean overwrite,
            boolean carving,
            List<BlockPos> pos,
            List<BlockState> states,
            List<BlockState> old) {
        if (carving)
            for (BlockPos o : carve) {
                BlockPos p = origin.offset(o);
                BlockState cur = mc.level.getBlockState(p);
                if (!cur.isAir()) {
                    pos.add(p);
                    states.add(Blocks.AIR.defaultBlockState());
                    old.add(cur);
                }
            }
        for (Entry e : entries) {
            BlockPos p = origin.offset(e.dx, e.dy, e.dz);
            BlockState cur = mc.level.getBlockState(p);
            if (!overwrite && !free(cur)) continue;
            pos.add(p);
            states.add(e.state);
            old.add(cur);
        }
        if (pos.isEmpty())
            placeable(mc, origin, overwrite, carving).stream()
                    .map(Held::holder)
                    .distinct()
                    .forEach(e -> {
                        pos.add(origin.offset(e.dx, e.dy, e.dz));
                        states.add(e.state);
                        old.add(e.state);
                    });
    }

    public void submit(
            SubmitNodeCollector out, PoseStack ms, boolean camWet, float opacity, double cx, double cy, double cz) {
        if (!drawn) return;
        boolean clear = toBreak.size() <= blockLimit;
        submitBoxes(
                out,
                ms,
                camWet ? placeWet : placeDry,
                !clear ? List.of() : camWet ? breakWet : breakDry,
                true,
                opacity,
                cx,
                cy,
                cz);
        submitBoxes(
                out,
                ms,
                camWet ? placeDry : placeWet,
                !clear ? List.of() : camWet ? breakDry : breakWet,
                false,
                opacity,
                cx,
                cy,
                cz);
    }

    private static void submitBoxes(
            SubmitNodeCollector out,
            PoseStack ms,
            List<Entry> place,
            List<BlockPos> clear,
            boolean afterWater,
            float opacity,
            double cx,
            double cy,
            double cz) {
        if (place.isEmpty() && clear.isEmpty()) return;
        submit(out, ms, RenderTypes.debugFilledBox(), afterWater, (pose, fill) -> {
            for (Entry e : place) {
                int color = ARGB.color((int) (opacity * 255), e.rgb);
                float[] q = e.quads;
                for (int k = 0; k < e.sides.length; k++) {
                    int o = k * 12;
                    boolean seen = switch (e.sides[k]) {
                        case 0 -> cy < q[o + 1];
                        case 1 -> cy > q[o + 1];
                        case 2 -> cz < q[o + 2];
                        case 3 -> cz > q[o + 2];
                        case 4 -> cx < q[o];
                        default -> cx > q[o];
                    };
                    if (!seen) continue;
                    int shaded = shade(color, e.sides[k]);
                    for (int v = 0; v < 12; v += 3)
                        fill.addVertex(pose, q[o + v], q[o + v + 1], q[o + v + 2])
                                .setColor(shaded);
                }
            }
            int red = ARGB.colorFromFloat(0.28f, 1f, 0.2f, 0.25f);
            for (BlockPos o : clear)
                filledBox(
                        pose,
                        fill,
                        o.getX() - .005,
                        o.getY() - .005,
                        o.getZ() - .005,
                        o.getX() + 1.005,
                        o.getY() + 1.005,
                        o.getZ() + 1.005,
                        red,
                        cx,
                        cy,
                        cz);
        });
    }

    static void submit(
            SubmitNodeCollector out,
            PoseStack ms,
            RenderType type,
            boolean afterTerrain,
            SubmitNodeCollector.CustomGeometryRenderer geometry) {
        if (afterTerrain && out instanceof SubmitNodeStorage storage)
            storage.order(0)
                    .afterTerrain
                    .submit(new CustomFeatureRenderer.Submit(ms.last().copy(), type, geometry));
        else out.submitCustomGeometry(ms, type, geometry);
    }

    static void filledBox(
            PoseStack.Pose pose,
            VertexConsumer vc,
            double x0,
            double y0,
            double z0,
            double x1,
            double y1,
            double z1,
            int color,
            double cx,
            double cy,
            double cz) {
        float a = (float) x0, b = (float) y0, c = (float) z0, d = (float) x1, e = (float) y1, f = (float) z1;
        if (cy < y0) quad(pose, vc, shade(color, 0), a, b, c, d, b, c, d, b, f, a, b, f);
        if (cy > y1) quad(pose, vc, shade(color, 1), a, e, c, a, e, f, d, e, f, d, e, c);
        if (cz < z0) quad(pose, vc, shade(color, 2), a, b, c, a, e, c, d, e, c, d, b, c);
        if (cz > z1) quad(pose, vc, shade(color, 3), a, b, f, d, b, f, d, e, f, a, e, f);
        if (cx < x0) quad(pose, vc, shade(color, 4), a, b, c, a, b, f, a, e, f, a, e, c);
        if (cx > x1) quad(pose, vc, shade(color, 5), d, b, c, d, e, c, d, e, f, d, b, f);
    }

    private static int shade(int argb, int side) {
        float f = switch (side) {
            case 0 -> 0.55f;
            case 1 -> 1f;
            case 2, 3 -> 0.82f;
            default -> 0.68f;
        };
        return ARGB.color(
                ARGB.alpha(argb),
                Math.round(ARGB.red(argb) * f),
                Math.round(ARGB.green(argb) * f),
                Math.round(ARGB.blue(argb) * f));
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer vc, int color, float... xyz) {
        for (int i = 0; i < 12; i += 3)
            vc.addVertex(pose, xyz[i], xyz[i + 1], xyz[i + 2]).setColor(color);
    }

    static RenderType throughWalls() {
        return RenderTypes.textSeeThrough(WHITE);
    }

    private static final Identifier WHITE = Identifier.fromNamespaceAndPath("curvegen", "textures/white.png");

    static VertexConsumer lit(VertexConsumer vc) {
        return new Lit(vc);
    }

    private record Lit(VertexConsumer vc) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            vc.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            vc.setColor(r, g, b, a).setUv(0.5f, 0.5f).setLight(0xF000F0);
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            vc.setColor(argb).setUv(0.5f, 0.5f).setLight(0xF000F0);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float w) {
            return this;
        }
    }
}
