package dev.curvegen.client.fabric.axiom;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.curvegen.client.fabric.axiom.AxiomDrag.Handle;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Box;
import dev.curvegen.core.edit.HandleMath;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;

final class AxiomHandles {
    private static final float DEPTH = 0.25f;
    private static final Identifier WHITE = Identifier.fromNamespaceAndPath("curvegen", "textures/white.png");
    private static final int INK = 0xFF142131, HOT = 0xFFFFE65A;
    private static final int[] AXES = {0xFFFF6464, 0xFF54ED90, 0xFF56ABFF};
    private static final int[] RESIZE = {0, 0xFFFFFFFF, 0xFFEF8BDB, 0xFFFFAB4B};
    private static final Vec3[] UNIT = {Vec3.X_AXIS, Vec3.Y_AXIS, Vec3.Z_AXIS};

    private record Grip(Handle handle, Vec3 point, Vec3 direction, int color, double depth) {}

    private record Edge(Vec3 a, Vec3 b) {}

    private final List<Grip> grips = new ArrayList<>();
    private final List<Edge> edges = new ArrayList<>();
    private final Vec3 eye;
    private final Quaternionf camera;
    private final double scale;
    private final Vec3 center;

    AxiomHandles(Box start, Box box, Vec3 eye, Quaternionfc camera, float projection) {
        this.eye = eye;
        this.camera = new Quaternionf(camera);
        scale = 360 * Math.abs(projection);
        Vec3 middle = view(box.handle(new int[3]));
        center = project(middle);
        for (int axis = 0; axis < 3; axis++) {
            for (int i = 0; i < 4; i++) {
                int[] sign = new int[3];
                sign[axis] = -1;
                sign[(axis + 1) % 3] = 2 * (i & 1) - 1;
                sign[(axis + 2) % 3] = (i & 2) - 1;
                Vec3 a = view(box.handle(sign));
                sign[axis] = 1;
                Vec3 b = view(box.handle(sign));
                if (a.z > -0.05 && b.z > -0.05) continue;
                edges.add(new Edge(project(clip(a, b)), project(clip(b, a))));
            }
        }
        for (int[] sign : Box.handles(start.size(), 0.75)) {
            Vec3 v = view(box.handle(sign));
            Vec3 point = project(v);
            if (point == null) continue;
            int kind = Math.abs(sign[0]) + Math.abs(sign[1]) + Math.abs(sign[2]);
            grips.add(new Grip(new Handle(false, sign[0], sign[1], sign[2]), point, null, RESIZE[kind], -v.z));
        }
        if (center != null) arrows(middle);
        grips.sort(Comparator.comparingDouble(Grip::depth).reversed());
    }

    private static Vec3 clip(Vec3 p, Vec3 q) {
        return p.z <= -0.05 ? p : p.lerp(q, (-0.05 - p.z) / (q.z - p.z));
    }

    private Vec3 view(double[] world) {
        return rotate(new Vec3(world[0], world[1], world[2]).subtract(eye));
    }

    private Vec3 rotate(Vec3 v) {
        return new Vec3(camera.transformInverse(v.toVector3f()));
    }

    private Vec3 project(Vec3 v) {
        return v.z > -0.04 ? null : new Vec3(-scale * v.x / v.z, -scale * v.y / v.z, 0);
    }

    private void arrows(Vec3 middle) {
        for (int a = 0; a < 3; a++) {
            Vec3 axis = rotate(UNIT[a]);
            Vec3 tangent = axis.subtract(middle.scale(axis.z / middle.z));
            if (tangent.length() < 0.06) continue;
            Vec3 dir = tangent.normalize();
            for (Grip g : grips) {
                if (g.direction != null && g.direction.dot(dir) > 0.85) dir = dir.reverse();
            }
            int length = 44;
            Vec3 end = center.add(dir.scale(length));
            while (crowded(end)) {
                length += 20;
                end = center.add(dir.scale(length));
            }
            grips.add(new Grip(
                    new Handle(true, a == 0 ? 1 : 0, a == 1 ? 1 : 0, a == 2 ? 1 : 0), end, dir, AXES[a], -middle.z));
        }
    }

    private boolean crowded(Vec3 point) {
        for (Grip g : grips) if (g.point.distanceTo(point) < 17) return true;
        return false;
    }

    AxiomDrag grab(AxiomPose pose, ShapeSettings settings, Vec3 look) {
        Handle hit = pick(look);
        return hit == null ? null : new AxiomDrag(pose, settings, hit, eye, look);
    }

    Handle pick(Vec3 look) {
        Vec3 cursor = look == null ? null : project(rotate(look));
        if (cursor == null) return null;
        Grip nearest = null;
        double best = 1;
        for (Grip g : grips) {
            double pixels = cursor.distanceTo(g.point);
            double distance = g.handle.move() ? pixels / 12 : pixels <= 5 ? 0 : pixels / 9;
            if (distance < best || distance == best && nearest != null && g.depth < nearest.depth) {
                best = distance;
                nearest = g;
            }
        }
        if (nearest != null) return nearest.handle;
        for (Grip g : grips) {
            if (g.direction == null) continue;
            Vec3 offset = cursor.subtract(center);
            double along = offset.dot(g.direction);
            if (along > 13
                    && along < center.distanceTo(g.point)
                    && offset.subtract(g.direction.scale(along)).length() <= 5) return g.handle;
        }
        return null;
    }

    void submit(SubmitNodeCollector out, PoseStack stack, Handle hot, AxiomDrag drag) {
        boolean dragging = drag != null;
        stack.pushPose();
        stack.rotate(camera);
        stack.translate(0, 0, -DEPTH);
        stack.scale((float) (DEPTH / scale), (float) (DEPTH / scale), DEPTH);
        out.submitCustomGeometry(stack, RenderTypes.entitySolid(WHITE), (pose, vertices) -> {
            Ink ink = new Ink(pose, vertices);
            for (Edge edge : edges) {
                ink.line(edge.a, edge.b, 1.15, 0xFF465269);
                ink.line(edge.a, edge.b, 0.6, dragging ? HOT : 0xFFDFE8F5);
            }
            for (Grip g : grips) {
                if (g.direction != null) {
                    ink.line(center, g.point, 3, INK);
                    ink.line(center, g.point, 1.6, g.handle.equals(hot) ? HOT : g.color);
                }
            }
            Grip selected = null;
            for (Grip g : grips) {
                if (g.handle.equals(hot)) selected = g;
                else ink.grip(g, 5, dragging ? ARGB.scaleRGB(g.color, (float) HandleMath.DIMMED) : g.color);
            }
            if (selected != null) ink.grip(selected, 7, HOT);
        });
        if (dragging) {
            String label = drag.handle().move() ? drag.coordinates() : drag.title();
            var text = Component.literal(label).getVisualOrderText();
            stack.scale(2, -2, (float) (1 / scale));
            out.submitText(
                    stack,
                    -Minecraft.getInstance().font.width(text) / 2f,
                    154,
                    text,
                    false,
                    Font.DisplayMode.SEE_THROUGH,
                    0xF000F0,
                    HOT,
                    INK,
                    0);
        }
        stack.popPose();
    }

    private static final class Ink {
        private final PoseStack.Pose pose;
        private final VertexConsumer vertices;
        private float layer;

        Ink(PoseStack.Pose pose, VertexConsumer vertices) {
            this.pose = pose;
            this.vertices = vertices;
        }

        void grip(Grip g, double radius, int color) {
            if (g.direction == null) {
                square(g.point, radius + 1.7, INK);
                square(g.point, radius, color);
            } else {
                arrow(g.point, g.direction, radius + 3, INK);
                arrow(g.point, g.direction, radius + 1, color);
            }
        }

        void line(Vec3 a, Vec3 b, double radius, int color) {
            Vec3 side = Vec3.Z_AXIS.cross(b.subtract(a)).normalize().scale(radius);
            quad(a.subtract(side), b.subtract(side), b.add(side), a.add(side), color);
        }

        void square(Vec3 p, double r, int color) {
            quad(p.add(-r, -r, 0), p.add(r, -r, 0), p.add(r, r, 0), p.add(-r, r, 0), color);
        }

        void arrow(Vec3 p, Vec3 dir, double r, int color) {
            Vec3 side = Vec3.Z_AXIS.cross(dir).scale(r);
            Vec3 base = p.subtract(dir.scale(r));
            Vec3 tip = p.add(dir.scale(1.5 * r));
            quad(base.subtract(side), tip, tip, base.add(side), color);
        }

        void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
            layer += 0.0001f;
            vertex(a, color);
            vertex(b, color);
            vertex(c, color);
            vertex(d, color);
        }

        void vertex(Vec3 p, int color) {
            vertices.addVertex(pose, (float) p.x * (1 - layer), (float) p.y * (1 - layer), layer)
                    .setColor(color)
                    .setUv(0.5f, 0.5f)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(0xF000F0)
                    .setNormal(0, 1, 0);
        }
    }
}
