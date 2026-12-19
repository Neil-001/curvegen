package dev.curvegen.core.edit;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PreviewFitTest {
    private static final int[] SMALL = {128, 8, 8}, BIG = {128, 15, 32}, ROOM = {200, 160}, WIDE = {260, 160};

    @Test
    void eachNewSolveZoomsUntilTheViewMoves() {
        PreviewFit f = new PreviewFit();
        assertTrue(f.refit(SMALL, ROOM, true));
        Object first = new Object(), second = new Object();
        assertTrue(f.zoom(first));
        assertFalse(f.zoom(first));
        assertFalse(f.refit(SMALL, ROOM, true));
        assertTrue(f.zoom(second));
        f.moved();
        assertFalse(f.zoom(new Object()));
    }

    @Test
    void aSizeChangeRefitsAndFollowsAgain() {
        PreviewFit f = new PreviewFit();
        f.refit(SMALL, ROOM, true);
        f.moved();
        assertTrue(f.refit(BIG, ROOM, true));
        assertTrue(f.zoom(new Object()));
    }

    @Test
    void anInvalidShapeOnTheWayToAnotherEquationKeepsAMovedView() {
        PreviewFit f = new PreviewFit();
        f.refit(SMALL, ROOM, true);
        f.zoom(new Object());
        f.moved();
        assertFalse(f.refit(BIG, ROOM, false));
        assertFalse(f.refit(SMALL, ROOM, true));
        assertFalse(f.zoom(new Object()));
    }

    @Test
    void anExplicitFitAppliesEvenToAnInvalidShape() {
        PreviewFit f = new PreviewFit();
        f.refit(SMALL, ROOM, true);
        f.moved();
        f.request();
        assertTrue(f.refit(BIG, ROOM, false));
        assertTrue(f.zoom(new Object()));
    }

    @Test
    void aResizeRefitsEvenWhileTheShapeIsInvalid() {
        PreviewFit f = new PreviewFit();
        f.refit(SMALL, ROOM, true);
        f.moved();
        assertTrue(f.refit(BIG, WIDE, false));
        assertFalse(f.refit(SMALL, WIDE, true));
        assertTrue(f.zoom(new Object()));
    }
}
