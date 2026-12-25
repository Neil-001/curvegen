package dev.curvegen.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import dev.curvegen.client.ColorIndex;
import dev.curvegen.core.Mesh3;
import dev.curvegen.core.Pieces;
import dev.curvegen.core.Pieces.Family;
import dev.curvegen.core.Raster3;
import dev.curvegen.core.edit.Orbit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;

final class Preview3 implements AutoCloseable {
    final Orbit cam = new Orbit();

    private Mesh3 mesh;
    private int meshPad, wirePad;
    private List<double[]> wires = List.of();
    private int[] palette = new int[0];
    private int[] perBlock;
    private boolean showWires = true, dirty = true;
    private Orbit drawn;

    private ImageTexture tex;
    private Identifier id;
    private Raster3 raster;
    private int factor = 1;
    private static int nextId;

    static final int BG = 0xFF15181D;

    private static final int MOST_PIXELS = 1_600_000;

    void mesh(Mesh3 m, int pad) {
        if (m == mesh && pad == meshPad) return;
        mesh = m;
        meshPad = pad;
        dirty = true;
    }

    void wires(List<double[]> lines, int pad) {
        wires = lines;
        wirePad = pad;
        dirty = true;
    }

    void showWires(boolean on) {
        if (on != showWires) {
            showWires = on;
            dirty = true;
        }
    }

    void palette(PreviewTexture.Colors colors, Map<Family, Block> choice, boolean top, DyeColor cushion) {
        palette(withCushions(families(colors, choice, top), colors, cushion), null);
    }

    void palette(Repaint3.View view, DyeColor cushion) {
        palette(withCushions(view.palette(), PreviewTexture.Colors.BLOCKS, cushion), view.perBlock());
    }

    private void palette(int[] rgb, int[] perBlock) {
        if (perBlock != this.perBlock || !Arrays.equals(rgb, palette)) {
            palette = rgb;
            this.perBlock = perBlock;
            dirty = true;
        }
    }

    boolean hasMesh() {
        return mesh != null;
    }

    static int[] families(PreviewTexture.Colors colors, Map<Family, Block> choice, boolean top) {
        int[] out = new int[Family.values().length];
        for (Family f : Family.values())
            out[f.ordinal()] = switch (colors) {
                case STONE -> PreviewTexture.STONE & 0xFFFFFF;
                case PIECES -> pieceColour(f);
                case BLOCKS -> choice.get(f) == null ? 0 : ColorIndex.of(choice.get(f), top);
            };
        return out;
    }

    private static int[] withCushions(int[] palette, PreviewTexture.Colors colors, DyeColor cushion) {
        int[] out = Arrays.copyOf(palette, 2 * palette.length);
        for (int k = 0; k < palette.length; k++)
            out[palette.length + k] = switch (colors) {
                case STONE -> palette[k];
                case PIECES -> PreviewTexture.CUSHION & 0xFFFFFF;
                case BLOCKS -> ColorIndex.of(cushion != null ? cushion : ColorIndex.cushion(palette[k]));
            };
        return out;
    }

    static int pieceColour(Family f) {
        for (int p = 1; p < Pieces.COUNT; p++) if (Pieces.FAMILY[p] == f) return Pieces.COLOR[p];
        return 0;
    }

    void fit(int nx, int ny, int nz, int pad, int x0, int y0, int x1, int y1) {
        cam.fit(nx, ny, nz, x0, y0, x1, y1, 6);
        cam.tx -= pad;
        cam.ty -= pad;
        cam.tz -= pad;
    }

    void tighten(
            short[] grid, int nx, int ny, int nz, int air, List<double[]> handles, int x0, int y0, int x1, int y1) {
        cam.tighten(grid, nx, ny, nz, air, meshPad, showWires ? wires : List.of(), wirePad, handles, x0, y0, x1, y1);
    }

    void draw(GuiGraphicsExtractor ctx, int x0, int y0, int x1, int y1) {
        int gw = x1 - x0, gh = y1 - y0;
        if (gw <= 0 || gh <= 0) return;
        int k = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
        while (k > 1 && (long) gw * k * gh * k > MOST_PIXELS) k--;
        int w = gw * k, h = gh * k;
        if (raster == null || raster.width != w || raster.height != h || id == null) {
            close();
            raster = new Raster3(w, h);
            factor = k;
            id = Identifier.fromNamespaceAndPath("curvegen", "preview3_" + nextId++);
            tex = new ImageTexture(id, w, h);
            dirty = true;
        }
        Orbit view = cam.copy();
        view.ox -= x0;
        view.oy -= y0;
        view = view.times(factor);
        if (dirty || !view.same(drawn)) {
            dirty = false;
            drawn = view;
            raster.clear(BG);
            if (mesh != null) raster.draw(mesh, shifted(view, meshPad), palette, perBlock);
            if (showWires) {
                Orbit v = shifted(view, wirePad);
                for (double[] line : wires)
                    for (int p = 0; p + 5 < line.length; p += 3)
                        raster.line(
                                v,
                                line[p],
                                line[p + 1],
                                line[p + 2],
                                line[p + 3],
                                line[p + 4],
                                line[p + 5],
                                PreviewTexture.CURVE & 0xFFFFFF,
                                factor);
            }
            NativeImage img = tex.pixels();
            int[] px = raster.argb;
            for (int y = 0, i = 0; y < h; y++) for (int x = 0; x < w; x++, i++) img.setPixel(x, y, px[i]);
            tex.upload();
        }
        var m = ctx.pose();
        m.pushMatrix();
        m.translate(x0, y0);
        m.scale(1f / factor, 1f / factor);
        ctx.blit(GuiPipeline.TEXTURED, id, 0, 0, 0f, 0f, w, h, w, h);
        m.popMatrix();
    }

    private static Orbit shifted(Orbit view, int pad) {
        if (pad == 0) return view;
        Orbit o = view.copy();
        o.tx += pad;
        o.ty += pad;
        o.tz += pad;
        return o;
    }

    @Override
    public void close() {
        if (tex != null) tex.close();
        id = null;
        tex = null;
        raster = null;
        drawn = null;
    }
}
