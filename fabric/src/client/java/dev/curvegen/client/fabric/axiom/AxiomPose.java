package dev.curvegen.client.fabric.axiom;

import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.edit.Box;
import dev.curvegen.core.edit.Orient;
import net.minecraft.core.BlockPos;

record AxiomPose(Box box, Orient orient, int pivotX, int pivotZ, int anchorX, int anchorZ) {
    AxiomPose(Box box, Orient orient, int pivotX, int pivotZ) {
        this(box, orient, pivotX, pivotZ, pivotX, pivotZ);
    }

    AxiomPose(Box box, Orient orient) {
        this(box, orient, 2 * box.x() + box.sx(), 2 * box.z() + box.sz());
    }

    static AxiomPose spawn(BlockPos at, EditShape shape, Orient facing) {
        Orient orient = shape.orient(facing);
        return new AxiomPose(Box.spawn(at.getX(), at.getY(), at.getZ(), orient.worldSize(shape.size())), orient);
    }

    AxiomPose refit(EditShape shape) {
        Orient next = shape.orient(orient);
        int[] size = next.worldSize(shape.size());
        if (size[0] == box.sx() && size[2] == box.sz())
            return new AxiomPose(box.refit(size), next, pivotX, pivotZ, anchorX, anchorZ);
        int[] centre = box.pivot();
        int x = Math.min(anchorX, centre[0]);
        int z = Math.min(anchorZ, centre[1]);
        Box fitted =
                new Box(Math.ceilDiv(x - size[0], 2), box.y(), Math.ceilDiv(z - size[2], 2), size[0], size[1], size[2]);
        int[] pivot = fitted.pivot();
        return new AxiomPose(fitted, next, pivot[0], pivot[1], x, z);
    }

    AxiomPose resized(Box fitted) {
        return fitted.sx() == box.sx() && fitted.sz() == box.sz()
                ? new AxiomPose(fitted, orient, pivotX, pivotZ, anchorX, anchorZ)
                : new AxiomPose(fitted, orient);
    }

    AxiomPose moved(int dx, int dy, int dz) {
        return new AxiomPose(
                box.moved(dx, dy, dz), orient, pivotX + 2 * dx, pivotZ + 2 * dz, anchorX + 2 * dx, anchorZ + 2 * dz);
    }

    AxiomPose turn(EditShape shape) {
        return turned(shape, orient.turn());
    }

    AxiomPose tip(EditShape shape, int forward) {
        return turned(shape, shape.tip(orient, forward));
    }

    private AxiomPose turned(EditShape shape, Orient next) {
        Box turned = box.about(new int[] {pivotX, pivotZ}, next.worldSize(shape.size()));
        return new AxiomPose(turned, next, pivotX, pivotZ, anchorX, anchorZ);
    }

    BlockPos origin() {
        return new BlockPos(box.x(), box.y(), box.z());
    }
}
