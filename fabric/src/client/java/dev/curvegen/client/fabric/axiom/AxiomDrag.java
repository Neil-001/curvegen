package dev.curvegen.client.fabric.axiom;

import dev.curvegen.client.Lang;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Box;
import dev.curvegen.core.edit.HandleDrag;
import dev.curvegen.core.edit.Orient;
import java.util.Arrays;
import net.minecraft.world.phys.Vec3;

final class AxiomDrag {
    record Handle(boolean move, int x, int y, int z) {
        int[] sign() {
            return new int[] {x, y, z};
        }
    }

    private final AxiomPose start;
    private final ShapeSettings original;
    private final ShapeSettings draft;
    private final Handle handle;
    private final HandleDrag motion;
    private AxiomPose pose;

    AxiomDrag(AxiomPose start, ShapeSettings settings, Handle handle, Vec3 eye, Vec3 look) {
        this.start = start;
        pose = start;
        original = settings.copy();
        draft = original.copy();
        this.handle = handle;
        motion = HandleDrag.box(start.box(), handle.sign(), xyz(eye), xyz(look), 1024);
    }

    private static double[] xyz(Vec3 v) {
        return new double[] {v.x, v.y, v.z};
    }

    AxiomPose pose() {
        return pose;
    }

    Handle handle() {
        return handle;
    }

    String title() {
        return EditShape.title(draft, pose.orient().ownSize(pose.box().size()));
    }

    String coordinates() {
        Box box = pose.box();
        return Lang.tr("curvegen.axiom.coordinates", box.x(), box.y(), box.z());
    }

    boolean current(AxiomPose live, ShapeSettings settings) {
        return start.equals(live) && original.same(settings);
    }

    void update(Vec3 eye, Vec3 look) {
        double[] target = motion.target(xyz(eye), xyz(look));
        Box box = start.box();
        Orient orient = start.orient();
        int[] sign = handle.sign();
        if (handle.move()) {
            double[] from = box.handle(sign);
            int dx = (int) Math.round(target[0] - from[0]);
            int dy = (int) Math.round(target[1] - from[1]);
            int dz = (int) Math.round(target[2] - from[2]);
            pose = start.moved(dx, dy, dz);
            return;
        }
        int[] want = box.dragSize(sign, target, false);
        draft.set(original);
        if (Arrays.equals(want, box.size())) {
            pose = start;
            return;
        }
        boolean[] dragged = new boolean[3];
        for (int a = 0; a < 3; a++) dragged[orient.ownAxis(a)] = sign[a] != 0;
        EditShape shape = EditShape.of(draft);
        shape.resize(orient.ownSize(want), dragged);
        Box fitted = box.fit(sign, false, orient.worldSize(shape.size()));
        pose = start.resized(fitted);
    }

    AxiomPose finish(ShapeSettings settings) {
        if (!handle.move() && !pose.equals(start)) settings.set(draft);
        return pose;
    }
}
