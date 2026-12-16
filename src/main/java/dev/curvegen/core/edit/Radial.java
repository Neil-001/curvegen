package dev.curvegen.core.edit;

import java.util.ArrayList;
import java.util.List;

public final class Radial {
    private Radial() {}

    public static final List<String> START = List.of("2d", "3d", "presets", "last", "capture"),
            EDIT = List.of("options", "blocks", "paint", "presets", "export", "full", "place", "cancel");

    public static final int LABEL_W = 80, LABEL_H = 24, MAX_WEDGES = 12, GAP = 8, SPOKE = 12, APART = 12;
    public static final int RING = 34, RING_MAX = 48, RING_IN = 14, FOOT = 40, HOTBAR = 25;

    /** Reserves two lines for every wedge on the page, over the hotbar only on short screens. */
    public static int footerBottom(int height, int[][] at) {
        int low = 0;
        for (int[] a : at) low = Math.max(low, height / 2 + a[1] + LABEL_H);
        return height - HOTBAR - 20 - 3 < low + 2 ? height - 2 : height - HOTBAR;
    }

    public static String name(String id) {
        return switch (id) {
            case "2d" -> "curvegen.radial.2d"; case "3d" -> "curvegen.radial.3d"; case "presets" -> "curvegen.radial.presets"; case "last" -> "curvegen.radial.last"; case "capture" -> "curvegen.radial.capture";
            case "options" -> "curvegen.radial.options"; case "blocks" -> "curvegen.radial.blocks"; case "paint" -> "curvegen.paint.title"; case "export" -> "curvegen.radial.export"; case "full" -> "curvegen.radial.full";
            case "place" -> "curvegen.radial.place"; case "cancel" -> "curvegen.radial.cancel";
            default -> id;
        };
    }

    public static int wedgeAt(double dx, double dy, int n, double dead, double stretch, boolean round) {
        double u = dx / stretch;
        if (n <= 0 || Math.hypot(round ? dx : u, dy) < dead) return -1;
        double turn = Math.atan2(u, -dy) / (2 * Math.PI);
        return Math.floorMod((int) Math.round(turn * n), n);
    }

    public static double centre(int size, boolean round) { return round ? size / 2 : size / 2.0; }

    public static int ringHalf(double stretch, boolean round) { return ringHalf(stretch, round, 1); }

    public static int ringHalf(double stretch, boolean round, int scale) { return ringHalf(stretch, round, scale, RING); }

    /** The half width of a ring of {@code radius} GUI pixels drawn at {@code scale} pixels per GUI pixel. */
    public static int ringHalf(double stretch, boolean round, int scale, int radius) { return round ? radius * scale : (int) Math.ceil(radius * scale * stretch); }

    public static byte[] ring(int n, double stretch, boolean round) { return ring(n, stretch, round, 1); }

    public static byte[] ring(int n, double stretch, boolean round, int scale) { return ring(n, stretch, round, scale, RING); }

    /**
     * The wedge for each pixel of a ring of {@code radius} GUI pixels at {@code scale} pixels per GUI pixel, or -1 where nothing is
     * drawn. Neighbouring wedges stay a GUI pixel or two apart at every scale.
     */
    public static byte[] ring(int n, double stretch, boolean round, int scale, int radius) {
        int half = ringHalf(stretch, round, scale, radius), high = radius * scale, in = RING_IN * scale;
        byte[] out = new byte[2 * half * 2 * high];
        for (int j = 0; j < 2 * high; j++)
            for (int i = 0; i < 2 * half; i++) {
                double dx = i + 0.5 - half, dy = j + 0.5 - high;
                int w = -1;
                if (round) {
                    w = Math.hypot(dx, dy) > high ? -1 : wedgeAt(dx, dy, n, in, stretch, true);
                    for (int c = 0; c < 4 && w >= 0; c++)
                        if (wedgeAt(dx + ((c & 1) - 0.5) * 1.5 * scale, dy + ((c >> 1) - 0.5) * 1.5 * scale, n, 0, stretch, true) != w) w = -1;
                } else {
                    double u = dx / stretch, r = Math.hypot(u, dy);
                    if (r >= in && r <= high) {
                        double part = Math.atan2(u, -dy) / (2 * Math.PI) * n, edge = 0.5 - Math.abs(part - Math.rint(part));
                        if (n == 1 || edge * 2 * Math.PI * r / n >= 0.6 * scale) w = wedgeAt(dx, dy, n, 0, stretch, false);
                    }
                }
                out[j * 2 * half + i] = (byte) w;
            }
        return out;
    }

    public static double stretch(int rx, int ry) { return (rx + LABEL_W / 2.0) / (ry + LABEL_H / 2.0); }

    public static int[][] labels(int n, int cx, int cy, int rx, int ry) {
        int[][] out = new int[n][];
        for (int k = 0; k < n; k++) {
            if (2 * k > n) {
                out[k] = new int[]{2 * cx - out[n - k][0] - LABEL_W, out[n - k][1]};
                continue;
            }
            double a = 2 * Math.PI * k / n, sin = Math.sin(a), cos = Math.cos(a);
            double x = cx + (rx + LABEL_W / 2.0) * sin, y = cy - (ry + LABEL_H / 2.0) * cos;
            out[k] = new int[]{(int) Math.round(x - LABEL_W / 2.0), (int) Math.round(y - LABEL_H / 2.0)};
        }
        return out;
    }

    public static int[] radii(int width, int height) {
        return new int[]{Math.max(40, Math.min(150, width / 2 - LABEL_W - 4)), Math.max(30, Math.min(110, height / 2 - LABEL_H - FOOT))};
    }

    /**
     * The label radii for a menu of {@code n} wedges, within the screen's {@link #radii}: the smallest circle that keeps the
     * labels apart and {@link #GAP} clear of the ring, widened into an oval only where the screen is too short for it.
     */
    public static int[] fit(int n, int rx, int ry) {
        for (int r = RING + LABEL_H / 2; ; r++) {
            int x = Math.min(rx, r - LABEL_W / 2), y = Math.min(ry, r - LABEL_H / 2);
            if (clear(n, x, y) || x == rx && y == ry) return new int[]{x, y};
        }
    }

    /** Where a menu of {@code n} wedges puts its labels, relative to the screen's centre, and how large and how stretched its ring is. */
    public record Layout(int[][] at, int ring, double stretch) {}

    /**
     * A menu whose label edges all sit the same distance outside the ring along each wedge's middle. It is round where the
     * screen has room, with the largest ring up to {@link #ringMax} and the smallest gap from {@link #SPOKE} that keeps the
     * labels apart, and stretched sideways only as far as a short screen needs.
     */
    public static Layout layout(int n, int width, int height) {
        int w = width / 2 - 4, h = height / 2 - FOOT, max = ringMax(n);
        // Labels only move with the ring and gap's sum: try the largest ring with the smallest gap, then wider gaps.
        // A crowded short screen lets labels sit closer together before it gives up the even gap.
        for (int apart : new int[]{APART, 2})
            for (int s = 100; s <= 300; s += 4) {
                for (int out = max + SPOKE; out >= RING + SPOKE; out--) {
                    int[][] at = around(n, out, 0, s / 100.0);
                    if (inside(at, w, h) && apart(at, apart)) return new Layout(at, out - SPOKE, s / 100.0);
                }
                for (int out = max + SPOKE + 1; out <= max + 2 * RING_MAX; out++) {
                    int[][] at = around(n, out, 0, s / 100.0);
                    if (inside(at, w, h) && apart(at, apart)) return new Layout(at, max, s / 100.0);
                }
            }
        int[] r = radii(width, height), f = fit(n, r[0], r[1]);
        return new Layout(labels(n, 0, 0, f[0], f[1]), ringFor(n, f[0], f[1]), stretch(f[0], f[1]));
    }

    /** The largest ring for {@code n} wedges: menus with more wedges spread their labels further, so their ring fills more of the room. */
    public static int ringMax(int n) { return Math.clamp(7L * n, RING_MAX, 3 * RING_MAX / 2); }

    /**
     * Labels, relative to the centre, along the middle of each wedge, with each one's nearest point {@code gap} pixels outside
     * a ring of radius {@code ring}, stretched sideways by {@code stretch}.
     */
    public static int[][] around(int n, int ring, int gap, double stretch) {
        int[][] out = new int[n][];
        for (int k = 0; k < n; k++) {
            if (2 * k > n) {
                out[k] = new int[]{-out[n - k][0] - LABEL_W, out[n - k][1]};
                continue;
            }
            double a = 2 * Math.PI * k / n, x = Math.abs(Math.sin(a)) < 1e-9 ? 0 : stretch * Math.sin(a), y = -Math.cos(a), len = Math.hypot(x, y);
            double ux = x / len, uy = y / len, lo = 0, hi = 4 * (2 * RING_MAX + LABEL_W);
            while (hi - lo > 0.05) {
                double d = (lo + hi) / 2;
                if (reach(d * ux, d * uy, stretch) >= ring + gap) hi = d;
                else lo = d;
            }
            out[k] = new int[]{(int) Math.round(hi * ux - LABEL_W / 2.0), (int) Math.round(hi * uy - LABEL_H / 2.0)};
        }
        return out;
    }

    /** How far the nearest point of a label centred here is from the centre, with sideways distance shrunk by {@code stretch}. */
    private static double reach(double cx, double cy, double stretch) {
        double nx = Math.max(Math.abs(cx) - LABEL_W / 2.0, 0), ny = Math.max(Math.abs(cy) - LABEL_H / 2.0, 0);
        return Math.hypot(nx / stretch, ny);
    }

    /** The label under a point relative to the centre, or -1. */
    public static int labelAt(int[][] at, double x, double y) {
        for (int k = 0; k < at.length; k++)
            if (x >= at[k][0] && x < at[k][0] + LABEL_W && y >= at[k][1] && y < at[k][1] + LABEL_H) return k;
        return -1;
    }

    private static boolean inside(int[][] at, int w, int h) {
        for (int[] a : at) if (a[0] < -w || a[0] + LABEL_W > w || a[1] < -h || a[1] + LABEL_H > h) return false;
        return true;
    }

    private static boolean apart(int[][] at, int gap) {
        for (int a = 0; a < at.length; a++)
            for (int b = a + 1; b < at.length; b++)
                if (overlap(at[a][0] - gap, at[a][1] - gap, LABEL_W + 2 * gap, LABEL_H + 2 * gap, at[b][0], at[b][1], LABEL_W, LABEL_H)) return false;
        return true;
    }

    /** The ring's radius for labels at these radii: as large as {@link #RING_MAX} while it stays {@link #GAP} clear of them. */
    public static int ringFor(int n, int rx, int ry) {
        int radius = RING;
        while (radius < RING_MAX && ringClear(n, rx, ry, radius + 1)) radius++;
        return radius;
    }

    private static boolean ringClear(int n, int rx, int ry, int radius) {
        int[][] at = labels(n, 0, 0, rx, ry);
        int half = ringHalf(stretch(rx, ry), false, 1, radius) + GAP, high = radius + GAP;
        for (int[] a : at)
            if (overlap(a[0], a[1], LABEL_W, LABEL_H, -half, -high, 2 * half, 2 * high)) return false;
        return true;
    }

    private static boolean clear(int n, int rx, int ry) {
        if (!ringClear(n, rx, ry, RING)) return false;
        int[][] at = labels(n, 0, 0, rx, ry);
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++)
                if (overlap(at[a][0] - GAP, at[a][1] - GAP, LABEL_W + 2 * GAP, LABEL_H + 2 * GAP, at[b][0], at[b][1], LABEL_W, LABEL_H)) return false;
        }
        return true;
    }

    private static boolean overlap(int ax, int ay, int aw, int ah, int bx, int by, int bw, int bh) {
        return ax < bx + bw && bx < ax + aw && ay < by + bh && by < ay + ah;
    }

    public static List<String> order(List<String> defaults, List<String> saved) {
        List<String> out = new ArrayList<>();
        for (String id : saved) if (defaults.contains(id) && !out.contains(id)) out.add(id);
        for (int k = 0; k < defaults.size(); k++) {
            String id = defaults.get(k);
            if (!out.contains(id)) out.add(k == 0 ? 0 : out.indexOf(defaults.get(k - 1)) + 1, id);
        }
        return out;
    }

    public static List<String> merge(List<String> start, List<String> edit) {
        if (start.equals(START) && edit.equals(EDIT)) return new ArrayList<>();
        List<String> out = new ArrayList<>();
        int s = start.indexOf("presets"), e = edit.indexOf("presets");
        out.addAll(start.subList(0, s));
        out.addAll(edit.subList(0, e));
        out.add("presets");
        out.addAll(start.subList(s + 1, start.size()));
        out.addAll(edit.subList(e + 1, edit.size()));
        return out;
    }
}
