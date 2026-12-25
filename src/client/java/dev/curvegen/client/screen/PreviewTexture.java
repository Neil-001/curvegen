package dev.curvegen.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.ColorIndex;
import dev.curvegen.client.PaintBlocks;
import dev.curvegen.core.CushionColumn;
import dev.curvegen.core.Cushions2D.Cushion;
import dev.curvegen.core.Pieces;
import dev.curvegen.core.Silhouette;
import dev.curvegen.core.Solver;
import dev.curvegen.core.Target;
import dev.curvegen.core.paint.Painted;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;

public final class PreviewTexture implements AutoCloseable {
    public enum Colors {
        STONE,
        PIECES,
        BLOCKS
    }

    static final int BG = 0xFF1B1F25,
            STONE = 0xFFA9AAA6,
            CUSHION = 0xFFB8F03C,
            GRID = 0x22FFFFFF,
            GRID_MAJOR = 0x55FFFFFF,
            AXIS = 0xAA6EA0FF,
            CURVE = 0xFFFF4D73;

    private ImageTexture tex;
    private Identifier id;
    private static int nextId;
    public int width, height, sub;

    public Identifier id() {
        return id;
    }

    public void update(Solver.Result r, Colors colors, boolean curve, boolean grid) {
        update(r, colors, curve, grid, BlockChoices.CHOICE, null, null);
    }

    public void update(
            Solver.Result r,
            Colors colors,
            boolean curve,
            boolean grid,
            Map<Pieces.Family, Block> choice,
            Painted painted,
            DyeColor cushion) {
        if (painted != null && painted.settled() != null) r = painted.settled().layer(0);
        int[] paintColour = null;
        PaintBlocks.Resolved blocks = null;
        if (painted != null && colors == Colors.BLOCKS) {
            blocks = PaintBlocks.resolve(painted, net.minecraft.core.Direction.UP);
            paintColour = new int[painted.blocks().size()];
            for (int k = 0; k < paintColour.length; k++)
                paintColour[k] = blocks.block(k) == null ? -1 : 0xFF000000 | ColorIndex.of(blocks.block(k));
        }
        int n = Math.max(r.nx(), r.ny());
        sub = Math.max(2, Math.min(16, 1024 / Math.max(1, n)));
        int w = r.nx() * sub, h = r.ny() * sub;
        if (tex == null || width != w || height != h) {
            close();
            id = Identifier.fromNamespaceAndPath("curvegen", "preview_" + nextId++);
            tex = new ImageTexture(id, w, h);
            width = w;
            height = h;
        }
        NativeImage img = tex.pixels();
        img.fillRect(0, 0, w, h, BG);

        for (Cushion c : r.cushions()) {
            int rgb = switch (colors) {
                case STONE -> STONE;
                case PIECES -> CUSHION;
                case BLOCKS ->
                    0xFF000000 | ColorIndex.of(PaintBlocks.cushionColor(r, c, 0, painted, blocks, choice, cushion));
            };
            int x = c.i() * sub, y = h - (c.y() + CushionColumn.HEIGHT) * sub / 16;
            int bottom = Math.max(y + 1, h - c.y() * sub / 16);
            img.fillRect(x, y, sub, bottom - y, sub >= 8 ? darken(rgb, 0.55f) : rgb);
            if (sub >= 8 && bottom - y > 2) img.fillRect(x + 1, y + 1, sub - 2, bottom - y - 2, rgb);
        }
        for (int j = 0; j < r.ny(); j++)
            for (int i = 0; i < r.nx(); i++) {
                int p = r.at(i, j);
                if (p == Pieces.EMPTY) continue;
                int entry = paintColour == null ? -1 : painted.at(j * r.nx() + i);
                int rgb = entry >= 0 && paintColour[entry] != -1 ? paintColour[entry] : colorFor(p, colors, choice),
                        edge = darken(rgb, 0.55f);
                int ox = i * sub, oy = (r.ny() - 1 - j) * sub;
                boolean[] in = shape(p), border = sub >= 8 ? Silhouette.outline(in, sub) : null;
                for (int y = 0; y < sub; y++)
                    for (int x = 0; x < sub; x++)
                        if (in[y * sub + x])
                            img.setPixel(ox + x, oy + y, border != null && border[y * sub + x] ? edge : rgb);
            }

        if (grid && sub >= 4) {
            for (int i = 0; i <= r.nx(); i++) {
                int x = Math.min(w - 1, i * sub), c = i % 5 == 0 ? GRID_MAJOR : GRID;
                for (int y = 0; y < h; y++) blend(img, x, y, c);
            }
            for (int j = 0; j <= r.ny(); j++) {
                int y = Math.min(h - 1, (r.ny() - j) * sub), c = j % 5 == 0 ? GRID_MAJOR : GRID;
                for (int x = 0; x < w; x++) blend(img, x, y, c);
            }
        }
        Target t = r.target();
        if (t.axisX != null) {
            int x = (int) Math.round(t.axisX * sub);
            for (int y = 0; y < h; y += 1) if ((y / 4) % 2 == 0) blend(img, x, y, AXIS);
        }
        if (t.axisY != null) {
            int y = (int) Math.round((r.ny() - t.axisY) * sub);
            for (int x = 0; x < w; x++) if ((x / 4) % 2 == 0) blend(img, x, y, AXIS);
        }

        if (curve) {
            int thick = sub >= 8 ? 2 : 1;
            for (double[] segs : t.overlay) stroke(img, segs, r.ny(), thick, false);
            for (double[] segs : t.dashed) stroke(img, segs, r.ny(), 1, true);
        }
        tex.upload();
    }

    private boolean[][] shapeCache = new boolean[Pieces.COUNT][];
    private int shapeSub = -1;

    private boolean[] shape(int p) {
        if (shapeSub != sub) {
            shapeCache = new boolean[Pieces.COUNT][];
            shapeSub = sub;
        }
        boolean[] in = shapeCache[p];
        return in != null ? in : (shapeCache[p] = Silhouette.of(p, sub));
    }

    static int colorFor(int p, Colors colors) {
        return colorFor(p, colors, BlockChoices.CHOICE);
    }

    private static int colorFor(int p, Colors colors, Map<Pieces.Family, Block> choice) {
        return switch (colors) {
            case STONE -> STONE;
            case PIECES -> 0xFF000000 | Pieces.COLOR[p];
            case BLOCKS -> 0xFF000000 | ColorIndex.of(choice.get(Pieces.FAMILY[p]));
        };
    }

    private void stroke(NativeImage img, double[] s, int ny, int thick, boolean dashed) {
        double run = 0;
        for (int k = 0; k + 3 < s.length; k += 4) {
            double x1 = s[k] * sub, y1 = (ny - s[k + 1]) * sub, x2 = s[k + 2] * sub, y2 = (ny - s[k + 3]) * sub;
            double len = Math.hypot(x2 - x1, y2 - y1);
            int steps = Math.max(1, (int) Math.ceil(len * 2));
            for (int q = 0; q <= steps; q++) {
                double u = (double) q / steps;
                if (dashed && ((int) ((run + u * len) / 5)) % 2 == 1) continue;
                int px = (int) Math.floor(x1 + (x2 - x1) * u), py = (int) Math.floor(y1 + (y2 - y1) * u);
                for (int a = 0; a < thick; a++)
                    for (int b = 0; b < thick; b++) {
                        int xx = px + a - thick / 2, yy = py + b - thick / 2;
                        if (xx >= 0 && yy >= 0 && xx < width && yy < height) img.setPixel(xx, yy, CURVE);
                    }
            }
            run += len;
        }
    }

    static int darken(int argb, float f) {
        int r = (int) (((argb >> 16) & 0xFF) * f), g = (int) (((argb >> 8) & 0xFF) * f), b = (int) ((argb & 0xFF) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private void blend(NativeImage img, int x, int y, int argb) {
        if (x < 0 || y < 0 || x >= width || y >= height) return;
        int dst = img.getPixel(x, y);
        float a = (argb >>> 24) / 255f;
        int sr = (argb >> 16) & 0xFF, sg = (argb >> 8) & 0xFF, sb = argb & 0xFF;
        int dr = (dst >> 16) & 0xFF, dg = (dst >> 8) & 0xFF, db = dst & 0xFF;
        int r = (int) (sr * a + dr * (1 - a)), g = (int) (sg * a + dg * (1 - a)), b = (int) (sb * a + db * (1 - a));
        img.setPixel(x, y, 0xFF000000 | (r << 16) | (g << 8) | b);
    }

    @Override
    public void close() {
        if (tex != null) tex.close();
        id = null;
        tex = null;
        width = height = 0;
    }
}
