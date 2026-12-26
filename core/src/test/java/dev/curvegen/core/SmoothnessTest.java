package dev.curvegen.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class SmoothnessTest {
    @Test
    void isolatedStepsGiveWayToFullBlocksButDiagonalRunsStay() {
        ShapeSettings s = new ShapeSettings();
        s.fence = s.pane = s.wall = s.shelf = s.trap = false;
        Target t = new Target(3, 3);
        t.mixed(4, (x, y) -> x >= 1.3125 || y < 1.5);
        assertEquals(Pieces.ST_UR, Solver.solve(t, s).at(1, 1));
        s.smoothness = 100;
        assertEquals(Pieces.FULL, Solver.solve(t, s).at(1, 1));
        t.mixed(0, (x, y) -> x >= .5 || y < .5);
        assertEquals(Pieces.ST_UR, Solver.solve(t, s).at(1, 1));
        t.mixed(8, (x, y) -> x >= 2.5 || y < 2.5);
        Solver.Result run = Solver.solve(t, s);
        for (int i = 0; i < 3; i++) assertEquals(Pieces.ST_UR, run.at(i, i));
        assertEquals(24 / 256.0, run.err());
    }

    @Test
    void smoothingPreservesStraightStairRowsAtEveryLevel() {
        ShapeSettings s = new ShapeSettings();
        s.gen = ShapeSettings.Gen.ELLIPSOID;
        Solver3.Result original = Solver3.run(s);
        for (int level = 1; level <= 100; level++) {
            s.smoothness = level;
            Solver3.Result smooth = Solver3.run(s);
            for (int y = 0; y < original.ny(); y++)
                for (int z = 0; z < original.nz(); z++)
                    for (int x = 0; x < original.nx(); x++) {
                        int p = original.at(x, y, z);
                        if (!Pieces3.isStairs(p)) continue;
                        int dx = Pieces3.MX[p] == p ? 1 : 0, dz = Pieces3.MZ[p] == p ? 1 : 0;
                        if (dx + dz == 0 || x + dx >= original.nx() || z + dz >= original.nz()) continue;
                        if (original.at(x + dx, y, z + dz) == p) {
                            assertEquals(p, smooth.at(x, y, z));
                            assertEquals(p, smooth.at(x + dx, y, z + dz));
                        }
                    }
        }
    }

    @Test
    void smoothnessReducesScatteredStairsOnTheSphereWithoutDisablingThem() {
        ShapeSettings s = new ShapeSettings();
        s.gen = ShapeSettings.Gen.ELLIPSOID;
        Solver3.Result original = Solver3.run(s);
        assertEquals(424, stairs(original));
        s.smoothness = 25;
        Solver3.Result medium = Solver3.run(s);
        s.smoothness = 100;
        Solver3.Result smooth = Solver3.run(s);
        assertTrue(stairs(original) > stairs(medium));
        assertTrue(stairs(medium) > stairs(smooth));
        assertTrue(stairs(smooth) > 0);
        assertTrue(smooth.sweeps() <= Solver3.MAX_SWEEPS);
        for (int y = 0; y < smooth.ny(); y++)
            for (int z = 0; z < smooth.nz(); z++)
                for (int x = 0; x < smooth.nx(); x++) {
                    int p = smooth.at(x, y, z);
                    assertEquals(Pieces3.MX[p], smooth.at(smooth.nx() - 1 - x, y, z));
                    assertEquals(Pieces3.MZ[p], smooth.at(x, y, smooth.nz() - 1 - z));
                }
        s.smoothness = 0;
        assertArrayEquals(original.grid(), Solver3.run(s).grid());
    }

    @Test
    void smoothingKeepsThinLinesAndRings() {
        ShapeSettings s = new ShapeSettings();
        s.gen = ShapeSettings.Gen.EQUATION;
        s.qLW = .375;
        assertStrokeKept(s);
        s.gen = ShapeSettings.Gen.ELLIPSE;
        s.eW = s.eH = 15;
        s.eMode = ShapeSettings.EllipseMode.MIDDLE;
        s.eT = .5;
        assertStrokeKept(s);
        s.eW = s.eH = 12;
        s.eMode = ShapeSettings.EllipseMode.INWARDS;
        assertStrokeKept(s);
        s.cushions = true;
        s.eW = 33;
        s.eH = 24;
        s.eT = .9375;
        assertStrokeKept(s);
    }

    private static void assertStrokeKept(ShapeSettings s) {
        s.smoothness = 0;
        byte[] original = Solver.run(s).grid();
        for (int level : new int[] {25, 50, 75, 100}) {
            s.smoothness = level;
            byte[] grid = Solver.run(s).grid();
            for (int i = 0; i < original.length; i++)
                if (original[i] != grid[i])
                    for (int y = 0; y < 16; y++) {
                        int row = Pieces.ROWS[original[i]][y];
                        assertEquals(row, row & Pieces.ROWS[grid[i]][y]);
                    }
        }
    }

    @Test
    void smoothingKeepsThinCurvesAndVerticalColumns() {
        ShapeSettings s = new ShapeSettings();
        s.gen = ShapeSettings.Gen.BEZIER3;
        assertBlocksKept(s);
        s.b3T = .75;
        assertBlocksKept(s);
        s.pts3.clear();
        s.pts3.addAll(List.of(new double[] {4.5, 1, 4.5}, new double[] {4.5, 15, 4.5}));
        s.b3W = s.b3D = 9;
        s.b3T = .4;
        assertBlocksKept(s);
    }

    @Test
    void smoothingKeepsThinShells() {
        ShapeSettings s = new ShapeSettings();
        s.gen = ShapeSettings.Gen.ELLIPSOID;
        s.e3Mode = ShapeSettings.EllipseMode.MIDDLE;
        s.e3W = s.e3H = s.e3D = 7;
        s.e3T = .625;
        assertBlocksKept(s);
        s.e3W = s.e3H = s.e3D = 14;
        s.e3T = .75;
        assertBlocksKept(s);
        s.e3W = s.e3H = s.e3D = 15;
        s.e3T = .4;
        assertBlocksKept(s);
    }

    private static void assertBlocksKept(ShapeSettings s) {
        s.smoothness = 0;
        short[] original = Solver3.run(s).grid();
        for (int level : new int[] {10, 25, 50, 75, 100}) {
            s.smoothness = level;
            short[] grid = Solver3.run(s).grid();
            for (int i = 0; i < original.length; i++)
                if (original[i] != grid[i]) {
                    boolean[] before = Pieces3.voxels(original[i]), after = Pieces3.voxels(grid[i]);
                    for (int q = 0; q < before.length; q++) if (before[q]) assertTrue(after[q]);
                }
        }
    }

    private static int stairs(Solver3.Result result) {
        return Arrays.stream(result.counts(), Pieces3.STAIRS, Pieces3.TRAP_B).sum();
    }
}
