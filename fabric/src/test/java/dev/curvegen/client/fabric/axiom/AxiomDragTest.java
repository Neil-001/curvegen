package dev.curvegen.client.fabric.axiom;

import static org.junit.jupiter.api.Assertions.*;

import dev.curvegen.client.edit.EditShape;
import dev.curvegen.client.fabric.axiom.AxiomDrag.Handle;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Box;
import dev.curvegen.core.edit.Edit2D;
import dev.curvegen.core.edit.Orient;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;

class AxiomDragTest {
    private static final Orient NORTH = Orient.facing(Orient.NORTH);
    private static final BlockPos AT = new BlockPos(0, 0, 0);
    private static final Vec3 EYE = new Vec3(2, 5, 20);

    private static Vec3 ray(AxiomPose pose, Handle handle) {
        double[] p = pose.box().handle(handle.sign());
        return new Vec3(p[0], p[1], p[2]).subtract(EYE);
    }

    @Test
    void movingATurnedBoxKeepsItsUnroundedPivotAndGrabOffset() {
        ShapeSettings s = new ShapeSettings();
        s.gen = ShapeSettings.Gen.ELLIPSE;
        s.eW = 8;
        EditShape shape = EditShape.of(s);
        AxiomPose initial = AxiomPose.spawn(AT, shape, NORTH);
        AxiomPose turned = initial.turn(shape);
        for (int axis = 0; axis < 3; axis++) {
            Handle arrow = new Handle(true, axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
            Vec3 start = ray(turned, arrow);
            Vec3 delta = new Vec3(arrow.x(), arrow.y(), arrow.z());
            AxiomDrag drag = new AxiomDrag(turned, s, arrow, EYE, start.add(delta.scale(1.3)));
            drag.update(EYE, start.add(delta.scale(3.6)));
            AxiomPose moved = drag.finish(s);
            assertEquals(turned.box().moved(2 * arrow.x(), 2 * arrow.y(), 2 * arrow.z()), moved.box());
            assertEquals(
                    initial.box().moved(2 * arrow.x(), 2 * arrow.y(), 2 * arrow.z()),
                    moved.turn(shape).turn(shape).turn(shape).box());
        }
    }

    @Test
    void movingAndResizingVerticallyKeepThePanelsResizeAnchor() {
        ShapeSettings s = new ShapeSettings();
        s.gen = ShapeSettings.Gen.ELLIPSE;
        s.eW = 11;
        EditShape shape = EditShape.of(s);
        AxiomPose initial = AxiomPose.spawn(AT, shape, NORTH);
        s.eW = 12;
        AxiomPose wider = initial.refit(shape);
        Handle arrow = new Handle(true, 1, 0, 0);
        Vec3 from = ray(wider, arrow);
        AxiomDrag move = new AxiomDrag(wider, s, arrow, EYE, from);
        move.update(EYE, from.add(2, 0, 0));
        AxiomPose moved = move.finish(s);
        Handle face = new Handle(false, 0, -1, 0);
        Vec3 bottom = ray(moved, face);
        AxiomDrag resize = new AxiomDrag(moved, s, face, EYE, bottom);
        resize.update(EYE, bottom.add(0, -3, 0));
        AxiomPose taller = resize.finish(s);
        assertEquals(-3, taller.box().y());
        s.eW = 11;
        assertEquals(initial.box().x() + 2, taller.refit(shape).box().x());
    }

    @Test
    void theVisibleFaceWinsWhereThinFaceSquaresOverlap() {
        Box box = new Box(-4, -4, 0, 8, 8, 1);
        Vec3 eye = new Vec3(0, 3, 18);
        AxiomHandles handles = new AxiomHandles(box, box, eye, new Quaternionf(), 1);
        assertEquals(new Handle(false, 0, 0, 1), handles.pick(new Vec3(0, -3, -18)));
    }

    @Test
    void tippedEdgeUsesBothOwnAxesAndReturnsToTheGrabWithoutDrift() {
        ShapeSettings s = new ShapeSettings();
        s.gen = ShapeSettings.Gen.ELLIPSOID;
        s.e3W = 8;
        s.e3H = 7;
        s.e3D = 5;
        EditShape shape = EditShape.of(s);
        AxiomPose pose = AxiomPose.spawn(AT, shape, NORTH).tip(shape, Orient.NORTH);
        Handle edge = new Handle(false, -1, 1, 0);
        Vec3 start = ray(pose, edge);
        AxiomDrag drag = new AxiomDrag(pose, s, edge, EYE, start);
        drag.update(EYE, start.add(-3, 4, 0));
        assertEquals(new Box(-7, 0, -3, 11, 9, 7), drag.pose().box());
        assertArrayEquals(new int[] {8, 7, 5}, shape.size());
        drag.update(EYE, start);
        assertEquals(pose, drag.pose());
        drag.update(EYE, start.add(2, -2, 0));
        assertEquals(new Box(-2, 0, -3, 6, 3, 7), drag.finish(s).box());
        assertArrayEquals(new int[] {6, 7, 3}, shape.size());
    }

    @Test
    void thinningAnAxisKeepsTheGrabbedCornerUntilRelease() {
        Box start = new Box(-3, -3, -3, 6, 6, 6);
        Box thin = new Box(-3, -3, -3, 1, 6, 6);
        Vec3 eye = new Vec3(0, 0, 10);
        Vec3 look = new Vec3(-2, 3, -7);
        Handle corner = new Handle(false, 1, 1, 1);
        assertEquals(corner, new AxiomHandles(start, thin, eye, new Quaternionf(), 1).pick(look));
        assertNotEquals(corner, new AxiomHandles(thin, thin, eye, new Quaternionf(), 1).pick(look));
    }

    @Test
    void cornerDragsInTheFacingPlaneAndKeepsTheOppositeBounds() {
        ShapeSettings s = new ShapeSettings();
        s.gen = ShapeSettings.Gen.ELLIPSOID;
        s.e3W = s.e3H = s.e3D = 6;
        AxiomPose pose = AxiomPose.spawn(AT, EditShape.of(s), NORTH);
        Handle corner = new Handle(false, 1, -1, 1);
        Vec3 start = ray(pose, corner);
        AxiomDrag drag = new AxiomDrag(pose, s, corner, EYE, start);
        drag.update(EYE, start.add(1.6, -3.4, 0));
        assertEquals(new Box(-3, -3, -3, 8, 9, 6), drag.finish(s).box());
    }

    @Test
    void lockedFaceResizesFromTheGroundAndClampsAtTheShapeLimit() {
        ShapeSettings s = new ShapeSettings();
        s.gen = ShapeSettings.Gen.EQUATION;
        s.xmin = s.ymin = "0";
        s.xmax = s.ymax = "10";
        s.qLock = true;
        s.qW = 8;
        AxiomPose pose = AxiomPose.spawn(AT, EditShape.of(s), NORTH);
        Handle face = new Handle(false, 1, 0, 0);
        Vec3 start = ray(pose, face);
        AxiomDrag drag = new AxiomDrag(pose, s, face, EYE, start);
        drag.update(EYE, start.add(600, 0, 0));
        assertEquals(
                new Box(-4, 0, 0, Edit2D.MAX_SIZE, Edit2D.MAX_SIZE, 1),
                drag.pose().box());
        assertTrue(drag.current(pose, s));
        assertFalse(drag.current(pose.turn(EditShape.of(s)), s));
        s.overwrite = !s.overwrite;
        assertFalse(drag.current(pose, s));
        assertEquals(8, s.qW);
    }

    @Test
    void picksWithTheCameraRotationAtWorldScaleAndLeavesSpaceBetweenHandles() {
        Vec3 eye = new Vec3(-20000000, 100, 20000000);
        Box box = new Box(-20000011, 98, 19999996, 1, 4, 8);
        AxiomHandles handles = new AxiomHandles(box, box, eye, new Quaternionf().rotationY((float) Math.PI / 2), 1);
        assertEquals(new Handle(false, 0, 1, 1), handles.pick(new Vec3(-10.5, 2, 4)));
        assertEquals(new Handle(false, 0, 1, 0), handles.pick(new Vec3(-10.5, 2, 0)));
        assertEquals(new Handle(true, 0, 1, 0), handles.pick(new Vec3(-1, 44.0 / 360, 0)));
        assertEquals(new Handle(true, 0, 1, 0), handles.pick(new Vec3(-1, 26.0 / 360, 0)));
        assertNull(handles.pick(new Vec3(-10.5, 1, 2)));
        assertNull(handles.pick(Vec3.X_AXIS));
        assertNull(handles.pick(null));
    }
}
