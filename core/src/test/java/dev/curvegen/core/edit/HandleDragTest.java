package dev.curvegen.core.edit;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class HandleDragTest {
    private static final Box BOX = new Box(0, 0, 0, 10, 8, 6);
    private static final double[] NORTH = {0, 0, -1};
    private static final Orient TURNED = new Orient(Orient.NORTH, Orient.UP, Orient.EAST);

    @Test
    void aFaceKeepsItsGrabOffsetAndLastReachableCoordinate() {
        int[] sign = {1, 0, 0};
        double[] eye = {9.75, 4, 13};
        HandleDrag drag = HandleDrag.box(BOX, sign, eye, NORTH, 12);
        assertEquals(0, drag.axis());
        assertFalse(drag.scroll(1));
        assertArrayEquals(BOX.handle(sign), drag.target(eye, NORTH));
        double[] moved = drag.target(eye, new double[] {3, 0, -10});
        assertArrayEquals(new int[] {13, 8, 6}, BOX.dragSize(sign, moved, false));
        assertArrayEquals(new int[] {16, 8, 6}, BOX.dragSize(sign, moved, true));
        assertArrayEquals(moved, drag.target(eye, new double[] {1, 0, -0.001}));
        assertArrayEquals(moved, drag.target(eye, new double[] {2, 0, -1}));
        assertArrayEquals(BOX.handle(sign), drag.target(eye, NORTH));
    }

    @Test
    void bothFacesOnAThinAxisMoveEvenAfterAParallelGrab() {
        Box thin = new Box(0, 0, 0, 10, 1, 6);
        for (int side : new int[] {-1, 1}) {
            int[] sign = {0, side, 0};
            double[] eye = {5, 10, 3};
            HandleDrag drag = HandleDrag.box(thin, sign, eye, new double[] {0, -1, 0}, 20);
            assertArrayEquals(thin.handle(sign), drag.target(eye, new double[] {0, -1, 0}));
            double[] target = drag.target(new double[] {5, side > 0 ? 3 : -2, 13}, NORTH);
            assertArrayEquals(new int[] {10, 3, 6}, thin.dragSize(sign, target, false));
        }
    }

    @Test
    void anEdgeUsesItsFixedPlaneEvenAtAnObliqueAngle() {
        int[] sign = {1, 1, 0};
        double[] eye = {0.25, 7.75, 8}, dir = {2, 0, -1};
        HandleDrag drag = HandleDrag.box(BOX, sign, eye, dir, 12);
        assertEquals(2, drag.normal());
        assertFalse(drag.scroll(-1));
        assertArrayEquals(BOX.handle(sign), drag.target(eye, dir));
        double[] moved = drag.target(new double[] {-2.75, 9.75, 8}, dir);
        assertArrayEquals(new double[] {7, 10, 3}, moved);
        assertArrayEquals(moved, drag.target(eye, new double[] {3, 0, -1}));
        assertArrayEquals(moved, drag.target(eye, new double[] {1, 0, -0.001}));
    }

    @Test
    void aCornerScrollsAwayAlongTheInitialViewEvenWhenTheRayMisses() {
        int[] sign = {1, 1, 1};
        double[] eye = {10.25, 7.75, 16};
        HandleDrag drag = HandleDrag.box(BOX, sign, eye, NORTH, 12);
        assertTrue(drag.scroll(0.3));
        assertArrayEquals(BOX.handle(sign), drag.target(eye, NORTH));
        assertTrue(drag.scroll(0.3));
        assertArrayEquals(new double[] {12, 9, 5}, drag.target(eye, new double[] {2, 1, -11}), 1e-9);
        drag.scroll(2);
        assertArrayEquals(new double[] {12, 9, 3}, drag.target(eye, NORTH), 1e-9);
        assertArrayEquals(new double[] {12, 9, 3}, drag.target(eye, new double[] {1, 0, 0}), 1e-9);
    }

    @Test
    void aFlatPointFollowsItsOwnPlaneAndReversedAxis() {
        double[] own = {1, 2, 3}, eye = {1, 2.25, -4.75}, dir = {2, 0, 10};
        assertArrayEquals(new double[] {3, 2, 5}, BOX.point(TURNED, own));
        HandleDrag drag = HandleDrag.point(BOX, TURNED, own, 2, eye, dir, 20);
        assertEquals(0, drag.normal());
        assertFalse(drag.scroll(1));
        assertArrayEquals(own, drag.target(eye, dir));
        double[] moved = drag.target(new double[] {1, 3.25, -6.75}, dir);
        assertArrayEquals(new double[] {3, 3, 3}, moved, 1e-9);
        assertArrayEquals(moved, drag.target(eye, NORTH));
    }

    @Test
    void aFreePointMovesInTheViewPlaneAndScrollsInOwnCoordinates() {
        double[] own = {1, 2, 3}, eye = {3.25, 2.125, -5}, dir = {0, 0, 1};
        HandleDrag drag = HandleDrag.point(BOX, TURNED, own, -1, eye, dir, 20);
        assertEquals(2, drag.normal());
        assertArrayEquals(own, drag.target(eye, dir));
        assertTrue(drag.scroll(2));
        assertArrayEquals(new double[] {-1, 3, 5}, drag.target(new double[] {5.25, 3.125, -5}, dir));
        assertTrue(drag.scroll(-3));
        assertArrayEquals(new double[] {2, 3, 5}, drag.target(eye, NORTH));
    }
}
