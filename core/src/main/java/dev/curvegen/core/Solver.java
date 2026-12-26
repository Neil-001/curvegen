package dev.curvegen.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class Solver {
    private Solver() {}

    public record Result(
            byte[] grid,
            int nx,
            int ny,
            double err,
            double area,
            int[] counts,
            Target target,
            boolean floor,
            List<Cushions2D.Cushion> cushions) {
        public Result(
                byte[] grid, int nx, int ny, double err, double area, int[] counts, Target target, boolean floor) {
            this(grid, nx, ny, err, area, counts, target, floor, List.of());
        }

        Result with(List<Cushions2D.Cushion> cushions, double err) {
            return new Result(grid, nx, ny, err, area, counts, target, floor, cushions);
        }

        public int at(int i, int j) {
            return grid[j * nx + i];
        }

        public boolean placedWallPost(int i, int j, int k, int depth) {
            for (int y = j; y < ny; y++) {
                int p = at(i, y);
                if (Pieces.FAMILY[p] != Pieces.Family.WALL) return false;
                if (Pieces.ownWallPost(p, y + 1 < ny ? at(i, y + 1) : Pieces.EMPTY, k, depth)) return true;
            }
            return false;
        }
    }

    public static Result solve(Target t, ShapeSettings s) {
        if (!s.usesCushions()) return solve(t, s, t.errTab, s.smoothness);
        Result plain = solve(t, s, t.errTab, 0);
        short[][] errors = Cushions2D.eased(t, s.cushionLevel);
        Result eased = solve(t, s, errors, 0);
        boolean useEased = eased.err() < plain.err();
        if (s.smoothness == 0) return useEased ? eased : plain;
        return solve(t, s, useEased ? errors : t.errTab, s.smoothness);
    }

    private static Result solve(Target t, ShapeSettings s, short[][] errors, int smoothness) {
        final int nx = t.nx, ny = t.ny, N = nx * ny;
        final boolean floor = s.floor, deep = s.depth > 1, fullConnects = s.fullConnects;
        List<Integer> ids = new ArrayList<>(List.of(Pieces.EMPTY, Pieces.FULL));
        if (floor) {
            if (s.trap) ids.addAll(List.of(Pieces.TD_L, Pieces.TD_R, Pieces.F_TD_U, Pieces.F_TD_D));
            if (s.shelf) ids.addAll(List.of(Pieces.F_SH_L, Pieces.F_SH_R, Pieces.F_SH_U, Pieces.F_SH_D));
            if (s.fence) ids.add(Pieces.F_FENCE);
            if (s.pane) ids.add(Pieces.F_PANE);
            if (s.wall) ids.add(Pieces.F_WALL);
        } else {
            if (s.slab) ids.addAll(List.of(Pieces.SLAB_B, Pieces.SLAB_T));
            if (s.stair) ids.addAll(List.of(Pieces.ST_UR, Pieces.ST_UL, Pieces.ST_DR, Pieces.ST_DL));
            if (s.trap) ids.addAll(List.of(Pieces.TD_B, Pieces.TD_T, Pieces.TD_L, Pieces.TD_R));
            if (s.shelf) ids.addAll(List.of(Pieces.SH_L, Pieces.SH_R));
            if (s.fence) ids.add(Pieces.FENCE);
            if (s.pane) ids.add(Pieces.PANE);
            if (s.wall) ids.add(Pieces.WALL);
        }
        if (s.chain) ids.addAll(List.of(Pieces.CHAIN_H, Pieces.CHAIN_V));
        if (s.rod) ids.addAll(List.of(Pieces.ROD_U, Pieces.ROD_D, Pieces.ROD_L, Pieces.ROD_R));
        int[] cAll = ids.stream().mapToInt(Integer::intValue).toArray();
        int[] cX = ids.stream()
                .mapToInt(Integer::intValue)
                .filter(p -> Pieces.MX[p] == p)
                .toArray();
        int[] cY = ids.stream()
                .mapToInt(Integer::intValue)
                .filter(p -> Pieces.MY[p] == p)
                .toArray();
        int[] cXY = java.util.Arrays.stream(cX).filter(p -> Pieces.MY[p] == p).toArray();

        final byte[] grid = new byte[N];
        final boolean sx = t.symX, sy = t.symY;

        final class Ctx {
            boolean connects(int v, int nb, int face) {
                if (Pieces.isConnector(nb)) return Pieces.joins(Pieces.FAMILY[v], Pieces.FAMILY[nb]);
                if (nb == Pieces.FULL && !fullConnects) return false;
                return Pieces.STURDY[nb][face];
            }

            boolean left(int idx) {
                return idx % nx > 0 && connects(grid[idx], grid[idx - 1], 3);
            }

            boolean right(int idx) {
                return idx % nx < nx - 1 && connects(grid[idx], grid[idx + 1], 2);
            }

            boolean up(int idx) {
                return idx + nx < N && connects(grid[idx], grid[idx + nx], 0);
            }

            boolean down(int idx) {
                return idx - nx >= 0 && connects(grid[idx], grid[idx - nx], 1);
            }

            int bottom(int idx) {
                if (idx >= N) return 0;
                int v = grid[idx];
                if (!Pieces.isType(v)) return Pieces.BOTTOM[v];
                if (v == Pieces.FENCE) return 0x03C0;
                if (v == Pieces.PANE) return 0x0180 | (left(idx) ? 0x007F : 0) | (right(idx) ? 0xFE00 : 0);
                return 0x0FF0 | (left(idx) ? 0x00FF : 0) | (right(idx) ? 0xFF00 : 0);
            }

            int resolve(int idx) {
                int v = grid[idx];
                if (!Pieces.isType(v)) return v;
                boolean L = left(idx), R = right(idx);
                if (v >= Pieces.F_FENCE)
                    return v
                            + (L ? Pieces.LEFT : 0)
                            + (R ? Pieces.RIGHT : 0)
                            + (up(idx) ? Pieces.TOP : 0)
                            + (down(idx) ? Pieces.BOTTOM_SIDE : 0);
                if (v != Pieces.WALL) return v + (L ? 1 : 0) + (R ? 2 : 0);
                int cov = bottom(idx + nx);
                int l = L ? ((cov & 0x01FF) == 0x01FF ? 2 : 1) : 0, r = R ? ((cov & 0xFF80) == 0xFF80 ? 2 : 1) : 0;
                boolean covered = (cov & 0x0180) == 0x0180;
                return Pieces.wall(l, r, covered, deep || Pieces.wallPostRule(l, r, covered));
            }

            int cellErr(int idx) {
                return err(idx, resolve(idx));
            }

            int err(int idx, int st) {
                int k = t.kind[idx];
                return k == 0 ? Pieces.PIXELS[st] : k == 1 ? 256 - Pieces.PIXELS[st] : errors[idx][st];
            }

            int cost(int idx) {
                int st = resolve(idx);
                return cellErr(idx) + (t.hollow && Pieces.isConnector(st) && Pieces.PIXELS[st] == 256 ? 1 << 16 : 0);
            }

            boolean fill(int idx, int state) {
                int piece = grid[idx];
                if (piece <= Pieces.FULL || Pieces.isLine(piece) || err(idx, Pieces.EMPTY) <= 128) return false;
                int e = err(idx, state);
                return e + penalty(idx, piece, e) > err(idx, Pieces.FULL);
            }

            int penalty(int idx, int piece, int error) {
                int i = idx % nx, j = idx / nx;
                int ends = switch (piece) {
                    case Pieces.ST_UR, Pieces.ST_DL -> ends(i, j, 1, 1, piece);
                    case Pieces.ST_UL, Pieces.ST_DR -> ends(i, j, 1, -1, piece);
                    case Pieces.SLAB_B,
                            Pieces.SLAB_T,
                            Pieces.TD_B,
                            Pieces.TD_T,
                            Pieces.F_TD_U,
                            Pieces.F_TD_D,
                            Pieces.F_SH_U,
                            Pieces.F_SH_D -> ends(i, j, 1, 0, piece);
                    case Pieces.TD_L, Pieces.TD_R, Pieces.SH_L, Pieces.SH_R, Pieces.F_SH_L, Pieces.F_SH_R ->
                        ends(i, j, 0, 1, piece);
                    default ->
                        Pieces.isConnector(piece) ? Math.min(ends(i, j, 1, 0, piece), ends(i, j, 0, 1, piece)) : 0;
                };
                int scale = Pieces.FAMILY[piece] == Pieces.Family.SLAB ? 200 : 100;
                return (error * ends * smoothness + scale / 2) / scale;
            }

            int ends(int i, int j, int dx, int dy, int piece) {
                return (at(grid, nx, ny, i - dx, j - dy) == piece ? 0 : 1)
                        + (at(grid, nx, ny, i + dx, j + dy) == piece ? 0 : 1);
            }
        }
        Ctx c = new Ctx();

        record Orbit(int idx, int[][] cells, int[] cands, int[] aff) {}
        List<Orbit> orbs = new ArrayList<>();

        for (int j = 0; j < ny; j++) {
            if (sy && 2 * j + 1 < ny) continue;
            for (int i = 0; i < nx; i++) {
                if (sx && 2 * i + 1 < nx) continue;
                int idx = j * nx + i, i2 = nx - 1 - i, j2 = ny - 1 - j;
                List<int[]> cl = new ArrayList<>();
                cl.add(new int[] {i, j, 0});
                if (sx && i2 != i) cl.add(new int[] {i2, j, 1});
                if (sy && j2 != j) cl.add(new int[] {i, j2, 2});
                if (sx && sy && i2 != i && j2 != j) cl.add(new int[] {i2, j2, 3});
                int[][] cells = cl.toArray(new int[0][]);
                if (t.kind[idx] != 2) {
                    setOrbit(grid, nx, cells, t.kind[idx]);
                    continue;
                }
                boolean selfX = sx && 2 * i + 1 == nx, selfY = sy && 2 * j + 1 == ny;
                int[] cands = selfX && selfY ? cXY : selfX ? cX : selfY ? cY : cAll;

                boolean nl = i > 0 && t.kind[idx - 1] != 0, nr = i < nx - 1 && t.kind[idx + 1] != 0;
                boolean nu = j < ny - 1 && t.kind[idx + nx] != 0, nd = j > 0 && t.kind[idx - nx] != 0;
                int side = (nl ? 1 : 0) + (nr ? 2 : 0);
                int four = (nl ? Pieces.LEFT : 0)
                        + (nr ? Pieces.RIGHT : 0)
                        + (nu ? Pieces.TOP : 0)
                        + (nd ? Pieces.BOTTOM_SIDE : 0);
                int above = j + 1 < ny ? t.kind[idx + nx] : 0;
                int wl = nl ? (above == 1 ? 2 : 1) : 0, wr = nr ? (above == 1 ? 2 : 1) : 0;
                int wallGuess = Pieces.wall(wl, wr, above != 0, deep || Pieces.wallPostRule(wl, wr, above != 0));
                int best = 0, bestE = Integer.MAX_VALUE;
                for (int cand : cands) {
                    int st = cand == Pieces.WALL
                            ? wallGuess
                            : !Pieces.isType(cand) ? cand : cand >= Pieces.F_FENCE ? cand + four : cand + side;
                    int e = errors[idx][st];
                    if (errors != t.errTab)
                        for (int k = 1; k < cells.length; k++)
                            e += errors[cells[k][1] * nx + cells[k][0]][mirrored(st, cells[k][2])];
                    if (e < bestE || (e == bestE && beatsAir(cand, best))) {
                        bestE = e;
                        best = cand;
                    }
                }
                setOrbit(grid, nx, cells, best);

                Set<Integer> aff = new LinkedHashSet<>();
                for (int[] cc : cells) {
                    int ci = cc[0], cj = cc[1];
                    if (floor) {
                        int[][] ds = {{0, 0}, {-1, 0}, {1, 0}, {0, -1}, {0, 1}};
                        for (int[] d : ds) {
                            int q = ci + d[0], r = cj + d[1];
                            if (q >= 0 && q < nx && r >= 0 && r < ny) aff.add(r * nx + q);
                        }
                    } else {
                        for (int dj = -1; dj <= 0; dj++)
                            for (int di = -1; di <= 1; di++) {
                                int q = ci + di, r = cj + dj;
                                if (q >= 0 && q < nx && r >= 0) aff.add(r * nx + q);
                            }
                    }
                }
                orbs.add(new Orbit(
                        idx,
                        cells,
                        cands,
                        aff.stream().mapToInt(Integer::intValue).toArray()));
            }
        }

        if (s.fence || s.pane || s.wall) {
            for (int it = 0; it < 30; it++) {
                boolean changed = false;
                for (Orbit o : orbs) {
                    int cur = grid[o.idx], bestE = 0, best = cur;
                    for (int q : o.aff) bestE += c.cost(q);
                    for (int cand : o.cands) {
                        if (cand == cur) continue;
                        setOrbit(grid, nx, o.cells, cand);
                        int e = 0;
                        for (int q : o.aff) e += c.cost(q);
                        if (e < bestE || (e == bestE && beatsAir(cand, best))) {
                            bestE = e;
                            best = cand;
                        }
                    }
                    setOrbit(grid, nx, o.cells, best);
                    if (best != cur) changed = true;
                }
                if (!changed) break;
            }
        }
        byte[] out = new byte[N];
        for (int q = 0; q < N; q++) out[q] = (byte) c.resolve(q);
        if (!floor && !deep)
            for (int q = N - 1 - nx; q >= 0; q--) {
                int v = out[q], above = out[q + nx];
                if (Pieces.FAMILY[v] == Pieces.Family.WALL
                        && !Pieces.wallPost(v)
                        && Pieces.FAMILY[above] == Pieces.Family.WALL
                        && Pieces.wallPost(above))
                    out[q] = (byte) Pieces.wall(Pieces.wallLeft(v), Pieces.wallRight(v), Pieces.wallCovered(v), true);
            }
        if (smoothness > 0) {
            orbs.removeIf(o -> !c.fill(o.idx, out[o.idx]));
            for (Orbit o : orbs) {
                int cur = grid[o.idx];
                setOrbit(grid, nx, o.cells, Pieces.FULL);
                boolean safe = true;
                for (int q : o.aff)
                    if (grid[q] != Pieces.FULL && c.resolve(q) != out[q]) {
                        safe = false;
                        break;
                    }
                if (safe) setOrbit(out, nx, o.cells, Pieces.FULL);
                else setOrbit(grid, nx, o.cells, cur);
            }
        }
        double err = 0;
        for (int q = 0; q < N; q++) err += t.kind[q] == 2 ? t.errTab[q][out[q]] : c.err(q, out[q]);
        err /= 256;

        byte[] solid = out.clone();
        if (t.hollow) {
            for (int j = 0; j < ny; j++)
                for (int i = 0; i < nx; i++) {
                    if (solid[j * nx + i] != Pieces.FULL) continue;
                    if (Pieces.isConnector(at(solid, nx, ny, i - 1, j))
                            || Pieces.isConnector(at(solid, nx, ny, i + 1, j))) continue;
                    int below = at(solid, nx, ny, i, j - 1), above = at(solid, nx, ny, i, j + 1);
                    if (floor
                            ? Pieces.isConnector(below) || Pieces.isConnector(above)
                            : Pieces.FAMILY[below] == Pieces.Family.WALL) continue;
                    boolean exposed = !Pieces.EDGE[above][0]
                            || !Pieces.EDGE[below][1]
                            || !Pieces.EDGE[at(solid, nx, ny, i - 1, j)][3]
                            || !Pieces.EDGE[at(solid, nx, ny, i + 1, j)][2];
                    if (!exposed) out[j * nx + i] = Pieces.EMPTY;
                }
        }
        int[] counts = new int[Pieces.COUNT];
        for (byte b : out) counts[b & 0xFF]++;
        Result r = new Result(out, nx, ny, err, t.area, counts, t, floor);
        return s.usesCushions() ? Cushions2D.add(r, solid, s.cushionLevel) : r;
    }

    private static boolean beatsAir(int cand, int best) {
        return best == Pieces.EMPTY && Pieces.isLine(cand);
    }

    private static int at(byte[] g, int nx, int ny, int i, int j) {
        return (i < 0 || j < 0 || i >= nx || j >= ny) ? 0 : g[j * nx + i] & 0xFF;
    }

    private static void setOrbit(byte[] grid, int nx, int[][] cells, int p) {
        for (int[] c : cells) grid[c[1] * nx + c[0]] = (byte) mirrored(p, c[2]);
    }

    private static int mirrored(int p, int turn) {
        return switch (turn) {
            case 0 -> p;
            case 1 -> Pieces.MX[p];
            case 2 -> Pieces.MY[p];
            default -> Pieces.MX[Pieces.MY[p]];
        };
    }

    public static Result run(ShapeSettings s) {
        return solve(Target.build(s), s);
    }
}
