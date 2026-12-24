package dev.curvegen.client.edit;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.curvegen.client.ColorIndex;
import dev.curvegen.core.Message;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.FastColor.ARGB32;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class Hologram {
    private record Entry(int dx, int dy, int dz, BlockState state, float[] quads, byte[] sides, int rgb) {}

    private static final float[] NO_QUADS = new float[0];
    private static final byte[] NO_SIDES = new byte[0];

    private final List<Entry> entries;
    private final List<BlockPos> carve;
    private final boolean drawn;
    private final int blockLimit;
    public final Message error;

    private List<Entry> toPlace = List.of();
    private List<BlockPos> toBreak = List.of();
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
                for (AABB b : shapes.get(p.state()).toAabbs()) {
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
            }
            float[] flat = quads.isEmpty() ? NO_QUADS : new float[quads.size() * 12];
            byte[] side = quads.isEmpty() ? NO_SIDES : new byte[quads.size()];
            for (int q = 0; q < side.length; q++) {
                System.arraycopy(quads.get(q), 0, flat, q * 12, 12);
                side[q] = sides.get(q);
            }
            out.add(new Entry(
                    p.dx(),
                    p.dy(),
                    p.dz(),
                    p.state(),
                    flat,
                    side,
                    ColorIndex.of(p.state().getBlock(), content.topColours())));
        }
        entries = out;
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

    public static boolean free(BlockState current) {
        return current.isAir() || current.canBeReplaced();
    }

    private static boolean underWater(Minecraft mc, BlockPos p) {
        return mc.level.getFluidState(p).is(FluidTags.WATER);
    }

    public void refresh(Minecraft mc, BlockPos origin, boolean overwrite, boolean carving) {
        List<Entry> place = new ArrayList<>(), wet = new ArrayList<>(), dry = new ArrayList<>();
        for (Entry e : entries) {
            BlockPos p = origin.offset(e.dx, e.dy, e.dz);
            if (!overwrite && !free(mc.level.getBlockState(p))) continue;
            place.add(e);
            if (drawn && e.sides.length > 0) (underWater(mc, p) ? wet : dry).add(e);
        }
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
    }

    public void submit(PoseStack ms, boolean camWet, float opacity, double cx, double cy, double cz) {
        if (!drawn) return;
        boolean clear = toBreak.size() <= blockLimit;
        submitBoxes(
                ms,
                camWet ? placeWet : placeDry,
                !clear ? List.of() : camWet ? breakWet : breakDry,
                true,
                opacity,
                cx,
                cy,
                cz);
        submitBoxes(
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
            PoseStack ms,
            List<Entry> place,
            List<BlockPos> clear,
            boolean afterWater,
            float opacity,
            double cx,
            double cy,
            double cz) {
        if (place.isEmpty() && clear.isEmpty()) return;
        submit(ms, filled(), afterWater, (pose, fill) -> {
            for (Entry e : place) {
                int color = ARGB32.color((int) (opacity * 255), e.rgb);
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
            int red = ARGB32.colorFromFloat(0.28f, 1f, 0.2f, 0.25f);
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

    interface Geometry {
        void render(PoseStack.Pose pose, VertexConsumer vc);
    }

    private record Queued(PoseStack.Pose pose, RenderType type, Geometry geometry) {}

    private static final List<Queued> BEFORE_WATER = new ArrayList<>(), AFTER_WATER = new ArrayList<>();

    static void submit(PoseStack ms, RenderType type, boolean afterTerrain, Geometry geometry) {
        (afterTerrain ? AFTER_WATER : BEFORE_WATER)
                .add(new Queued(ms.last().copy(), afterTerrain ? overWater(type) : type, geometry));
    }

    static void clearQueued() {
        BEFORE_WATER.clear();
        AFTER_WATER.clear();
    }

    static void drawBeforeWater() {
        draw(BEFORE_WATER);
    }

    public static void drawAfterWater() {
        draw(AFTER_WATER);
    }

    private static void draw(List<Queued> queued) {
        if (queued.isEmpty()) return;
        MultiBufferSource.BufferSource buffers =
                Minecraft.getInstance().renderBuffers().bufferSource();
        List<RenderType> used = new ArrayList<>();
        for (Queued q : queued) {
            q.geometry().render(q.pose(), buffers.getBuffer(q.type()));
            if (!used.contains(q.type())) used.add(q.type());
        }
        for (RenderType type : used) buffers.endBatch(type);
        queued.clear();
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
        return ARGB32.color(
                ARGB32.alpha(argb),
                Math.round(ARGB32.red(argb) * f),
                Math.round(ARGB32.green(argb) * f),
                Math.round(ARGB32.blue(argb) * f));
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer vc, int color, float... xyz) {
        for (int i = 0; i < 12; i += 3)
            vc.addVertex(pose, xyz[i], xyz[i + 1], xyz[i + 2]).setColor(color);
    }

    static RenderType filled() {
        return FILL;
    }

    static RenderType throughWalls() {
        return THROUGH;
    }

    private static final ResourceLocation WHITE =
            ResourceLocation.fromNamespaceAndPath("curvegen", "textures/white.png");

    private static final RenderType FILL = Types.filled("curvegen_filled_box", false),
            FILL_OVER_WATER = Types.filled("curvegen_filled_box_over_water", true),
            THROUGH = Types.seeThrough("curvegen_see_through", false),
            THROUGH_OVER_WATER = Types.seeThrough("curvegen_see_through_over_water", true);

    private static RenderType overWater(RenderType type) {
        return type == FILL ? FILL_OVER_WATER : type == THROUGH ? THROUGH_OVER_WATER : type;
    }

    private static final class Types extends RenderStateShard {
        private Types() {
            super("curvegen", () -> {}, () -> {});
        }

        private static final RenderStateShard NO_DEPTH =
                new RenderStateShard("curvegen_no_depth_test", RenderSystem::disableDepthTest, () -> {}) {};

        static RenderType filled(String name, boolean overWater) {
            return type(
                    name,
                    DefaultVertexFormat.POSITION_COLOR,
                    true,
                    POSITION_COLOR_SHADER,
                    TRANSLUCENT_TRANSPARENCY,
                    VIEW_OFFSET_Z_LAYERING,
                    NO_CULL,
                    LEQUAL_DEPTH_TEST,
                    overWater ? TRANSLUCENT_TARGET : MAIN_TARGET);
        }

        static RenderType seeThrough(String name, boolean overWater) {
            return type(
                    name,
                    DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP,
                    false,
                    RENDERTYPE_TEXT_SEE_THROUGH_SHADER,
                    new TextureStateShard(WHITE, false, false),
                    TRANSLUCENT_TRANSPARENCY,
                    LIGHTMAP,
                    NO_DEPTH,
                    COLOR_WRITE,
                    NO_CULL,
                    overWater ? TRANSLUCENT_TARGET : MAIN_TARGET);
        }

        private static RenderType type(String name, VertexFormat format, boolean sort, RenderStateShard... shards) {
            List<RenderStateShard> list = List.of(shards);
            return new RenderType(
                    name,
                    format,
                    VertexFormat.Mode.QUADS,
                    1536,
                    false,
                    sort,
                    () -> list.forEach(RenderStateShard::setupRenderState),
                    () -> list.forEach(RenderStateShard::clearRenderState)) {};
        }
    }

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
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }
}
