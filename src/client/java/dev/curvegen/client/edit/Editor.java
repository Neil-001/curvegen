package dev.curvegen.client.edit;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.Lang;
import dev.curvegen.client.LitematicExporter;
import dev.curvegen.client.ModSettings;
import dev.curvegen.client.PaintBlocks;
import dev.curvegen.client.PatternStore;
import dev.curvegen.client.Placement;
import dev.curvegen.client.chroma.Chroma;
import dev.curvegen.client.screen.RadialScreen;
import dev.curvegen.core.Pieces;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Box;
import dev.curvegen.core.edit.HandleMath;
import dev.curvegen.core.edit.Option;
import dev.curvegen.core.edit.Orient;
import dev.curvegen.core.paint.Catalog;
import dev.curvegen.core.paint.Paint;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

public final class Editor {
    private Editor() {}

    private static final ShapeSettings S = CurveGenClient.SETTINGS;
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "curvegen.hologram_solver");
        t.setDaemon(true);
        return t;
    });

    private static final double REACH = 256;
    private static final int UNDO_LIMIT = 100;
    private static final int VERY_LARGE = 1_000_000;
    public static final int MANY_CUSHIONS = 500;

    private record Snapshot(ShapeSettings settings, Box box, Orient orient, int[] follow, int[] pivot) {}

    private static boolean active, locked;
    private static EditShape shape;
    private static Box box;
    private static Orient orient;
    private static int facing;
    private static int[] follow = new int[3];
    private static int[] pivot;
    private static final ArrayDeque<Snapshot> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private static Snapshot last;

    private static boolean dirty;
    private static Future<Object> job;
    private static AtomicBoolean jobCancelled;
    private static long droppingSince;
    private static final long STARVED_MS = 400, SLOW_MS = 1000;
    private static long jobStarted, lastSolveMillis;
    private static ShapeSettings jobSettings, shown;
    private static Map<Pieces.Family, Block> shownChoices;
    private static Map<Pieces.Family, Block> paintChoices, jobPaintChoices, repaintChoices;
    private static Orient jobOrient;
    private static int[] jobOrigin;
    private static Object solved;
    private static Paint shownPaint;
    private static int shownMatcher, jobMatcher;
    private static Future<Object> paintJob;
    private static Hologram hologram;
    private static int blockLimit;
    private static int[] hologramOrigin;
    private static BlockPos viewOrigin;
    private static int viewAge;
    private static boolean viewOverwrite, viewCarve;

    private record Handle(int point, int[] sign) {
        boolean isPoint() {
            return sign == null;
        }

        boolean same(Handle o) {
            return o != null && point == o.point && Arrays.equals(sign, o.sign);
        }
    }

    private static Handle hover;

    private static final class Drag {
        Handle handle;
        Snapshot grab;
        int button;
        int normal = -1, axis = -1;
        double coord;
        double[] offset = new double[3];
        double[] start, target;
        double[] ownPoint, grabHit, dragHit;
        boolean scrolls;
        int away = 1;
        double scroll;
        boolean recorded;
    }

    private static Drag drag;
    private static int swallowed;

    private static boolean screenOpen;
    private static Snapshot beforeScreen;
    private static boolean rebase;
    private static Object editGroup;
    private static Snapshot editStep;

    public static boolean isActive() {
        return active;
    }

    public static boolean isLocked() {
        return locked;
    }

    public static void start() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        reset();
        facing = mc.player.getDirection().get3DDataValue();
        reshape();
        orient = shape.orient(Orient.facing(facing));
        BlockPos at = target(mc);
        box = Box.spawn(at.getX(), at.getY(), at.getZ(), worldSize());
        begin();
    }

    public static boolean restoreLast() {
        if (last == null || Minecraft.getInstance().player == null) return false;
        reset();
        S.set(last.settings);
        reshape();
        orient = last.orient;
        box = last.box;
        begin();
        return true;
    }

    public static boolean hasLast() {
        return last != null;
    }

    private static void reshape() {
        EditShape next = EditShape.of(S);
        if (shape == null || next.getClass() != shape.getClass()) {
            dropJob();
            solved = null;
            hologram = null;
            hologramOrigin = null;
            shown = null;
            shownPaint = null;
            paintJob = null;
            paintChoices = null;
        }
        shape = next;
    }

    private static void adopt() {
        reshape();
        orient = shape.orient(orient);
        Box fitted = box.refit(worldSize());
        if (!fitted.equals(box)) {
            box = fitted;
            pivot = null;
        }
        dirty = true;
    }

    private static void sync() {
        if (active && (shape instanceof Shape3D) != S.is3d()) adopt();
    }

    private static void dropJob() {
        if (job == null) return;
        jobCancelled.set(true);
        job.cancel(false);
        job = null;
    }

    private static void reset() {
        dropJob();
        solved = null;
        hologram = null;
        hologramOrigin = null;
        viewOrigin = null;
        shownPaint = null;
        paintJob = null;
        paintChoices = null;
        undo.clear();
        redo.clear();
        editGroup = null;
        editStep = null;
        drag = null;
        hover = null;
        follow = new int[3];
        pivot = null;
        screenOpen = Minecraft.getInstance().gui.screen() != null;
        beforeScreen = null;
    }

    private static void begin() {
        S.fullConnects = BlockChoices.fullConnects(S);
        locked = true;
        active = true;
        dirty = true;
    }

    private static void end() {
        last = snapshot();
        active = false;
        drag = null;
        hover = null;
        dropJob();
    }

    public static void cancel() {
        if (!active) return;
        end();
        Placement.say(Lang.component("curvegen.editor.cancelled"));
    }

    public static void confirm() {
        Minecraft mc = Minecraft.getInstance();
        if (!active || mc.player == null || mc.level == null) return;
        if (!Placement.canPlace(mc)) {
            Placement.say(Lang.component("curvegen.editor.permission_export").withStyle(ChatFormatting.RED));
            return;
        }
        if (drag != null) endDrag();
        if (hologram == null || dirty || job != null || painting()) {
            Placement.say(Lang.component("curvegen.editor.still_working"));
            return;
        }
        if (hologram.error != null) {
            Placement.say(Lang.component("curvegen.editor.fix_shape", Lang.component(hologram.error))
                    .withStyle(ChatFormatting.RED));
            return;
        }
        if (hologram.size() == 0) {
            Placement.say(Lang.component("curvegen.editor.empty_place"));
            return;
        }
        List<BlockPos> pos = new ArrayList<>(hologram.size());
        List<BlockState> states = new ArrayList<>(hologram.size()), old = new ArrayList<>(hologram.size());
        hologram.collect(mc, origin(), S.overwrite, S.carve, pos, states, old);
        if (pos.isEmpty()) {
            Placement.say(Lang.component("curvegen.editor.occupied"));
            return;
        }
        Placement.place(mc, pos, states, old, hologram.cushions(mc, origin(), S.overwrite, S.carve), S.overwrite);
        end();
    }

    public static String export() {
        Minecraft mc = Minecraft.getInstance();
        if (!active) return Lang.tr("curvegen.editor.no_export");
        if (catchingUp()) return Lang.tr("curvegen.editor.still_working");
        if (hologram.error != null) return Lang.tr("curvegen.editor.fix_shape", Lang.text(hologram.error));
        if (hologram.size() == 0) return Lang.tr("curvegen.editor.empty_export");
        try {
            String author = mc.player != null ? mc.player.getName().getString() : Lang.tr("key.category.curvegen.main");
            String name = LitematicExporter.defaultName(S.gen.name().toLowerCase(java.util.Locale.ROOT));
            return Lang.tr(
                    "curvegen.editor.exported",
                    LitematicExporter.export(hologram.blocks(), hologram.cushions(), name, author)
                            .getFileName()
                            .toString());
        } catch (Exception e) {
            return Lang.tr("curvegen.editor.export_failed", e.getMessage());
        }
    }

    public static boolean catchingUp() {
        if (!active) return false;
        if (hologram != null && !dirty && job == null && stale()) adopt();
        return hologram == null || dirty || job != null || painting();
    }

    private static boolean painting() {
        return paintJob != null || shownPaint != null && !S.paint.same(shownPaint);
    }

    private static boolean stale() {
        return !solvedFor(true);
    }

    private static boolean solvedFor(boolean shownOnly) {
        boolean running = !shownOnly && job != null && !jobCancelled.get();
        ShapeSettings ref = running ? jobSettings : shown;
        if (ref == null || !running && !BlockChoices.CHOICE.equals(shownChoices)) return false;
        if (running && jobPaintChoices != null && !BlockChoices.CHOICE.equals(jobPaintChoices)) return false;
        ShapeSettings now = S.copy();
        now.overwrite = ref.overwrite;
        now.paint.set(ref.paint);
        if (shownOnly || !shape.solveUsesCarve() || !S.carve) now.carve = ref.carve;
        return now.same(ref);
    }

    private static Snapshot snapshot() {
        return new Snapshot(S.copy(), box, orient, follow.clone(), pivot == null ? null : pivot.clone());
    }

    private static int[] worldSize() {
        return orient.worldSize(shape.size());
    }

    private static BlockPos origin() {
        return new BlockPos(hologramOrigin[0], hologramOrigin[1], hologramOrigin[2]);
    }

    private static void record() {
        record(snapshot());
    }

    private static void record(Snapshot before) {
        rebase = true;
        undo.push(before);
        if (undo.size() > UNDO_LIMIT) undo.removeLast();
        redo.clear();
    }

    private static void restore(Snapshot s) {
        rebase = true;
        S.set(s.settings);
        S.fullConnects = BlockChoices.fullConnects(S);
        reshape();
        boolean moved = !s.box.equals(box) || !s.orient.equals(orient);
        box = s.box;
        orient = s.orient;
        follow = s.follow.clone();
        pivot = s.pivot == null ? null : s.pivot.clone();
        if (moved) dirty = true;
        else resolveUnlessPaintOnly();
    }

    private static void resolveUnlessPaintOnly() {
        boolean wasDirty = dirty;
        dirty = true;
        if (!wasDirty && solvedFor(false)) dirty = false;
    }

    public static void undo() {
        StepHold.cancel();
        if (drag != null) endDrag();
        if (undo.isEmpty()) {
            Placement.say(Lang.component("curvegen.editor.no_undo"));
            return;
        }
        redo.push(snapshot());
        restore(undo.pop());
    }

    public static void redo() {
        StepHold.cancel();
        if (drag != null) endDrag();
        if (redo.isEmpty()) {
            Placement.say(Lang.component("curvegen.editor.no_redo"));
            return;
        }
        undo.push(snapshot());
        restore(redo.pop());
    }

    public static Object lastStep() {
        return undo.peek();
    }

    public static boolean retract(Object step) {
        if (step == null || undo.peek() != step) return false;
        restore(undo.pop());
        return true;
    }

    public static void edit(Object group, Runnable change) {
        if (!active) {
            change.run();
            return;
        }
        if (drag != null) endDrag();
        Snapshot before = snapshot();
        change.run();
        S.fullConnects = BlockChoices.fullConnects(S);
        if (S.same(before.settings)) return;
        boolean merges = group != null && group.equals(editGroup) && undo.peek() == editStep;
        if (!merges) {
            record(before);
            editGroup = group;
            editStep = before;
        }
        rebase = true;
        reshape();
        settle();
        boolean wasDirty = dirty;
        adopt();
        if (!wasDirty && solvedFor(false)) dirty = false;
    }

    private static void settle() {
        int[] shift = shape.settle();
        if (shift == null) return;
        Box grown = box.regrown(orient, shift, shape.size());
        if (!grown.equals(box)) {
            box = grown;
            pivot = null;
        }
    }

    private static void translate(int dx, int dy, int dz) {
        if (dx == 0 && dy == 0 && dz == 0) return;
        box = box.moved(dx, dy, dz);
        if (pivot != null) {
            pivot[0] += 2 * dx;
            pivot[1] += 2 * dz;
        }
        for (int[] o : new int[][] {hologramOrigin, jobOrigin})
            if (o != null) {
                o[0] += dx;
                o[1] += dy;
                o[2] += dz;
            }
    }

    private static void turned() {
        if (pivot == null) pivot = box.pivot();
        box = box.about(pivot, worldSize());
        if (!shape.solveUsesOrient() && solved != null && !dirty && job == null)
            rebuild(new int[] {box.x(), box.y(), box.z()});
        else dirty = true;
    }

    private static void rebuild(int[] at) {
        blockLimit = ModSettings.hologramBlockLimit;
        hologram = new Hologram(shape.build(solved, orient), blockLimit);
        shownChoices = paintChoices != null ? paintChoices : new EnumMap<>(BlockChoices.CHOICE);
        hologramOrigin = at;
        viewOrigin = null;
    }

    private static int playerFacing() {
        return Minecraft.getInstance().player.getDirection().get3DDataValue();
    }

    public static void rotate() {
        if (drag != null) return;
        record();
        orient = orient.turn();
        turned();
    }

    public static void tip() {
        if (drag != null) return;
        record();
        orient = shape.tip(orient, playerFacing());
        box = box.refit(worldSize());
        pivot = null;
        dirty = true;
    }

    public static void nudge(Direction d, int amount) {
        if (drag != null || amount == 0) return;
        record();
        int dx = d.getStepX() * amount, dy = d.getStepY() * amount, dz = d.getStepZ() * amount;
        translate(dx, dy, dz);
        if (!locked) {
            follow[0] += dx;
            follow[1] += dy;
            follow[2] += dz;
        }
    }

    public static void nudgeWithView(int amount) {
        nudge(Minecraft.getInstance().player.getNearestViewDirection(), amount);
    }

    public static void bump(int amount) {
        if (drag != null || amount == 0) return;
        Direction d = Minecraft.getInstance().player.getNearestViewDirection();
        int axis = d.getAxis().ordinal();
        int[] sign = new int[3], want = box.size();
        sign[axis] = d.getAxisDirection().getStep();
        want[axis] = Math.max(1, want[axis] + amount);
        Snapshot before = snapshot();
        int own = orient.ownAxis(axis);
        int[] shift = shape.bump(own, sign[axis] * Orient.sign(orient.dir(own)), amount);
        if (shift != null) {
            box = box.regrown(orient, shift, shape.size());
            pivot = null;
        } else resize(box, sign, false, want);
        if (!S.same(before.settings)) {
            record(before);
            dirty = true;
        }
    }

    private static void resize(Box from, int[] sign, boolean symmetric, int[] worldWant) {
        boolean[] dragged = new boolean[3];
        for (int a = 0; a < 3; a++) dragged[orient.ownAxis(a)] = sign[a] != 0;
        shape.resize(orient.ownSize(worldWant), dragged);
        box = from.fit(sign, symmetric, worldSize());
        pivot = null;
    }

    public static void toggleReplace() {
        if (drag != null) endDrag();
        record();
        S.overwrite = !S.overwrite;
        Placement.say(Lang.component("curvegen.editor.replace_status", Lang.optionStatus(S.overwrite)));
    }

    public static void toggleCarve() {
        if (drag != null) endDrag();
        record();
        S.carve = !S.carve;
        if (S.carve && shape.solveUsesCarve()) dirty = true;
        Placement.say(Lang.component("curvegen.editor.carve_status", Lang.optionStatus(S.carve)));
    }

    public static void toggleLock() {
        if (drag != null) endDrag();
        locked = !locked;
        hover = null;
        if (!locked) {
            facing = playerFacing();
            follow = new int[3];
        }
    }

    public static void addPoint() {
        if (!locked || drag != null) return;
        if (shape.points().isEmpty()) {
            Placement.say(Lang.component("curvegen.editor.points_only"));
            return;
        }
        boolean alt = sneaking();
        edit(null, () -> insertAtLook(alt));
    }

    private static boolean sneaking() {
        return Minecraft.getInstance().options.keyShift.isDown();
    }

    private static boolean grid() {
        return shape.pointColumns() > 0;
    }

    private static String full(boolean alt) {
        return Lang.tr(
                grid()
                        ? (alt ? "curvegen.editor.full_columns" : "curvegen.editor.full_rows")
                        : "curvegen.editor.full_points");
    }

    private static String least(boolean alt) {
        return Lang.tr(
                grid()
                        ? (alt ? "curvegen.editor.least_columns" : "curvegen.editor.least_rows")
                        : "curvegen.editor.least_points");
    }

    private static String lookHere() {
        return Lang.tr(grid() ? "curvegen.editor.look_surface" : "curvegen.editor.look_curve");
    }

    private static double[] lookOnCurve() {
        double[] from = toOwn(eye), to = toOwn(new double[] {eye[0] + look[0], eye[1] + look[1], eye[2] + look[2]});
        double[] near = shape.lookAt(from, new double[] {to[0] - from[0], to[1] - from[1], to[2] - from[2]});
        if (near == null) {
            double[] segs = worldCurve();
            double[] world = segs == null ? null : HandleMath.nearestOnSegments(eye, look, segs);
            if (world == null) return null;
            double[] own = toOwn(world);
            near = new double[] {own[0], own[1], own[2], world[3], world[4]};
        }
        return near[3] > HandleMath.scaled(ModSettings.pickRadius * 2, near[4]) ? null : near;
    }

    private static void insertAtLook(boolean alt) {
        double[] near = lookOnCurve();
        if (near == null) Placement.say(Component.literal(lookHere()));
        else if (shape.insertPoint(near, alt) < 0) Placement.say(Component.literal(full(alt)));
    }

    public static void removePoint() {
        if (!locked || drag != null) return;
        if (hover == null || !hover.isPoint()) {
            Placement.say(Lang.component("curvegen.editor.look_remove"));
            return;
        }
        removePoint(hover.point, sneaking());
    }

    public static List<Option> options() {
        if (!active) return List.of();
        List<Option> out = new ArrayList<>(shape.options());
        if (!grid() && !shape.points().isEmpty()) {
            String unlocked = locked ? null : "curvegen.editor.lock_first";
            out.add(new Option.Action(
                    "curvegen.editor.add_point",
                    unlocked != null ? unlocked : lookOnCurve() == null ? "curvegen.editor.menu_look_add" : null,
                    () -> insertAtLook(false)));
            Handle aimed = hover;
            out.add(new Option.Action(
                    "curvegen.editor.remove_point",
                    unlocked != null
                            ? unlocked
                            : aimed == null || !aimed.isPoint() ? "curvegen.editor.menu_look_remove" : null,
                    () -> {
                        if (!shape.removePoint(aimed.point))
                            Placement.say(Lang.component("curvegen.editor.least_points"));
                        hover = null;
                    }));
        }
        return out;
    }

    public static String describe() {
        return active ? shape.describe() : "";
    }

    public static String notReady() {
        if (!active) return Lang.tr("curvegen.editor.no_shape");
        if (hologram == null || dirty || job != null || painting()) return Lang.tr("curvegen.editor.still_working");
        if (hologram.error != null) return Lang.tr("curvegen.editor.fix_shape", Lang.text(hologram.error));
        if (hologram.size() == 0) return Lang.tr("curvegen.editor.empty");
        return null;
    }

    private static void removePoint(int index, boolean alt) {
        Snapshot before = snapshot();
        if (!shape.removePoint(index, alt)) {
            Placement.say(Component.literal(least(alt)));
            return;
        }
        settle();
        record(before);
        hover = null;
        dirty = true;
    }

    public static boolean mouseButton(int button, boolean pressed) {
        int bit = 1 << button;
        if (!pressed) {
            if (drag != null && drag.button == button) endDrag();
            boolean took = (swallowed & bit) != 0;
            swallowed &= ~bit;
            return took;
        }
        if (!active || !locked || Minecraft.getInstance().gui.screen() != null) return false;
        boolean took = false;
        if (drag != null) took = true;
        else if (hover != null) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                beginDrag(hover, button, false);
                took = true;
            } else if (hover.isPoint() && button == InputConstants.MOUSE_BUTTON_RIGHT) {
                removePoint(hover.point, sneaking());
                took = true;
            } else if (hover.isPoint() && button == InputConstants.MOUSE_BUTTON_MIDDLE) {
                Snapshot before = snapshot();
                boolean alt = sneaking();
                int copy = shape.duplicatePoint(hover.point, alt);
                if (copy < 0) Placement.say(Component.literal(full(alt)));
                else {
                    record(before);
                    dirty = true;
                    beginDrag(new Handle(copy, null), button, true);
                }
                took = true;
            }
        }
        if (took) swallowed |= bit;
        return took;
    }

    public static boolean mouseScroll(double amount) {
        if (drag == null || !drag.scrolls) return false;
        drag.scroll += ModSettings.invertDragScroll ? -amount : amount;
        return true;
    }

    private static void beginDrag(Handle h, int button, boolean recorded) {
        Drag d = new Drag();
        d.handle = h;
        d.button = button;
        d.recorded = recorded;
        d.grab = snapshot();
        if (h.isPoint()) {
            d.ownPoint = shape.points().get(h.point);
            d.start = pointInWorld(d.ownPoint);
            int plane = shape.pointPlane();
            d.normal = plane >= 0 ? Orient.worldAxis(orient.dir(plane)) : HandleMath.facingAxis(look);
            d.scrolls = plane < 0;
        } else {
            d.start = box.handle(h.sign);
            d.target = d.start.clone();
            int moving = 0, fixed = -1, only = -1;
            for (int a = 0; a < 3; a++)
                if (h.sign[a] != 0) {
                    moving++;
                    only = a;
                } else fixed = a;
            if (moving == 1) d.axis = only;
            else if (moving == 2) d.normal = fixed;
            else {
                d.normal = HandleMath.facingAxis(look);
                d.scrolls = true;
            }
        }
        if (d.normal >= 0) {
            d.coord = d.start[d.normal];
            d.away = look[d.normal] >= 0 ? 1 : -1;
            double[] hit = HandleMath.onPlane(eye, look, d.normal, d.coord, REACH);
            if (h.isPoint()) {
                d.grabHit = hit == null ? d.start : hit;
                d.dragHit = d.grabHit.clone();
            } else if (hit != null) for (int a = 0; a < 3; a++) d.offset[a] = d.start[a] - hit[a];
        } else {
            double t = HandleMath.alongAxis(eye, look, d.start, d.axis);
            if (!Double.isNaN(t)) d.offset[d.axis] = d.start[d.axis] - t;
        }
        drag = d;
        hover = h;
    }

    private static void endDrag() {
        Drag d = drag;
        drag = null;
        if (!d.recorded && (!S.same(d.grab.settings) || !box.equals(d.grab.box))) record(d.grab);
    }

    private static void updateDrag(Minecraft mc) {
        Drag d = drag;
        if (d.normal >= 0) {
            double coord = d.coord + (d.scrolls ? Math.round(d.scroll) * d.away : 0);
            double[] hit = HandleMath.onPlane(eye, look, d.normal, coord, REACH);
            if (d.handle.isPoint()) {
                if (hit != null) d.dragHit = hit;
                d.dragHit[d.normal] = coord;
            } else {
                if (hit != null) for (int a = 0; a < 3; a++) d.target[a] = hit[a] + d.offset[a];
                d.target[d.normal] = coord;
            }
        } else {
            double t = HandleMath.alongAxis(eye, look, d.start, d.axis);
            if (!Double.isNaN(t) && Math.abs(t - eye[d.axis]) <= REACH) d.target[d.axis] = t + d.offset[d.axis];
        }
        ShapeSettings before = S.copy();
        Box boxBefore = box;
        S.set(d.grab.settings);
        box = d.grab.box;
        if (d.handle.isPoint()) {
            int[] shift = shape.movePoint(d.handle.point, orient.offsetPoint(d.ownPoint, d.grabHit, d.dragHit));
            if (shift != null) box = box.regrown(orient, shift, shape.size());
            pivot = null;
        } else {
            double[] target = new double[3];
            for (int a = 0; a < 3; a++)
                target[a] = d.handle.sign[a] != 0 && (d.axis < 0 || d.axis == a) ? d.target[a] : Double.NaN;
            boolean symmetric = mc.options.keyShift.isDown();
            resize(box, d.handle.sign, symmetric, box.dragSize(d.handle.sign, target, symmetric));
        }
        if (!S.same(before) || !box.equals(boxBefore)) dirty = true;
    }

    private static double[] eye = new double[3], look = {0, 0, 1};

    private static double[] handlePosition(Handle h) {
        return h.isPoint() ? pointInWorld(shape.points().get(h.point)) : box.handle(h.sign);
    }

    private static double[] pointInWorld(double[] point) {
        double[] w = orient.toWorld(point, shape.size());
        return new double[] {box.x() + w[0], box.y() + w[1], box.z() + w[2]};
    }

    private static double[] toOwn(double[] world) {
        return orient.toOwn(new double[] {world[0] - box.x(), world[1] - box.y(), world[2] - box.z()}, shape.size());
    }

    private static double[] worldCurve() {
        double[] own = shape.curve(solved);
        if (own == null) return null;
        int[] size = shape.size();
        double[] out = new double[own.length];
        double[] p = new double[3];
        for (int k = 0; k + 2 < own.length; k += 3) {
            p[0] = own[k];
            p[1] = own[k + 1];
            p[2] = own[k + 2];
            double[] w = orient.toWorld(p, size);
            out[k] = box.x() + w[0];
            out[k + 1] = box.y() + w[1];
            out[k + 2] = box.z() + w[2];
        }
        return out;
    }

    private static final double THIN = 5;

    private static List<Handle> handles() {
        List<Handle> out = new ArrayList<>();
        int n = shape.points().size();
        for (int k = 0; k < n; k++) out.add(new Handle(k, null));
        int[] size = (drag != null ? drag.grab.box : box).size();
        for (int[] sign : Box.handles(size, ModSettings.handleSize * THIN)) out.add(new Handle(-1, sign));
        return out;
    }

    private static BlockPos target(Minecraft mc) {
        HitResult hit = mc.player.pick(128, 1f, false);
        if (hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK)
            return b.getBlockPos().relative(b.getDirection());
        return BlockPos.containing(hit.getLocation());
    }

    public static void tick(Minecraft mc) {
        if (!active) return;
        if (mc.player == null || mc.level == null) {
            end();
            return;
        }

        boolean open = mc.gui.screen() != null;
        if (open && !screenOpen) {
            if (drag != null) endDrag();
            beforeScreen = snapshot();
        }
        if (rebase && beforeScreen != null) beforeScreen = snapshot();
        rebase = false;
        if (!open && screenOpen && beforeScreen != null) {
            Snapshot before = beforeScreen;
            beforeScreen = null;
            S.fullConnects = BlockChoices.fullConnects(S);
            before.settings.fullConnects = S.fullConnects;
            boolean wasDirty = dirty;
            adopt();
            if (!wasDirty && solvedFor(false)) dirty = false;
            if (!S.same(before.settings)) record(before);
        }
        screenOpen = open;
        sync();

        if (!locked && !open) {
            int now = playerFacing();
            if (now != facing) {
                while (facing != now) {
                    facing = Orient.clockwise(facing);
                    orient = orient.turn();
                }
                turned();
            }
            BlockPos at = target(mc);
            Box want = Box.spawn(at.getX() + follow[0], at.getY() + follow[1], at.getZ() + follow[2], box.size());
            translate(want.x() - box.x(), want.y() - box.y(), want.z() - box.z());
        }

        if (job != null && job.isDone()) {
            Object result = null;
            try {
                result = job.get();
            } catch (Exception e) {
                Placement.say(Lang.component("curvegen.editor.build_failed", e.getMessage())
                        .withStyle(ChatFormatting.RED));
            }
            int[] at = jobOrigin;
            job = null;
            jobOrigin = null;
            if (result != null) {
                solved = result;
                paintChoices = jobPaintChoices;
                lastSolveMillis = System.currentTimeMillis() - jobStarted;
                shown = jobSettings;
                shownPaint = jobSettings.paint.copy();
                shownMatcher = jobMatcher;
                droppingSince = 0;
                Box fitted = box.refit(worldSize());
                boolean current = !dirty && (!shape.solveUsesOrient() || orient.equals(jobOrient));
                if (!fitted.equals(box)) {
                    box = fitted;
                    pivot = null;
                    current = false;
                }
                rebuild(current ? new int[] {box.x(), box.y(), box.z()} : at);
            }
        }
        if (dirty && job != null && !jobCancelled.get()) {
            long now = System.currentTimeMillis();
            if (droppingSince == 0) droppingSince = now;
            if (lastSolveMillis > SLOW_MS || now - jobStarted > SLOW_MS || now - droppingSince < STARVED_MS)
                jobCancelled.set(true);
        }
        if (dirty && job == null) {
            dirty = false;
            paintJob = null;
            ShapeSettings copy = S.copy();
            jobSettings = S.copy();
            EditShape solver = shape;
            Orient o = jobOrient = orient;
            jobOrigin = new int[] {box.x(), box.y(), box.z()};
            AtomicBoolean cancelled = jobCancelled = new AtomicBoolean();
            jobStarted = System.currentTimeMillis();
            Paint paint = jobSettings.paint.copy();
            Catalog catalog = paint.on() ? PaintBlocks.catalog(S) : null;
            jobMatcher = Chroma.matcherVersion();
            jobPaintChoices = paint.on() ? new EnumMap<>(BlockChoices.CHOICE) : null;
            job = EXEC.submit(() -> {
                Object r = solver.solve(copy, o, cancelled::get);
                return r == null || cancelled.get() ? r : solver.paint(r, paint, catalog);
            });
        }
        repaint();

        if (hologram != null && blockLimit != ModSettings.hologramBlockLimit && solved != null) rebuild(hologramOrigin);
        if (hologram != null) {
            BlockPos at = origin();
            if (!at.equals(viewOrigin) || viewOverwrite != S.overwrite || viewCarve != S.carve || ++viewAge >= 10) {
                hologram.refresh(mc, at, S.overwrite, S.carve);
                viewOrigin = at;
                viewOverwrite = S.overwrite;
                viewCarve = S.carve;
                viewAge = 0;
            }
        }
    }

    private static void repaint() {
        if (paintJob != null && paintJob.isDone()) {
            Object result = null;
            try {
                result = paintJob.get();
            } catch (Exception e) {
                Placement.say(Lang.component("curvegen.editor.build_failed", e.getMessage())
                        .withStyle(ChatFormatting.RED));
            }
            paintJob = null;
            if (result != null && job == null && !dirty) {
                solved = result;
                paintChoices = repaintChoices;
                rebuild(new int[] {box.x(), box.y(), box.z()});
            }
        }
        if (paintJob == null
                && job == null
                && !dirty
                && solved != null
                && shownPaint != null
                && (!S.paint.same(shownPaint) || S.paint.on() && Chroma.matcherVersion() != shownMatcher)) {
            Paint paint = S.paint.copy();
            Catalog catalog = paint.on() ? PaintBlocks.catalog(S) : null;
            repaintChoices = paint.on() ? new EnumMap<>(BlockChoices.CHOICE) : null;
            EditShape painter = shape;
            Object from = solved;
            shownPaint = paint;
            shownMatcher = Chroma.matcherVersion();
            paintJob = EXEC.submit(() -> painter.paint(from, paint, catalog));
        }
    }

    static final class Lines {
        float[] xyz = new float[1024];
        int[] color = new int[170];
        int n;

        void add(double x1, double y1, double z1, double x2, double y2, double z2, int argb) {
            if (n * 6 + 6 > xyz.length) {
                xyz = Arrays.copyOf(xyz, xyz.length * 2);
                color = Arrays.copyOf(color, xyz.length / 6);
            }
            int o = n * 6;
            xyz[o] = (float) x1;
            xyz[o + 1] = (float) y1;
            xyz[o + 2] = (float) z1;
            xyz[o + 3] = (float) x2;
            xyz[o + 4] = (float) y2;
            xyz[o + 5] = (float) z2;
            color[n++] = argb;
        }

        private static final double NEAR = 0.04;

        void submit(SubmitNodeCollector out, PoseStack ms, double[] cam, double[] forward, double spread) {
            if (n == 0) return;
            Hologram.submit(out, ms, RenderTypes.debugFilledBox(), true, (pose, vc) -> {
                for (int k = 0; k < n; k++) {
                    int o = k * 6;
                    double x1 = xyz[o],
                            y1 = xyz[o + 1],
                            z1 = xyz[o + 2],
                            x2 = xyz[o + 3],
                            y2 = xyz[o + 4],
                            z2 = xyz[o + 5];
                    double near = (x1 - cam[0]) * forward[0] + (y1 - cam[1]) * forward[1] + (z1 - cam[2]) * forward[2];
                    double far = (x2 - cam[0]) * forward[0] + (y2 - cam[1]) * forward[1] + (z2 - cam[2]) * forward[2];
                    if (near < NEAR && far < NEAR) continue;
                    if (near < NEAR) {
                        double t = (NEAR - near) / (far - near);
                        x1 += (x2 - x1) * t;
                        y1 += (y2 - y1) * t;
                        z1 += (z2 - z1) * t;
                        near = NEAR;
                    } else if (far < NEAR) {
                        double t = (NEAR - far) / (near - far);
                        x2 += (x1 - x2) * t;
                        y2 += (y1 - y2) * t;
                        z2 += (z1 - z2) * t;
                        far = NEAR;
                    }
                    double dx = x2 - x1,
                            dy = y2 - y1,
                            dz = z2 - z1,
                            ax = cam[0] - x1,
                            ay = cam[1] - y1,
                            az = cam[2] - z1;
                    double px = dy * az - dz * ay, py = dz * ax - dx * az, pz = dx * ay - dy * ax;
                    double len = Math.sqrt(px * px + py * py + pz * pz);
                    if (len < 1e-9) continue;
                    double a = near * spread / len, b = far * spread / len;
                    vc.addVertex(pose, (float) (x1 - px * a), (float) (y1 - py * a), (float) (z1 - pz * a))
                            .setColor(color[k]);
                    vc.addVertex(pose, (float) (x1 + px * a), (float) (y1 + py * a), (float) (z1 + pz * a))
                            .setColor(color[k]);
                    vc.addVertex(pose, (float) (x2 + px * b), (float) (y2 + py * b), (float) (z2 + pz * b))
                            .setColor(color[k]);
                    vc.addVertex(pose, (float) (x2 - px * b), (float) (y2 - py * b), (float) (z2 - pz * b))
                            .setColor(color[k]);
                }
            });
        }
    }

    private static final int WHITE = 0xE6FFFFFF,
            CURVE = 0xFFFFD24A,
            POINT = 0xFF3F7BE0,
            FACE = 0xFFF2F2F2,
            EDGE = 0xFFF07AD8,
            CORNER = 0xFFFFA646,
            HOT = 0xFF6BFF8A,
            GRID = 0x50FFFFFF,
            POLYGON = 0xAA6EA0FF;
    private static final int HIDDEN_ALPHA = 90;
    private static final int[] KIND_COLOURS = {POINT, FACE, EDGE, CORNER};
    private static final String[] KIND_NAMES = {
        "curvegen.editor.legend.point",
        "curvegen.editor.legend.face",
        "curvegen.editor.legend.edge",
        "curvegen.editor.legend.corner"
    };
    private static int handleKinds;

    private static int handleKind(Handle h) {
        if (h.isPoint()) return 0;
        int moving = 0;
        for (int s : h.sign) if (s != 0) moving++;
        if (!(shape instanceof Shape3D)) {
            if (moving == 1 && h.sign[Orient.worldAxis(orient.dir(2))] != 0) return 1;
            moving++;
        }
        return Math.min(moving, 3);
    }

    public static void render(SubmitNodeCollector out, PoseStack ms, Vec3 cam) {
        Minecraft mc = Minecraft.getInstance();
        if (!active || mc.player == null) return;
        sync();
        Vector3fc forward = mc.gameRenderer.mainCamera().forwardVector();
        eye = new double[] {cam.x, cam.y, cam.z};
        look = new double[] {forward.x(), forward.y(), forward.z()};

        Screen screen = mc.gui.screen();
        boolean aiming = locked && screen == null, editing = aiming || locked && screen instanceof RadialScreen;
        if (drag != null) {
            if (aiming) updateDrag(mc);
            else endDrag();
        }
        List<Handle> handles = editing ? handles() : List.of();
        List<double[]> at = new ArrayList<>(handles.size());
        for (Handle h : handles) at.add(handlePosition(h));
        if (aiming && drag == null) {
            int k = HandleMath.pick(eye, look, at, ModSettings.pickRadius);
            hover = k < 0 ? null : handles.get(k);
        } else if (!editing) hover = null;

        double ox = box.x(), oy = box.y(), oz = box.z();
        double cx = cam.x - ox, cy = cam.y - oy, cz = cam.z - oz;
        float width = mc.getWindow().getAppropriateLineWidth();

        if (hologram != null && hologramOrigin != null) {
            double hx = hologramOrigin[0] - ox, hy = hologramOrigin[1] - oy, hz = hologramOrigin[2] - oz;
            ms.pushPose();
            ms.translate(hx - cx, hy - cy, hz - cz);
            boolean camWet = mc.gameRenderer.mainCamera().getFogType() == FogType.WATER;
            hologram.submit(out, ms, camWet, (float) ModSettings.hologramOpacity, cx - hx, cy - hy, cz - hz);
            ms.popPose();
        }

        ms.pushPose();
        ms.translate(-cx, -cy, -cz);
        Lines solid = new Lines(), faint = new Lines();
        int sx = box.sx(), sy = box.sy(), sz = box.sz();
        for (int a = 0; a <= 1; a++)
            for (int b = 0; b <= 1; b++) {
                solid.add(0, a * sy, b * sz, sx, a * sy, b * sz, WHITE);
                solid.add(a * sx, 0, b * sz, a * sx, sy, b * sz, WHITE);
                solid.add(a * sx, b * sy, 0, a * sx, b * sy, sz, WHITE);
            }
        double[] curve = worldCurve();
        if (curve != null)
            for (int k = 0; k + 5 < curve.length; k += 6)
                solid.add(
                        curve[k] - ox,
                        curve[k + 1] - oy,
                        curve[k + 2] - oz,
                        curve[k + 3] - ox,
                        curve[k + 4] - oy,
                        curve[k + 5] - oz,
                        CURVE);
        if (editing) {
            int points = 0, cols = shape.pointColumns();
            while (points < handles.size() && handles.get(points).isPoint()) points++;
            for (int k = 0; k < points; k++) {
                double[] p = at.get(k);
                for (int next : new int[] {cols > 0 && (k + 1) % cols == 0 ? -1 : k + 1, cols > 0 ? k + cols : -1}) {
                    if (next < 0 || next >= points) continue;
                    double[] q = at.get(next);
                    faint.add(p[0] - ox, p[1] - oy, p[2] - oz, q[0] - ox, q[1] - oy, q[2] - oz, POLYGON);
                }
            }
        }
        if (drag != null) grid(faint, ox, oy, oz);
        double spread = width
                / 2
                * Math.tan(Math.toRadians(mc.gameRenderer.mainCamera().getFov()) / 2)
                * 2
                / mc.getWindow().getHeight();
        double[] camHere = {cx, cy, cz};
        solid.submit(out, ms, camHere, look, spread);
        faint.submit(out, ms, camHere, look, spread);

        int kinds = 0;
        for (Handle h : handles) kinds |= 1 << handleKind(h);
        handleKinds = kinds;
        if (!handles.isEmpty()) {
            double base = ModSettings.handleSize;
            for (boolean through : new boolean[] {true, false})
                Hologram.submit(
                        out, ms, through ? Hologram.throughWalls() : RenderTypes.debugFilledBox(), true, (pose, vc) -> {
                            VertexConsumer fill = through ? Hologram.lit(vc) : vc;
                            for (int k = 0; k < handles.size(); k++) {
                                Handle h = handles.get(k);
                                double[] p = at.get(k);
                                boolean hot = h.same(hover);
                                double dist = Math.sqrt((p[0] - eye[0]) * (p[0] - eye[0])
                                        + (p[1] - eye[1]) * (p[1] - eye[1])
                                        + (p[2] - eye[2]) * (p[2] - eye[2]));
                                double r = HandleMath.scaled(base, dist) / 2 * (hot ? 1.35 : 1);
                                int color = hot ? HOT : KIND_COLOURS[handleKind(h)];
                                if (through) color = ARGB.color(HIDDEN_ALPHA, color);
                                if (drag != null && !h.same(drag.handle)) color = HandleMath.dimmed(color);
                                double x = p[0] - ox, y = p[1] - oy, z = p[2] - oz;
                                Hologram.filledBox(
                                        pose, fill, x - r, y - r, z - r, x + r, y + r, z + r, color, cx, cy, cz);
                            }
                        });
        }
        ms.popPose();
    }

    private static void grid(Lines lines, double ox, double oy, double oz) {
        Drag d = drag;
        double[] p = handlePosition(d.handle);
        int reach = 8;
        if (d.normal < 0) {
            double[] a = p.clone(), b = p.clone();
            a[d.axis] -= reach * 2;
            b[d.axis] += reach * 2;
            lines.add(a[0] - ox, a[1] - oy, a[2] - oz, b[0] - ox, b[1] - oy, b[2] - oz, GRID);
            return;
        }
        int u = (d.normal + 1) % 3, v = (d.normal + 2) % 3;
        double cu = Math.floor(p[u]), cv = Math.floor(p[v]);
        for (int k = -reach; k <= reach + 1; k++) {
            double[] a = p.clone(), b = p.clone();
            a[u] = b[u] = cu + k;
            a[v] = cv - reach;
            b[v] = cv + reach + 1;
            lines.add(a[0] - ox, a[1] - oy, a[2] - oz, b[0] - ox, b[1] - oy, b[2] - oz, GRID);
            a = p.clone();
            b = p.clone();
            a[v] = b[v] = cv + k;
            a[u] = cu - reach;
            b[u] = cu + reach + 1;
            lines.add(a[0] - ox, a[1] - oy, a[2] - oz, b[0] - ox, b[1] - oy, b[2] - oz, GRID);
        }
    }

    static String key(KeyMapping k) {
        return k.getTranslatedKeyMessage().getString();
    }

    public static void renderHud(GuiGraphicsExtractor dc) {
        renderEditorHud(dc);
        if (!Capture.isActive()) Placement.renderMessage(dc);
    }

    private static void renderEditorHud(GuiGraphicsExtractor dc) {
        Minecraft mc = Minecraft.getInstance();
        if (!active || Capture.isActive() || mc.player == null || mc.gui.screen() != null) return;
        StepHold.renderBar(dc);
        boolean info = ModSettings.showShapeInfo, hints = ModSettings.showKeyHints;
        HudPanel panel = new HudPanel();
        if (info) panel.title(describe());
        if (!Placement.canPlace(mc)) panel.note(Lang.tr("curvegen.editor.permission_edit"), HudPanel.ERROR);
        if (hologram != null && hologram.error != null) panel.note(Lang.text(hologram.error), HudPanel.ERROR);
        else if (hologram == null) panel.note(Lang.tr("curvegen.editor.working"), HudPanel.TEXT);
        else {
            int skipped = hologram.size() - hologram.placing();
            String what = Lang.tr(
                    S.carve
                            ? (skipped > 0 ? "curvegen.editor.counts_carve_skipped" : "curvegen.editor.counts_carve")
                            : (skipped > 0 ? "curvegen.editor.counts_skipped" : "curvegen.editor.counts"),
                    hologram.placing(),
                    skipped,
                    hologram.clearing());
            boolean updating = dirty || job != null || painting();
            String idle = what, busy = Lang.tr("curvegen.editor.updating");
            if (!info) what = updating ? busy : "";
            else if (updating) what = Lang.tr("curvegen.editor.counts_updating", what);
            panel.aside(what, info ? idle : busy, busy);
            if (!hologram.isDrawn()) panel.note(Lang.tr("curvegen.editor.outline_only"), HudPanel.NOTICE);
            int cushions = hologram.placingCushions();
            if (cushions > MANY_CUSHIONS)
                panel.note(Lang.tr("curvegen.editor.many_cushions", cushions), HudPanel.NOTICE);
            else if (info && cushions > 0) panel.note(Lang.tr("curvegen.editor.cushions", cushions), HudPanel.MUTED);
            if (hologram.size() > VERY_LARGE)
                panel.note(
                        Lang.tr(
                                "curvegen.editor.million_blocks",
                                String.format(java.util.Locale.ROOT, "%.1f", hologram.size() / 1e6)),
                        HudPanel.NOTICE);
        }
        if (info && !locked) panel.note(Lang.tr("curvegen.editor.unlocked"), HudPanel.NOTICE);
        if (info && S.paint.on()) panel.note(paintNote(), HudPanel.MUTED);

        if (hints) {
            boolean points = locked && !shape.points().isEmpty();
            panel.gridRow()
                    .hint(hint("curvegen.editor.hint.place"), cap(CurveGenClient.CONFIRM))
                    .hint(hint("curvegen.editor.hint.cancel"), cap(CurveGenClient.CANCEL))
                    .hint(hint("curvegen.editor.hint.menu"), cap(CurveGenClient.RADIAL))
                    .hint(
                            hint(locked ? "curvegen.editor.hint.unlock" : "curvegen.editor.hint.lock"),
                            cap(CurveGenClient.LOCK));
            panel.gridRow()
                    .hint(hint("curvegen.editor.hint.undo"), cap(CurveGenClient.UNDO))
                    .hint(hint("curvegen.editor.hint.redo"), cap(CurveGenClient.REDO))
                    .hint(hint("curvegen.editor.hint.rotate"), cap(CurveGenClient.ROTATE))
                    .hint(hint("curvegen.editor.hint.tip"), cap(CurveGenClient.TIP));
            panel.row()
                    .hint(hint("curvegen.editor.hint.move"), cap(CurveGenClient.FORWARD), cap(CurveGenClient.BACK))
                    .hint(
                            hint("curvegen.editor.hint.resize"),
                            cap(CurveGenClient.BUMP_OUT),
                            cap(CurveGenClient.BUMP_IN));
            if (points)
                panel.row()
                        .hint(
                                hint(grid() ? "curvegen.editor.hint.add_row" : "curvegen.editor.hint.add_point"),
                                cap(CurveGenClient.ADD_POINT))
                        .hint(
                                hint(grid() ? "curvegen.editor.hint.remove_row" : "curvegen.editor.hint.remove_point"),
                                cap(CurveGenClient.REMOVE_POINT));
            panel.row()
                    .hint(hint("curvegen.editor.hint.replace"), cap(CurveGenClient.REPLACE), toggle(S.overwrite))
                    .hint(hint("curvegen.editor.hint.carve"), cap(CurveGenClient.CARVE), toggle(S.carve));
            if (locked && handleKinds != 0) {
                panel.row().hint(Lang.tr("curvegen.editor.legend.title"));
                for (int k = 3; k >= 0; k--)
                    if ((handleKinds & 1 << k) != 0) panel.swatch(KIND_COLOURS[k], Lang.tr(KIND_NAMES[k]));
                if (hover != null) panel.swatch(HOT, Lang.tr("curvegen.editor.legend.aimed"));
            }
        }
        int width = dc.guiWidth() < 480 ? dc.guiWidth() - 8 : 340;
        panel.maxBottom(dc.guiHeight() / 2 - 8).render(dc, 4, 4, width);

        Handle aimed = hover;
        if (hints && locked && aimed != null) {
            String tip = !aimed.isPoint()
                    ? Lang.tr("curvegen.editor.hint.drag_handle", Lang.tr(KIND_NAMES[handleKind(aimed)]))
                    : Lang.tr(grid() ? "curvegen.editor.hint.drag_surface_point" : "curvegen.editor.hint.drag_point");
            HudPanel.labelAbove(dc, mc.font, tip, dc.guiWidth() / 2, Placement.messageTop(dc) - 4, HudPanel.TEXT);
        }
    }

    private static String hint(String key) {
        return Lang.tr(key, HudPanel.FIRST, HudPanel.SECOND);
    }

    private static String paintNote() {
        Paint p = S.paint;
        return switch (p.source) {
            case PATTERN -> Lang.tr("curvegen.editor.painted.pattern", PatternStore.shownName(p.pattern));
            case MIX -> Lang.tr("curvegen.editor.painted.mix", PatternStore.shownName(p.mix.name));
            case GRADIENT -> Lang.tr("curvegen.editor.painted.gradient", p.gradient.name);
            case OFF -> "";
        };
    }

    private static HudPanel.Token cap(KeyMapping k) {
        return HudPanel.key(key(k));
    }

    private static HudPanel.Token toggle(boolean on) {
        return HudPanel.value(Lang.optionStatus(on).getString(), on ? HudPanel.ON : HudPanel.MUTED);
    }
}
