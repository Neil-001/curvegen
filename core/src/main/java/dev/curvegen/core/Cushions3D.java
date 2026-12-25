package dev.curvegen.core;

import dev.curvegen.core.Pieces.Family;
import dev.curvegen.core.ShapeSettings.CushionLevel;
import java.util.Arrays;
import java.util.List;

public final class Cushions3D {
    private Cushions3D() {}

    public static final int OWN = -1;
    static final int UNIT = 32, COST = 128 * UNIT;
    private static final int[] DX = {0, 1, 0, -1}, DZ = {-1, 0, 1, 0};
    private static final int[] NOTHING = {16, 16, 16, 0, 0, 0};
    private static final int[][] FILLED = new int[Pieces3.COUNT][], OUTLINE = new int[Pieces3.COUNT][];
    private static final int[][] BOUNDS = new int[Pieces3.COUNT][];

    static {
        for (int s = 0; s < Pieces3.COUNT; s++) {
            int[][] boxes = Pieces3.BOXES[s];
            FILLED[s] = OUTLINE[s] = rows(boxes);
            BOUNDS[s] = Arrays.stream(boxes).reduce(NOTHING, Cushions3D::around);
            if (Pieces3.FAMILY[s] == Family.ROD) OUTLINE[s] = rows(new int[][] {BOUNDS[s]});
            if (Pieces3.FAMILY[s] == Family.FENCE)
                OUTLINE[s] =
                        rows(Arrays.stream(boxes).map(b -> around(boxes[0], b)).toArray(int[][]::new));
        }
    }

    private static int[] around(int[] a, int[] b) {
        int[] out = new int[6];
        for (int k = 0; k < 3; k++) {
            out[k] = Math.min(a[k], b[k]);
            out[k + 3] = Math.max(a[k + 3], b[k + 3]);
        }
        return out;
    }

    private static int[] rows(int[][] boxes) {
        int[] out = new int[256];
        for (int[] b : boxes)
            for (int y = b[1]; y < b[4]; y++)
                for (int z = b[2]; z < b[5]; z++) out[y * 16 + z] |= (1 << b[3]) - (1 << b[0]);
        return out;
    }

    public record Cushion(int x, int y, int z, int side, boolean resting) {
        public int holderX() {
            return side == OWN ? x : x + DX[side];
        }

        public int holderY() {
            return (y - 1) / 16;
        }

        public int holderZ() {
            return side == OWN ? z : z + DZ[side];
        }

        Cushion mirrored(int nx, int nz, boolean mx, boolean mz) {
            boolean turned = side != OWN && ((side & 1) == 1 ? mx : mz);
            return new Cushion(mx ? nx - 1 - x : x, y, mz ? nz - 1 - z : z, turned ? side ^ 2 : side, resting);
        }
    }

    static void gains(int[] want, boolean flip, int state, int[] gain, int from) {
        for (int y = 0; y < 16; y++) {
            int n = 0;
            for (int z = 0; z < 16; z++) {
                int empty = ~FILLED[state][y * 16 + z] & 0xFFFF;
                n += 2 * Integer.bitCount(want[(flip ? 15 - y : y) * 16 + z] & empty) - Integer.bitCount(empty);
            }
            gain[from + y] = n;
        }
    }

    static int filled(int state, int y) {
        int n = 0;
        for (int z = 0; z < 16; z++) n += Integer.bitCount(FILLED[state][y * 16 + z]);
        return n;
    }

    static int side(Solver3.Result r, int x, int y, int z, CushionLevel level) {
        if (holds(r, x, y, z, OWN, level == CushionLevel.HAND)) return OWN;
        if (level == CushionLevel.COMMANDS) for (int d = 0; d < 4; d++) if (holds(r, x, y, z, d, false)) return d;
        return CushionColumn.UNHELD;
    }

    static List<Cushion> held(Solver3.Result r, List<Cushion> cushions) {
        return cushions.stream()
                .filter(c -> holds(r, c.x, c.y, c.z, c.side, c.resting))
                .toList();
    }

    private static boolean holds(Solver3.Result r, int x, int y, int z, int side, boolean resting) {
        int j = (y - 1) / 16, i = side == OWN ? x : x + DX[side], k = side == OWN ? z : z + DZ[side];
        if (i < 0 || i >= r.nx() || k < 0 || k >= r.nz()) return false;
        int above = j + 1 < r.ny() ? r.at(i, j + 1, k) : Pieces3.AIR;
        return holds(r.at(i, j, k), above, y - 16 * j, side, resting);
    }

    public static boolean holds(int state, int above, int top, int side, boolean resting) {
        int[] b = BOUNDS[state];
        if (resting) {
            if (Pieces3.FAMILY[state] == Family.CHAIN && Pieces3.axis(state) != 1) return false;
            int[] rows = OUTLINE[state], over = top < 16 ? rows : OUTLINE[above];
            for (int z = 0; z < 16; z++) if ((rows[(top - 1) * 16 + z] & ~over[top % 16 * 16 + z]) != 0) return true;
            return false;
        }
        return b[1] < top
                && top <= b[4]
                && switch (side) {
                    case Pieces3.N -> b[5] == 16;
                    case Pieces3.E -> b[0] == 0;
                    case Pieces3.S -> b[2] == 0;
                    case Pieces3.W -> b[3] == 16;
                    default -> true;
                };
    }
}
