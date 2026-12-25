package dev.curvegen.core;

import static org.junit.jupiter.api.Assertions.*;

import dev.curvegen.core.Cushions3D.Cushion;
import dev.curvegen.core.ShapeSettings.CushionLevel;
import dev.curvegen.core.ShapeSettings.EllipseMode;
import dev.curvegen.core.ShapeSettings.Gen;
import dev.curvegen.core.paint.Painted;
import dev.curvegen.core.paint.Solve3Painter;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class Cushions3DTest {
    private static ShapeSettings shape(Gen gen) {
        ShapeSettings s = new ShapeSettings();
        s.gen = gen;
        return s;
    }

    private static ShapeSettings ellipsoid(int w, int h, int d, EllipseMode mode) {
        ShapeSettings s = shape(Gen.ELLIPSOID);
        s.e3W = w;
        s.e3H = h;
        s.e3D = d;
        s.e3Mode = mode;
        return s;
    }

    private static List<ShapeSettings> shapes() {
        List<ShapeSettings> out = new ArrayList<>(List.of(
                shape(Gen.TORUS),
                shape(Gen.EQUATION3),
                shape(Gen.BEZIER3),
                shape(Gen.SURFACE),
                ellipsoid(13, 10, 16, EllipseMode.FILLED)));
        for (EllipseMode mode : EllipseMode.values()) out.add(ellipsoid(15, 11, 12, mode));
        return out;
    }

    private static ShapeSettings with(ShapeSettings s, CushionLevel level) {
        ShapeSettings c = s.copy();
        c.cushions = true;
        c.cushionLevel = level;
        return c;
    }

    private static boolean filled(Solver3.Result r, int px, int py, int pz) {
        int x = Math.floorDiv(px, 16), y = Math.floorDiv(py, 16), z = Math.floorDiv(pz, 16);
        if (x < 0 || y < 0 || z < 0 || x >= r.nx() || y >= r.ny() || z >= r.nz()) return false;
        int a = Math.floorMod(px, 16), b = Math.floorMod(py, 16), c = Math.floorMod(pz, 16);
        for (int[] box : Pieces3.BOXES[r.at(x, y, z)])
            if (a >= box[0] && a < box[3] && b >= box[1] && b < box[4] && c >= box[2] && c < box[5]) return true;
        return false;
    }

    private static boolean restsOnAnOpenFace(Solver3.Result r, Cushion c) {
        for (int z = 16 * c.z(); z < 16 * c.z() + 16; z++)
            for (int x = 16 * c.x(); x < 16 * c.x() + 16; x++)
                if (filled(r, x, c.y() - 1, z) && !filled(r, x, c.y(), z)) return true;
        return false;
    }

    private static boolean touchesItsHolder(Solver3.Result r, Cushion c) {
        boolean under = false, over = false, beside = false;
        int from = 16 * c.holderY();
        for (int[] b : Pieces3.BOXES[r.at(c.holderX(), c.holderY(), c.holderZ())]) {
            under |= from + b[1] < c.y();
            over |= from + b[4] >= c.y();
            int x0 = 16 * c.holderX() + b[0], x1 = 16 * c.holderX() + b[3];
            int z0 = 16 * c.holderZ() + b[2], z1 = 16 * c.holderZ() + b[5];
            beside |= x1 >= 16 * c.x() && x0 <= 16 * c.x() + 16 && z1 >= 16 * c.z() && z0 <= 16 * c.z() + 16;
        }
        return under && over && beside;
    }

    @Test
    void everyCushionIsHeldAsItsLevelAllows() {
        for (CushionLevel level : CushionLevel.values()) {
            int seen = 0, beside = 0;
            for (ShapeSettings s : shapes()) {
                Solver3.Result r = Solver3.run(with(s, level));
                for (Cushion c : r.cushions()) {
                    String where = s.gen + " " + s.e3Mode + " " + level + " " + c;
                    seen++;
                    if (c.side() != Cushions3D.OWN) beside++;
                    assertEquals(level == CushionLevel.HAND, c.resting(), where);
                    if (c.resting()) assertTrue(restsOnAnOpenFace(r, c), where);
                    assertTrue(touchesItsHolder(r, c), where);
                }
            }
            assertTrue(seen > 50, level + " only used " + seen);
            assertEquals(level == CushionLevel.COMMANDS, beside > 0, level + " beside");
        }
    }

    @Test
    void onlyCommandsOverlapCushions() {
        for (ShapeSettings s : shapes())
            for (CushionLevel level : List.of(CushionLevel.HAND, CushionLevel.TEMPORARY)) {
                var taken = new HashSet<List<Integer>>();
                for (Cushion c : Solver3.run(with(s, level)).cushions())
                    for (int y = c.y(); y < c.y() + CushionColumn.HEIGHT; y++)
                        assertTrue(taken.add(List.of(c.x(), y, c.z())), s.gen + " " + level + " " + c);
            }
    }

    @Test
    void theErrorCountsTheCushions() {
        for (ShapeSettings s : List.of(ellipsoid(9, 7, 8, EllipseMode.FILLED), ellipsoid(9, 7, 8, EllipseMode.THIN))) {
            Shape3 sh = Shapes3Cases.pointByPoint(Shape3.of(s));
            for (CushionLevel level : CushionLevel.values()) {
                Solver3.Result r = Solver3.solve(sh, with(s, level), () -> false);
                BitSet soft = new BitSet();
                for (Cushion c : r.cushions()) {
                    int row = (c.z() * r.nx() + c.x()) * 16 * r.ny() + c.y();
                    soft.set(row, row + CushionColumn.HEIGHT);
                }
                long wrong = 0;
                for (int y = 0; y < r.ny(); y++)
                    for (int z = 0; z < r.nz(); z++)
                        for (int x = 0; x < r.nx(); x++) {
                            int missing = 0, off = 0;
                            for (int q = 0; q < 4096; q++) {
                                int px = 16 * x + q % 16, py = 16 * y + (q >> 8), pz = 16 * z + (q >> 4) % 16;
                                double v = sh.field((px + 0.5) / 16, (py + 0.5) / 16, (pz + 0.5) / 16);
                                boolean want = v >= sh.lo() && v <= sh.hi(),
                                        have = filled(r, px, py, pz) || soft.get((z * r.nx() + x) * 16 * r.ny() + py);
                                if (want && !have) missing++;
                                else if (want != have) off++;
                            }
                            wrong += off + (missing == 4096 ? 0 : missing);
                        }
                assertEquals(wrong / 4096.0, r.err(), 1e-9, s.gen + " " + s.e3Mode + " " + level);
            }
        }
    }

    @Test
    void cushionsLeaveTheBlocksAloneAndNeverMakeTheFitWorse() {
        for (ShapeSettings s : shapes()) {
            Solver3.Result plain = Solver3.run(s);
            assertTrue(plain.cushions().isEmpty(), "off unless asked for");
            for (CushionLevel level : CushionLevel.values()) {
                Solver3.Result r = Solver3.run(with(s, level));
                String where = s.gen + " " + s.e3Mode + " " + level;
                assertArrayEquals(plain.grid(), r.grid(), where);
                assertTrue(r.err() <= plain.err(), where);
                double most = level == CushionLevel.HAND ? 0.98 : level == CushionLevel.TEMPORARY ? 0.92 : 0.89;
                if (s.gen == Gen.SURFACE) assertTrue(r.err() < plain.err() * most, where);
            }
        }
    }

    @Test
    void evenShapesStayEven() {
        for (ShapeSettings s : shapes()) {
            Shape3 sh = Shape3.of(s);
            for (CushionLevel level : CushionLevel.values()) {
                Solver3.Result r = Solver3.run(with(s, level));
                var at = new HashSet<List<Integer>>();
                for (Cushion c : r.cushions()) assertTrue(at.add(List.of(c.x(), c.y(), c.z())), "placed once " + c);
                for (Cushion c : r.cushions()) {
                    if (sh.symX()) assertTrue(at.contains(List.of(r.nx() - 1 - c.x(), c.y(), c.z())), level + " " + c);
                    if (sh.symZ()) assertTrue(at.contains(List.of(c.x(), c.y(), r.nz() - 1 - c.z())), level + " " + c);
                }
            }
        }
    }

    @Test
    void aHoleTakesTheCushionsItHeld() {
        for (CushionLevel level : CushionLevel.values()) {
            ShapeSettings s = with(shape(Gen.SURFACE), level);
            Solver3.Result r = Solver3.run(s);
            Cushion c = r.cushions().getFirst();
            BitSet gone = new BitSet();
            gone.set(r.cell(c.holderX(), c.holderY(), c.holderZ()));
            Solver3.Result near = Solver3.settleNear(r, gone, s.fullConnects, () -> false),
                    all = Solver3.settleAll(r, gone, s.fullConnects, () -> false);
            assertFalse(near.cushions().contains(c), level + " " + c);
            assertTrue(near.cushions().size() >= r.cushions().size() - 8, level + " kept the rest");
            assertEquals(all.cushions(), near.cushions());
        }
    }

    @Test
    void aPaintedCushionFollowsTheBlockThatHoldsIt() {
        Solver3.Result r = Solver3.run(with(shape(Gen.SURFACE), CushionLevel.COMMANDS));
        int blocks = r.grid().length - r.counts()[Pieces3.AIR], families = Pieces.Family.values().length;
        int[] slots = new int[blocks];
        for (int k = 0; k < blocks; k++) slots[k] = k % 3;
        Painted p =
                new Painted(slots, 1, List.of("a", "b", "c"), new int[3], new long[families][4], new long[families][4]);
        int[] colours = Solve3Painter.colourIndex(r, p), holders = r.holders();
        assertEquals(blocks + r.cushions().size(), colours.length);
        for (int n = 0; n < holders.length; n++) {
            Cushion c = r.cushions().get(n);
            int k = 0;
            for (int q = 0; q < r.cell(c.holderX(), c.holderY(), c.holderZ()); q++) if (r.grid()[q] != Pieces3.AIR) k++;
            assertEquals(families + 3 + colours[k], colours[blocks + n]);
        }
    }
}
