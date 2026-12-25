package dev.curvegen.core;

import static org.junit.jupiter.api.Assertions.*;

import dev.curvegen.core.Cushions2D.Cushion;
import dev.curvegen.core.ShapeSettings.CushionLevel;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.function.IntPredicate;
import org.junit.jupiter.api.Test;

class Cushions2DTest {
    private static List<ShapeSettings> shapes() {
        List<ShapeSettings> out = new ArrayList<>();
        for (ShapeSettings.EllipseMode mode : ShapeSettings.EllipseMode.values())
            for (int[] size : new int[][] {{9, 9}, {31, 19}, {40, 40}}) {
                ShapeSettings s = new ShapeSettings();
                s.eMode = mode;
                s.eW = size[0];
                s.eH = size[1];
                out.add(s);
            }
        for (double width : new double[] {0.5, 1, 2}) {
            ShapeSettings s = new ShapeSettings();
            s.gen = ShapeSettings.Gen.EQUATION;
            s.qLW = width;
            out.add(s);
            s = s.copy();
            s.gen = ShapeSettings.Gen.BEZIER;
            s.bLW = width;
            out.add(s);
        }
        return out;
    }

    private static Solver.Result with(ShapeSettings s, CushionLevel level) {
        ShapeSettings c = s.copy();
        c.cushions = true;
        c.cushionLevel = level;
        return Solver.run(c);
    }

    private static boolean filled(Solver.Result r, int px, int py) {
        int i = Math.floorDiv(px, 16), j = Math.floorDiv(py, 16);
        return i >= 0
                && j >= 0
                && i < r.nx()
                && j < r.ny()
                && Pieces.MASK[r.at(i, j)][Math.floorMod(py, 16) * 16 + Math.floorMod(px, 16)] != 0;
    }

    private static boolean any(int from, IntPredicate test) {
        for (int k = from; k < from + 16; k++) if (test.test(k)) return true;
        return false;
    }

    private static boolean boundsReach(Solver.Result r, int i, int y) {
        int low = (y - 1) / 16 * 16;
        boolean under = false, over = false;
        for (int py = low; py < low + 16; py++) {
            int at = py;
            if (!any(16 * i, px -> filled(r, px, at))) continue;
            under |= py < y;
            over |= py >= y - 1;
        }
        return under && over;
    }

    private static boolean touches(Solver.Result r, int i, int y, int px) {
        return boundsReach(r, i, y) && any((y - 1) / 16 * 16, py -> filled(r, px, py));
    }

    @Test
    void everyCushionIsHeldAsItsLevelAllows() {
        for (CushionLevel level : CushionLevel.values()) {
            int seen = 0, beside = 0, lapped = 0;
            for (ShapeSettings s : shapes()) {
                Solver.Result r = with(s, level);
                Cushion last = null;
                for (Cushion c : r.cushions()) {
                    String where = level + " " + c;
                    seen++;
                    if (level == CushionLevel.HAND)
                        assertTrue(
                                any(16 * c.i(), px -> filled(r, px, c.y() - 1) && !filled(r, px, c.y())),
                                where + " rests on an open face");
                    if (c.side() == 0) assertTrue(boundsReach(r, c.i(), c.y()), where + " is held by its column");
                    else {
                        beside++;
                        int edge = c.side() < 0 ? 16 * c.i() - 1 : 16 * c.i() + 16;
                        assertTrue(touches(r, c.holderI(), c.y(), edge), where + " touches a block beside it");
                    }
                    if (last != null && last.i() == c.i()) {
                        assertTrue(c.y() > last.y(), where + " is in order");
                        if (c.y() < last.y() + CushionColumn.HEIGHT) lapped++;
                    }
                    last = c;
                }
            }
            assertTrue(seen > 50, level + " only used " + seen);
            if (level == CushionLevel.COMMANDS) {
                assertTrue(beside > 0, "some hang on a block beside them");
                assertTrue(lapped > 0, "some overlap");
            } else {
                assertEquals(0, beside, level + " beside");
                assertEquals(0, lapped, level + " overlapping");
            }
        }
    }

    @Test
    void theErrorCountsTheCushions() {
        for (ShapeSettings s : shapes()) {
            if (s.gen == ShapeSettings.Gen.ELLIPSE && s.eMode == ShapeSettings.EllipseMode.THIN) continue;
            for (CushionLevel level : CushionLevel.values()) {
                Solver.Result r = with(s, level);
                boolean[] drawn = new boolean[256 * r.nx() * r.ny()];
                int across = 16 * r.nx();
                for (int k = 0; k < drawn.length; k++) drawn[k] = filled(r, k % across, k / across);
                for (Cushion c : r.cushions())
                    for (int y = c.y(); y < c.y() + CushionColumn.HEIGHT; y++)
                        for (int x = 16 * c.i(); x < 16 * c.i() + 16; x++) drawn[y * across + x] = true;
                int wrong = 0;
                for (int k = 0; k < drawn.length; k++) {
                    int x = k % across, y = k / across, cell = y / 16 * r.nx() + x / 16;
                    if (drawn[k] != ((r.target().row(cell, y % 16) >> x % 16 & 1) != 0)) wrong++;
                }
                assertEquals(wrong / 256.0, r.err(), 1e-9, s.gen + " " + s.eMode + " " + level);
            }
        }
    }

    @Test
    void cushionsNeverMakeTheFitWorse() {
        double[] saved = new double[CushionLevel.values().length];
        List<ShapeSettings> shapes = shapes();
        for (ShapeSettings s : shapes) {
            double plain = Solver.run(s).err();
            for (CushionLevel level : CushionLevel.values()) {
                double err = with(s, level).err();
                assertTrue(err <= plain, s.gen + " " + s.eMode + " " + level);
                saved[level.ordinal()] += (plain - err) / plain / shapes.size();
            }
        }
        assertTrue(saved[0] > 0.015, "by hand " + saved[0]);
        assertTrue(saved[1] > saved[0] + 0.03, "temporary blocks " + saved[1]);
        assertTrue(saved[2] > saved[1] + 0.01, "commands " + saved[2]);
    }

    @Test
    void ellipsesStayEvenFromLeftToRight() {
        for (ShapeSettings s : shapes()) {
            if (s.gen != ShapeSettings.Gen.ELLIPSE) continue;
            for (CushionLevel level : CushionLevel.values()) {
                Solver.Result r = with(s, level);
                for (Cushion c : r.cushions())
                    assertTrue(
                            r.cushions().stream().anyMatch(o -> o.i() == r.nx() - 1 - c.i() && o.y() == c.y()),
                            level + " " + c);
            }
        }
    }

    @Test
    void aHollowShapeHidesNoCushions() {
        ShapeSettings s = new ShapeSettings();
        s.eW = s.eH = 120;
        for (CushionLevel level : CushionLevel.values()) {
            Solver.Result r = with(s, level);
            for (Cushion c : r.cushions()) {
                double x = (c.i() + 0.5 - r.nx() / 2.0) / 60, y = ((c.y() + 2) / 16.0 - r.ny() / 2.0) / 60;
                assertTrue(Math.hypot(x, y) > 0.96, level + " " + c);
            }
        }
    }

    @Test
    void flatShapesHaveNone() {
        ShapeSettings s = new ShapeSettings();
        s.floor = true;
        Solver.Result plain = Solver.run(s), r = with(s, CushionLevel.COMMANDS);
        assertArrayEquals(plain.grid(), r.grid());
        assertTrue(r.cushions().isEmpty());
        s.floor = false;
        assertTrue(Solver.run(s).cushions().isEmpty(), "off unless asked for");
    }

    @Test
    void aHoleTakesTheCushionItHeld() {
        ShapeSettings s = new ShapeSettings();
        s.eMode = ShapeSettings.EllipseMode.OUTWARDS;
        for (CushionLevel level : CushionLevel.values()) {
            Solver.Result r = with(s, level);
            Cushion gone = r.cushions().getFirst();
            int cells = r.nx() * r.ny();
            BitSet hole = new BitSet();
            hole.set(cells + gone.holderJ() * r.nx() + gone.holderI());
            Settle2D settled = Settle2D.of(r, 3, hole, true, () -> false);
            assertEquals(r.cushions(), settled.layer(0).cushions(), "the front layer keeps its own");
            assertFalse(settled.layer(1).cushions().contains(gone));
            for (Cushion c : r.cushions())
                if (Math.abs(c.holderI() - gone.holderI()) > 1 || Math.abs(c.holderJ() - gone.holderJ()) > 1)
                    assertTrue(settled.layer(1).cushions().contains(c), level + " " + c);
        }
    }
}
