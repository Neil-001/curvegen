package dev.curvegen.core.edit;

import org.jspecify.annotations.Nullable;

public final class HandleDrag {
    private record Point(Orient orient, double[] own) {}

    private final double[] start, grab;
    private final int axis, normal, away;
    private final double reach;
    private final @Nullable Point point;
    private double[] hit;
    private double scroll;

    public static HandleDrag box(Box box, int[] sign, double[] origin, double[] dir, double reach) {
        int moving = 0, only = -1, fixed = -1;
        for (int a = 0; a < 3; a++)
            if (sign[a] != 0) {
                moving++;
                only = a;
            } else fixed = a;
        return new HandleDrag(
                box.handle(sign), moving == 1 ? only : -1, moving == 2 ? fixed : -1, null, origin, dir, reach);
    }

    public static HandleDrag point(
            Box box, Orient orient, double[] own, int plane, double[] origin, double[] dir, double reach) {
        int normal = plane < 0 ? -1 : Orient.worldAxis(orient.dir(plane));
        return new HandleDrag(box.point(orient, own), -1, normal, new Point(orient, own.clone()), origin, dir, reach);
    }

    private HandleDrag(
            double[] start, int axis, int fixed, @Nullable Point point, double[] origin, double[] dir, double reach) {
        this.start = start;
        this.axis = axis;
        this.point = point;
        this.reach = reach;
        if (axis >= 0) {
            normal = -1;
            away = 0;
            grab = start.clone();
            double t = HandleMath.alongAxis(origin, dir, start, axis);
            if (!Double.isNaN(t)) grab[axis] = t;
        } else {
            normal = fixed >= 0 ? fixed : HandleMath.facingAxis(dir);
            away = fixed >= 0 ? 0 : dir[normal] >= 0 ? 1 : -1;
            double[] initial = HandleMath.onPlane(origin, dir, normal, start[normal], reach);
            grab = initial == null ? start : initial;
        }
        hit = grab.clone();
    }

    public int axis() {
        return axis;
    }

    public int normal() {
        return normal;
    }

    public boolean scroll(double amount) {
        if (away == 0) return false;
        scroll += amount;
        return true;
    }

    public double[] target(double[] origin, double[] dir) {
        if (axis >= 0) {
            double t = HandleMath.alongAxis(origin, dir, start, axis);
            if (Math.abs(t - origin[axis]) <= reach) hit[axis] = t;
        } else {
            double coord = start[normal] + Math.round(scroll) * away;
            double[] next = HandleMath.onPlane(origin, dir, normal, coord, reach);
            if (next != null) hit = next;
            hit[normal] = coord;
        }
        if (point != null) return point.orient.offsetPoint(point.own, grab, hit);
        double[] target = new double[3];
        for (int a = 0; a < 3; a++) target[a] = hit[a] + (start[a] - grab[a]);
        return target;
    }
}
