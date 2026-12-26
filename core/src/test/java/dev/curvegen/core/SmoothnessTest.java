package dev.curvegen.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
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
        t.mixed(8, (x, y) -> x >= 2.5 || y < 2.5);
        Solver.Result run = Solver.solve(t, s);
        for (int i = 0; i < 3; i++) assertEquals(Pieces.ST_UR, run.at(i, i));
        assertEquals(24 / 256.0, run.err());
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
        assertEquals(original.volume(), smooth.volume());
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

    private static int stairs(Solver3.Result result) {
        return Arrays.stream(result.counts(), Pieces3.STAIRS, Pieces3.TRAP_B).sum();
    }
}
