package dev.curvegen.core;

import dev.curvegen.core.ShapeSettings.CushionLevel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Cushions2D {
    private Cushions2D() {}

    public static final int HEIGHT = 4;
    private static final int UNIT = 32, COST = 8 * UNIT, NONE = Integer.MIN_VALUE / 2, UNHELD = 2;
    private static final int[][] OUTLINE = new int[Pieces.COUNT][];

    static {
        for (int p = 0; p < Pieces.COUNT; p++)
            OUTLINE[p] = Pieces.FAMILY[p] == Pieces.Family.FENCE || Pieces.FAMILY[p] == Pieces.Family.ROD
                    ? bounds(Pieces.ROWS[p])
                    : Pieces.ROWS[p];
    }

    private static int[] bounds(int[] rows) {
        int columns = Arrays.stream(rows).reduce(0, (a, b) -> a | b);
        int[] out = new int[16];
        int low = 0, high = 15;
        while (rows[low] == 0) low++;
        while (rows[high] == 0) high--;
        Arrays.fill(out, low, high + 1, columns);
        return out;
    }

    public record Cushion(int i, int y, int side, boolean resting) {
        public int holderI() {
            return i + side;
        }

        public int holderJ() {
            return (y - 1) / 16;
        }
    }

    static Solver.Result add(Solver.Result r, byte[] solid, CushionLevel level) {
        Target t = r.target();
        int nx = r.nx(), rows = 16 * r.ny();
        List<Cushion> cushions = new ArrayList<>();
        int saved = 0;
        for (int i = 0; i < nx; i++) {
            int[] value = new int[rows], gain = new int[rows], sides = new int[rows];
            for (int y = 0; y < rows; y++) {
                int c = y / 16 * nx + i, filled = Pieces.ROWS[solid[c]][y % 16];
                gain[y] = gain(t.row(c, y % 16), filled);
                value[y] = UNIT * gain[y] - Integer.bitCount(filled);
                sides[y] = y == 0 ? UNHELD : side(r, i, y, level);
            }
            for (int y : new Column(value, sides, level == CushionLevel.COMMANDS).bottoms()) {
                cushions.add(new Cushion(i, y, sides[y], level == CushionLevel.HAND));
                for (int q = y; q < y + HEIGHT; q++) {
                    saved += gain[q];
                    gain[q] = 0;
                }
            }
        }
        return r.with(List.copyOf(cushions), r.err() - saved / 256.0);
    }

    static short[][] eased(Target t, CushionLevel level) {
        short[][] out = new short[t.errTab.length][];
        int[] value = new int[16], sides = new int[16];
        for (int c = 0; c < out.length; c++) {
            if (t.kind[c] != 2) continue;
            out[c] = t.errTab[c].clone();
            for (int p = Pieces.SLAB_B; p < Pieces.COUNT; p++) {
                for (int y = 0; y < 16; y++) {
                    value[y] = UNIT * gain(t.row(c, y), Pieces.ROWS[p][y]);
                    sides[y] = y > 0 && holds(p, Pieces.EMPTY, y, 0, level == CushionLevel.HAND) ? 0 : UNHELD;
                }
                out[c][p] -= (short) (new Column(value, sides, level == CushionLevel.COMMANDS).best[16] / UNIT);
            }
        }
        return out;
    }

    static List<Cushion> held(Solver.Result r, List<Cushion> cushions) {
        return cushions.stream()
                .filter(c -> holds(
                        r.at(c.holderI(), c.holderJ()),
                        above(r, c.holderI(), c.holderJ()),
                        c.y - 16 * c.holderJ(),
                        c.side,
                        c.resting))
                .toList();
    }

    private static int gain(int want, int filled) {
        return Integer.bitCount(want & ~filled) - Integer.bitCount(~want & ~filled & 0xFFFF);
    }

    private static int side(Solver.Result r, int i, int y, CushionLevel level) {
        int j = (y - 1) / 16, top = y - 16 * j;
        if (holds(r.at(i, j), above(r, i, j), top, 0, level == CushionLevel.HAND)) return 0;
        if (level != CushionLevel.COMMANDS) return UNHELD;
        if (i > 0 && holds(r.at(i - 1, j), Pieces.EMPTY, top, -1, false)) return -1;
        return i + 1 < r.nx() && holds(r.at(i + 1, j), Pieces.EMPTY, top, 1, false) ? 1 : UNHELD;
    }

    private static int above(Solver.Result r, int i, int j) {
        return j + 1 < r.ny() ? r.at(i, j + 1) : Pieces.EMPTY;
    }

    public static boolean holds(int piece, int above, int top, int side, boolean resting) {
        int[] rows = OUTLINE[piece];
        if (resting)
            return piece != Pieces.CHAIN_H && (rows[top - 1] & ~(top < 16 ? rows[top] : OUTLINE[above][0])) != 0;
        int below = 0, reaching = 0;
        for (int y = 0; y < 16; y++) {
            if (y < top) below |= rows[y];
            if (y >= top - 1) reaching |= rows[y];
        }
        int edge = side == 0 ? 0xFFFF : side < 0 ? 0x8000 : 1;
        return below != 0 && reaching != 0 && ((below | reaching) & edge) != 0;
    }

    private static final class Column {
        final int[] best, top, lap;

        Column(int[] value, int[] sides, boolean overlap) {
            int n = value.length;
            int[] sum = new int[n + 1], ending = new int[n + 1];
            for (int y = 0; y < n; y++) sum[y + 1] = sum[y] + value[y];
            Arrays.fill(ending, NONE);
            best = new int[n + 1];
            top = new int[n + 1];
            lap = new int[n + 1];
            for (int e = 1; e <= n; e++) {
                best[e] = best[e - 1];
                top[e] = top[e - 1];
                int y = e - HEIGHT;
                if (y < 0 || sides[y] == UNHELD) continue;
                ending[e] = best[y] + sum[e] - sum[y] - COST;
                for (int d = 1; overlap && d < HEIGHT; d++) {
                    int with = ending[e - d] + sum[e] - sum[e - d] - COST;
                    if (with > ending[e]) {
                        ending[e] = with;
                        lap[e] = d;
                    }
                }
                if (ending[e] > best[e]) {
                    best[e] = ending[e];
                    top[e] = e;
                }
            }
        }

        List<Integer> bottoms() {
            List<Integer> out = new ArrayList<>();
            for (int e = top[top.length - 1]; e > 0; ) {
                out.add(e - HEIGHT);
                e = lap[e] > 0 ? e - lap[e] : top[e - HEIGHT];
            }
            return out.reversed();
        }
    }
}
