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
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;

final class Preview3 implements AutoCloseable {
    final Orbit cam = new Orbit();

    private Mesh3 mesh;
    private int meshPad, wirePad;
    private List<double[]> wires = List.of();
    private int[] palette = new int[Family.values().length];
    private int[] perBlock;
    private boolean showWires = true, dirty = true;
    private Orbit drawn;

    private DynamicTexture tex;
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

    void palette(int[] rgb) {
        palette(rgb, null);
    }

    void palette(int[] rgb, int[] perBlock) {
        if (perBlock != this.perBlock || !Arrays.equals(rgb, palette)) {
            palette = rgb.clone();
            this.perBlock = perBlock;
            dirty = true;
        }
    }

    boolean hasMesh() {
        return mesh != null;
    }

    static int[] palette(PreviewTexture.Colors colors, Map<Family, Block> choice, boolean top) {
        int[] out = new int[Family.values().length];
        for (Family f : Family.values())
            out[f.ordinal()] = switch (colors) {
                case STONE -> PreviewTexture.STONE & 0xFFFFFF;
                case PIECES -> pieceColour(f);
                case BLOCKS -> choice.get(f) == null ? 0 : ColorIndex.of(choice.get(f), top);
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
        double[] b = {
            Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY
        };
        Orbit v = shifted(cam, meshPad);
        for (int z = 0; z < nz; z++)
            for (int x = 0; x < nx; x++) {
                int lo = -1, hi = -1;
                for (int y = 0; y < ny; y++)
                    if (grid[(y * nz + z) * nx + x] != air) {
                        if (lo < 0) lo = y;
                        hi = y;
                    }
                if (lo < 0) continue;
                for (int c = 0; c < 8; c++)
                    grow(b, v.project(x + (c & 1), (c & 2) == 0 ? lo : hi + 1, z + ((c >> 2) & 1)));
            }
        if (showWires) {
            Orbit w = shifted(cam, wirePad);
            for (double[] line : wires)
                for (int p = 0; p + 2 < line.length; p += 3) grow(b, w.project(line[p], line[p + 1], line[p + 2]));
        }
        if (handles != null) for (double[] h : handles) grow(b, cam.project(h[0], h[1], h[2]));
        if (b[0] > b[2]) return;
        double roomX = x1 - x0 - 24,
                roomY = y1 - y0 - 24,
                k = Math.min(roomX / Math.max(1, b[2] - b[0]), roomY / Math.max(1, b[3] - b[1]));
        k = Math.clamp(k, Orbit.MIN_SCALE / cam.scale, Orbit.MAX_SCALE / cam.scale);
        double cx = cam.ox + k * ((b[0] + b[2]) / 2 - cam.ox), cy = cam.oy + k * ((b[1] + b[3]) / 2 - cam.oy);
        cam.scale *= k;
        cam.ox += (x0 + x1) / 2.0 - cx;
        cam.oy += (y0 + y1) / 2.0 - cy;
    }

    private static void grow(double[] b, double[] s) {
        b[0] = Math.min(b[0], s[0]);
        b[1] = Math.min(b[1], s[1]);
        b[2] = Math.max(b[2], s[0]);
        b[3] = Math.max(b[3], s[1]);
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
            tex = new DynamicTexture(id::toString, new NativeImage(w, h, false));
            Minecraft.getInstance().getTextureManager().register(id, tex);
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
            NativeImage img = tex.getPixels();
            int[] px = raster.argb;
            for (int y = 0, i = 0; y < h; y++) for (int x = 0; x < w; x++, i++) img.setPixel(x, y, px[i]);
            tex.upload();
        }
        var m = ctx.pose();
        m.pushMatrix();
        m.translate(x0, y0);
        m.scale(1f / factor, 1f / factor);
        ctx.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, 0f, w, h, w, h);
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
        if (id != null) Minecraft.getInstance().getTextureManager().release(id);
        id = null;
        tex = null;
        raster = null;
        drawn = null;
    }
}
