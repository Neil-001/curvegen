package dev.curvegen.client.fabric.axiom;

import static org.junit.jupiter.api.Assertions.*;

import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Box;
import dev.curvegen.core.edit.Orient;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class AxiomPoseTest {
    private static final BlockPos AT = new BlockPos(-9, 75, -12);
    private static final Orient NORTH = Orient.facing(Orient.NORTH);

    @Test
    void turnsAndTipsPreserveThePivotAcrossUnchangedMenuVisits() {
        ShapeSettings s = new ShapeSettings();
        s.gen = ShapeSettings.Gen.ELLIPSOID;
        s.e3W = 8;
        s.e3H = 4;
        s.e3D = 5;
        EditShape shape = EditShape.of(s);
        AxiomPose start = AxiomPose.spawn(AT, shape, NORTH);
        assertEquals(new Box(-13, 75, -14, 8, 4, 5), start.box());
        AxiomPose turned = start.turn(shape);
        assertEquals(new Box(-12, 75, -16, 5, 4, 8), turned.box());
        assertEquals(NORTH.turn(), turned.orient());
        AxiomPose tipped = start.tip(shape, Orient.NORTH);
        assertEquals(new Box(-13, 75, -14, 8, 5, 4), tipped.box());
        assertEquals(NORTH.tip(Orient.NORTH), tipped.orient());
        for (int i = 1; i < 4; i++) {
            turned = turned.refit(shape).turn(shape);
            tipped = tipped.refit(shape).tip(shape, Orient.NORTH);
        }
        assertEquals(start, turned);
        assertEquals(start, tipped);
    }

    @Test
    void tipUpdatesFloorAndResizingRefitsTheBoxBeforeTurning() {
        ShapeSettings s = new ShapeSettings();
        s.gen = ShapeSettings.Gen.ELLIPSE;
        s.eW = 10;
        s.eH = 7;
        s.depth = 2;
        EditShape shape = EditShape.of(s);
        AxiomPose wall = AxiomPose.spawn(AT, shape, NORTH);
        AxiomPose floor = wall.tip(shape, Orient.WEST);
        assertTrue(s.floor);
        assertEquals(new Orient(Orient.EAST, Orient.NORTH, Orient.UP), floor.orient());
        assertArrayEquals(new int[] {10, 2, 7}, floor.box().size());
        assertEquals(wall, floor.tip(shape, Orient.EAST));
        assertFalse(s.floor);
        s.floor = true;
        s.eW = 5;
        s.eH = 8;
        AxiomPose resized = wall.refit(shape);
        assertEquals(wall.box().refit(new int[] {5, 2, 8}), resized.box());
        assertEquals(floor.orient(), resized.orient());
        assertEquals(
                resized.box().about(resized.box().pivot(), new int[] {8, 2, 5}),
                resized.turn(shape).box());
    }

    @Test
    void switchingFromTippedVolumeToDrawingRestoresHorizontalAxes() {
        ShapeSettings s = new ShapeSettings();
        s.gen = ShapeSettings.Gen.ELLIPSOID;
        EditShape volume = EditShape.of(s);
        AxiomPose tipped = AxiomPose.spawn(AT, volume, NORTH).tip(volume, Orient.EAST);
        assertEquals(Orient.DOWN, tipped.orient().x());
        s.gen = ShapeSettings.Gen.ELLIPSE;
        AxiomPose drawing = tipped.refit(EditShape.of(s));
        assertEquals(NORTH, drawing.orient());
        assertEquals(tipped.box().refit(new int[] {s.eW, s.eH, s.depth}), drawing.box());
        s.gen = ShapeSettings.Gen.ELLIPSOID;
        assertEquals(NORTH, drawing.refit(volume).orient());
    }
}
