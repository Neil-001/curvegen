package dev.curvegen.client.fabric.axiom;

import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.edit.Box;
import dev.curvegen.core.edit.Orient;
import net.minecraft.core.BlockPos;

record AxiomPose(Box box, Orient orient, int pivotX, int pivotZ) {
    AxiomPose(Box box, Orient orient) {
        this(box, orient, 2 * box.x() + box.sx(), 2 * box.z() + box.sz());
    }

    static AxiomPose spawn(BlockPos at, EditShape shape, Orient facing) {
        Orient orient = shape.orient(facing);
        return new AxiomPose(Box.spawn(at.getX(), at.getY(), at.getZ(), orient.worldSize(shape.size())), orient);
    }

    AxiomPose refit(EditShape shape) {
        Orient next = shape.orient(orient);
        Box fitted = box.refit(next.worldSize(shape.size()));
        return fitted.equals(box) ? new AxiomPose(box, next, pivotX, pivotZ) : new AxiomPose(fitted, next);
    }

    AxiomPose turn(EditShape shape) {
        return turned(shape, orient.turn());
    }

    AxiomPose tip(EditShape shape, int forward) {
        return turned(shape, shape.tip(orient, forward));
    }

    private AxiomPose turned(EditShape shape, Orient next) {
        Box turned = box.about(new int[] {pivotX, pivotZ}, next.worldSize(shape.size()));
        return new AxiomPose(turned, next, pivotX, pivotZ);
    }

    BlockPos origin() {
        return new BlockPos(box.x(), box.y(), box.z());
    }
}
