package dev.curvegen.client.fabric.axiom;

import static dev.curvegen.client.Lang.tr;

import com.moulberry.axiomclientapi.CustomTool;
import com.moulberry.axiomclientapi.Effects;
import com.moulberry.axiomclientapi.IAxiomWorldRenderContext;
import com.moulberry.axiomclientapi.regions.BlockRegion;
import com.moulberry.axiomclientapi.regions.BooleanRegion;
import com.moulberry.axiomclientapi.service.RegionProvider;
import com.moulberry.axiomclientapi.service.ToolRegistryService;
import com.moulberry.axiomclientapi.service.ToolService;
import dev.curvegen.CurveGen;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.Lang;
import dev.curvegen.client.Placement;
import dev.curvegen.client.edit.Capture;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.client.edit.Editor;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Orient;
import imgui.moulberry92.ImGui;
import imgui.moulberry92.flag.ImGuiHoveredFlags;
import java.util.ServiceLoader;
import java.util.concurrent.CompletionException;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class AxiomTool implements CustomTool {
    private static final ShapeSettings S = CurveGenClient.SETTINGS;
    private final AxiomBridge bridge;
    private final ToolService tools;
    private final RegionProvider regions;
    private final AxiomClipboard clipboard = new AxiomClipboard();
    private final AxiomPanel panel = new AxiomPanel(S);
    private final AxiomStamps stamps = new AxiomStamps();
    private AxiomStamps.Preview shown;
    private AxiomPlan shownActive;
    private String stampProblem;
    private String copyMessage;
    private AxiomPose pose;
    private AxiomHandles handles;
    private AxiomDrag.Handle hover;
    private AxiomDrag drag;
    private boolean draw;
    private Orient lastOrient;
    private AxiomShape shape;
    private AxiomSelection selection;
    private AxiomPlan plan;
    private BlockRegion blocks;
    private BooleanRegion clears;
    private String message;

    private AxiomTool(AxiomBridge bridge) {
        this.bridge = bridge;
        tools = service(ToolService.class);
        regions = service(RegionProvider.class);
    }

    private static <T> T service(Class<T> type) {
        return ServiceLoader.load(type, type.getClassLoader()).findFirst().orElseThrow();
    }

    static Runnable register(AxiomBridge bridge) {
        AxiomTool tool = new AxiomTool(bridge);
        service(ToolRegistryService.class).register(tool);
        LevelRenderEvents.COLLECT_SUBMITS.register(tool::submitHandles);
        return tool::reset;
    }

    @Override
    public String name() {
        return tr("key.category.curvegen.main");
    }

    private void guard(Runnable action) {
        if (bridge.failed()) return;
        try {
            action.run();
        } catch (RuntimeException | LinkageError e) {
            bridge.fail(e);
        }
    }

    @Override
    public void reset() {
        guard(() -> {
            stamps.clear();
            bridge.forget();
            panel.reset();
            lastOrient = null;
            pose = null;
            discardPreview();
        });
    }

    private void submitHandles(LevelSubmitContext ctx) {
        if (!draw) {
            clearHandles();
            return;
        }
        draw = false;
        guard(() -> {
            var camera = ctx.levelState().cameraRenderState;
            AxiomPose shown = drag == null ? pose : drag.pose();
            handles = new AxiomHandles(
                    pose.box(), shown.box(), camera.pos, camera.orientation, camera.projectionMatrix.m11());
            handles.submit(ctx.submitNodeCollector(), ctx.poseStack(), hover, drag);
        });
    }

    private void clearHandles() {
        handles = null;
        drag = null;
        hover = null;
        draw = false;
    }

    private void discardPreview() {
        clearHandles();
        message = null;
        discardPlan();
        if (shape != null) shape.cancel();
        shape = null;
        selection = null;
    }

    private void discardPlan() {
        copyMessage = null;
        plan = null;
        discardRegions();
    }

    private void discardRegions() {
        shown = null;
        shownActive = null;
        if (blocks != null) blocks.clear();
        blocks = null;
        if (clears != null) clears.close();
        clears = null;
    }

    private void refuse(String text) {
        pose = null;
        previewError(text);
    }

    private void previewError(String text) {
        if (shape != null && shape.fitting()) pose = null;
        discardPreview();
        message = text;
    }

    private static boolean busy() {
        return Editor.isActive() || Capture.isActive();
    }

    @Override
    public boolean callUseTool() {
        guard(() -> {
            if (!bridge.active() || busy()) return;
            Vec3 look = tools.getLookDirection();
            if (look == null || drag != null || panel.blocked() != null) return;
            if (handles != null && !stale()) {
                drag = handles.grab(pose, S, look);
                if (drag != null) return;
            }
            BlockHitResult hit = tools.raycastBlock();
            ClientLevel world = Minecraft.getInstance().level;
            if (world == null || hit == null || hit.getType() != HitResult.Type.BLOCK) {
                refuse(tr("curvegen.axiom.target"));
                return;
            }
            bridge.watch(world);
            BlockPos at = hit.getBlockPos().relative(hit.getDirection());
            position(AxiomPose.spawn(at, EditShape.of(S), facing()));
        });
        return true;
    }

    private Orient facing() {
        return lastOrient == null ? Orient.facing(forward()) : lastOrient;
    }

    private int forward() {
        Vec3 look = tools.getLookDirection();
        if (look == null)
            look = new Vec3(Minecraft.getInstance().gameRenderer.mainCamera().forwardVector());
        return Direction.getApproximateNearest(look.x, 0, look.z).get3DDataValue();
    }

    private void position(AxiomPose next) {
        clearHandles();
        message = null;
        pose = next;
        if (pose == null) return;
        lastOrient = pose.orient();
        if (shape != null && !shape.fitting() && shape.current(pose.orient())) {
            selection = null;
            discardPlan();
            return;
        }
        solve(null);
    }

    private void fitToSelection() {
        ClientLevel world = Minecraft.getInstance().level;
        AxiomSelection selected = AxiomSelection.read();
        String problem = selected.problem();
        if (world == null || !bridge.active()) problem = "curvegen.axiom.changed";
        if (!button("curvegen.axiom.fit", problem == null ? null : tr(problem))) return;
        bridge.watch(world);
        AxiomSelection.Fit fit = selected.fit(S, facing());
        if (fit == null) {
            refuse(tr("curvegen.axiom.fit_size"));
            return;
        }
        AxiomPose next = fit.pose();
        BlockPos origin = next.origin();
        if (!world.isInWorldBounds(origin)
                || !world.isInWorldBounds(origin.offset(
                        next.box().sx() - 1, next.box().sy() - 1, next.box().sz() - 1))) {
            refuse(tr("curvegen.axiom.bounds"));
            return;
        }
        pose = next;
        solve(fit.settings());
        if (shape != null) selection = selected;
    }

    private void solve(ShapeSettings fitted) {
        try {
            var executor = tools.getSharedSingleThreadExecutor();
            boolean active = fitted == null && shape != null && bridge.level() == Minecraft.getInstance().level;
            AxiomShape next = active ? shape.repaint(pose.orient(), executor) : null;
            if (next == null) {
                discardPreview();
                next = new AxiomShape(pose.orient(), executor, fitted);
            } else {
                shape.cancel();
                discardPlan();
            }
            shape = next;
        } catch (RuntimeException e) {
            if (fitted != null) pose = null;
            solveFailed(e);
        }
    }

    private void solveFailed(RuntimeException cause) {
        Throwable error = cause instanceof CompletionException && cause.getCause() != null ? cause.getCause() : cause;
        previewError(
                tr("curvegen.editor.build_failed", error.getMessage() == null ? error.toString() : error.getMessage()));
        CurveGen.LOGGER.warn(message, cause);
    }

    private void edit() {
        panel.reset();
        discardPreview();
        bridge.edit(() -> {
            if (pose != null) position(pose.refit(EditShape.of(S)));
        });
    }

    private AxiomPlan changes(boolean validateStamps) {
        if (selection != null && !selection.equals(AxiomSelection.read())) {
            refuse(tr("curvegen.axiom.changed"));
            return null;
        }
        EditShape.Content content;
        try {
            content = shape.content();
        } catch (RuntimeException e) {
            solveFailed(e);
            return null;
        }
        if (content.error() != null) {
            previewError(tr("curvegen.editor.fix_shape", Lang.text(content.error())));
            return null;
        }
        if (!content.cushions().isEmpty()) {
            previewError(tr("curvegen.axiom.cushions"));
            return null;
        }
        try {
            ClientLevel level = bridge.level();
            AxiomMask mask = AxiomMask.read(level);
            if (validateStamps && !stamps.valid(AxiomSelection.read(), this::block, mask::allows)) {
                message = tr("curvegen.axiom.stamp_changed");
                return null;
            }
            return AxiomPlan.make(content, pose.origin(), S.overwrite, S.carve, this::block, mask::allows);
        } catch (IndexOutOfBoundsException | IllegalStateException e) {
            String problem =
                    tr(e instanceof IndexOutOfBoundsException ? "curvegen.axiom.bounds" : "curvegen.axiom.masked");
            if (validateStamps && stamps.count() > 0) message = problem;
            else refuse(problem);
        }
        return null;
    }

    private BlockState block(BlockPos pos) {
        ClientLevel level = bridge.level();
        if (!level.isInWorldBounds(pos) || !level.isLoaded(pos)) throw new IndexOutOfBoundsException();
        return level.getBlockState(pos);
    }

    private void preview() {
        plan = changes(false);
        if (plan == null) return;
        if (stamps.count() > 0 && plan.size() > AxiomPlan.MAX_SNAPSHOT) {
            refuse(tr("curvegen.axiom.stamp_limit"));
            return;
        }
        if (plan.changes().isEmpty()) {
            refuse(tr("curvegen.axiom.empty"));
            return;
        }
        if (shape.fitting()) panel.reset();
        shape.acceptFit();
        lastOrient = pose.orient();
    }

    private void show(AxiomPlan active) {
        if (shown != null && shownActive == active) return;
        discardRegions();
        shownActive = active;
        shown = stamps.preview(active);
        if (active != null) stampProblem = stamps.blocked(active);
        blocks = regions.createBlock();
        if (shown.cleared() > 0) clears = regions.createBoolean();
        for (AxiomPlan.Change c : shown.changes()) {
            BlockPos pos = c.pos();
            if (c.after().isAir()) clears.add(pos.getX(), pos.getY(), pos.getZ());
            else blocks.addBlock(pos.getX(), pos.getY(), pos.getZ(), c.after());
        }
    }

    private boolean stale() {
        return bridge.level() != Minecraft.getInstance().level || !shape.current(pose.orient());
    }

    private void updateHandles(IAxiomWorldRenderContext rc) {
        Vec3 look = tools.getLookDirection();
        if (drag != null) {
            if (look == null || panel.blocked() != null || !drag.current(pose, S)) drag = null;
            else if (tools.isMouseDown(1)) drag.update(rc.position(), look);
            else {
                AxiomPose next = drag.finish(S);
                drag = null;
                if (!pose.equals(next)) {
                    position(next);
                    return;
                }
            }
        }
        if (handles != null) hover = drag == null ? handles.pick(look) : drag.handle();
        draw = true;
    }

    @Override
    public void render(IAxiomWorldRenderContext rc) {
        if (shape == null && stamps.count() == 0) return;
        guard(() -> {
            if (!bridge.active()) {
                clearHandles();
                return;
            }
            if (bridge.level() != Minecraft.getInstance().level) {
                reset();
                return;
            }
            if (shape != null && (busy() || stale())) refuse(tr("curvegen.axiom.changed"));
            if (plan != null) updateHandles(rc);
            if (shape != null && shape.ready() && plan == null) preview();
            boolean stamped = stamps.count() > 0;
            if (plan == null && !stamped) return;
            boolean moved = drag != null && !drag.pose().equals(pose);
            show(moved && stamped ? null : plan);
            Vec3 offset = Vec3.ZERO;
            if (moved && !stamped) {
                if (!drag.handle().move()) return;
                offset = new Vec3(drag.pose().origin().subtract(pose.origin()));
            }
            if (!blocks.isEmpty()) blocks.render(rc, offset, 0.8f, 0.35f);
            if (clears != null) clears.render(rc, offset, Effects.RED);
        });
    }

    private String blocked() {
        if (busy()) return tr("curvegen.axiom.busy");
        String input = panel.blocked();
        if (input != null) return input;
        if (shape == null) return pose != null && message != null ? message : tr("curvegen.axiom.preview");
        if (drag != null) return tr("curvegen.axiom.release");
        if (plan == null || shownActive != plan || shape.fitting()) return tr("curvegen.axiom.loading");
        if (!bridge.active() || stale()) return tr("curvegen.axiom.changed");
        if (!Placement.canPlace(Minecraft.getInstance())) return tr("curvegen.editor.permission");
        if (!bridge.canBuild()) return tr("curvegen.axiom.build_denied");
        return null;
    }

    private void submit(boolean stamp) {
        if (blocked() != null) return;
        AxiomPlan fresh = changes(true);
        if (fresh == null) return;
        if (!plan.matches(fresh, stamp || stamps.count() > 0)) {
            refuse(tr("curvegen.axiom.changed"));
            return;
        }
        if (stamp) {
            stamps.add(plan, selection);
            stampProblem = stamps.blocked(plan);
            message = null;
            return;
        }
        BlockRegion send = regions.createBlock();
        for (AxiomPlan.Change c : shown.changes()) {
            BlockPos p = c.pos();
            send.addBlock(p.getX(), p.getY(), p.getZ(), c.after());
        }
        int count = shown.changes().size();
        pose = null;
        stamps.clear();
        discardPreview();
        tools.pushBlockRegionChange(send);
        message = tr("curvegen.axiom.submitted", count);
    }

    @Override
    public boolean callConfirm() {
        if (pose == null && stamps.count() == 0) return false;
        guard(() -> submit(false));
        return true;
    }

    @Override
    public boolean callDelete() {
        if (pose == null && stamps.count() == 0) return false;
        reset();
        return true;
    }

    @Override
    public void displayImguiOptions() {
        if (bridge.failed()) {
            text(tr("curvegen.axiom.failed"));
            return;
        }
        guard(this::options);
    }

    private void options() {
        if (busy()) {
            text(tr("curvegen.axiom.busy"));
            return;
        }
        if (shape != null && shape.fitting()) {
            text(tr("curvegen.editor.working"));
            if (stamps.count() > 0) text(tr("curvegen.axiom.stamps", stamps.count()));
            clearButton();
            return;
        }
        if (bridge.level() == null) bridge.watch(Minecraft.getInstance().level);
        boolean changed = panel.choices();
        if (button("curvegen.axiom.edit", stamps.count() == 0 ? null : tr("curvegen.axiom.finish_stamps"))) {
            edit();
            return;
        }
        changed |= panel.options();
        changed |= matchActiveBlock();
        EditShape editing = EditShape.of(S);
        if (changed) position(pose == null ? null : pose.refit(editing));
        ImGui.separator();
        String unpositioned = pose == null ? tr("curvegen.axiom.preview") : null;
        if (button("curvegen.axiom.facing", unpositioned)) position(pose.turn(editing));
        ImGui.sameLine();
        if (button("curvegen.axiom.tip", unpositioned)) position(pose.tip(editing, forward()));
        fitToSelection();
        if (ImGui.checkbox(tr("curvegen.screen.replace"), S.overwrite)) {
            S.overwrite = !S.overwrite;
            position(pose);
        }
        tip(tr("curvegen.screen.on_the_shape_replaces_blocks_already_in_its_way"));
        if (ImGui.checkbox(tr("curvegen.screen.carve"), S.carve)) {
            S.carve = !S.carve;
            position(pose);
        }
        tip(tr(S.is3d() ? "curvegen.screen.carve_3d_tooltip" : "curvegen.screen.carve_2d_tooltip"));
        ImGui.separator();
        if (drag != null) {
            text(drag.title());
            text(drag.coordinates());
        } else if (message != null) text(message);
        else if (plan == null) text(tr(shape == null ? "curvegen.axiom.target" : "curvegen.editor.working"));
        if (stamps.count() > 0) text(tr("curvegen.axiom.stamps", stamps.count()));
        if (shown != null && drag == null)
            text(tr(
                    "curvegen.axiom.counts",
                    shown.changes().size() - shown.cleared(),
                    shown.cleared(),
                    shown.masked()));
        String reason = blocked();
        if (plan != null) {
            if (drag == null) text(tr("curvegen.axiom.handles"));
            text(reason == null ? tr("curvegen.axiom.confirm") : reason);
        }
        if (button("curvegen.screen.apply", reason)) {
            submit(false);
            return;
        }
        beside("curvegen.axiom.stamp");
        String cannotStamp = reason != null || stampProblem == null ? reason : tr(stampProblem);
        if (button("curvegen.axiom.stamp", cannotStamp)) submit(true);
        if (cannotStamp == null) tip(tr("curvegen.axiom.stamp_tip"));
        if (stamps.count() > 0) {
            beside("curvegen.axiom.remove_stamp");
            if (button("curvegen.axiom.remove_stamp", drag == null ? null : tr("curvegen.axiom.release"))) {
                stamps.removeLast();
                discardRegions();
                if (plan != null) message = null;
            }
        }
        clearButton();
        beside("curvegen.axiom.copy");
        String copyReason = plan == null || drag != null || panel.blocked() != null
                ? blocked()
                : !bridge.active() || stale() ? tr("curvegen.axiom.changed") : clipboard.blocked(shape.content());
        if (button("curvegen.axiom.copy", copyReason))
            copyMessage = clipboard.copy(shape.content(), regions::createBlock);
        if (copyReason == null) tip(tr("curvegen.axiom.copy_tip"));
        if (copyMessage != null) text(copyMessage);
    }

    private boolean matchActiveBlock() {
        String blocked = drag != null ? tr("curvegen.axiom.release") : panel.blocked();
        if (bridge.level() == null || bridge.level() != Minecraft.getInstance().level || !bridge.active())
            blocked = tr("curvegen.axiom.changed");
        if (blocked != null) return button("curvegen.axiom.match", blocked);
        AxiomMatch match = AxiomMatch.read(() -> tools.getActiveBlock());
        boolean pressed = button("curvegen.axiom.match", match.problem() == null ? null : tr(match.problem()));
        if (match.problem() == null)
            tip(tr("curvegen.axiom.match_tip", match.block().getName()));
        if (!pressed) return false;
        try {
            return match.apply();
        } catch (RuntimeException | LinkageError e) {
            CurveGen.LOGGER.warn(tr("curvegen.axiom.match_unavailable"), e);
            Placement.say(Lang.component("curvegen.axiom.match_unavailable"));
            return false;
        }
    }

    private void clearButton() {
        boolean stamped = stamps.count() > 0;
        if (button(
                stamped ? "curvegen.axiom.clear_all" : "curvegen.axiom.clear",
                !stamped && pose == null ? tr("curvegen.axiom.preview") : null)) reset();
    }

    private static void beside(String key) {
        float width = ImGui.calcTextSizeX(tr(key)) + 2 * ImGui.getStyle().getFramePaddingX();
        if (ImGui.getItemRectMaxX() + ImGui.getStyle().getItemSpacingX() + width
                <= ImGui.getCursorScreenPosX() + ImGui.getContentRegionAvailX()) ImGui.sameLine();
    }

    private static boolean button(String key, String reason) {
        ImGui.beginDisabled(reason != null);
        boolean pressed = ImGui.button(tr(key));
        ImGui.endDisabled();
        if (reason != null) tip(reason);
        return pressed && reason == null;
    }

    static void text(String text) {
        ImGui.pushTextWrapPos(0);
        ImGui.textUnformatted(text);
        ImGui.popTextWrapPos();
    }

    static void tip(String tip) {
        if (!ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled)) return;
        ImGui.beginTooltip();
        ImGui.pushTextWrapPos(ImGui.getFontSize() * 28);
        ImGui.textUnformatted(tip);
        ImGui.popTextWrapPos();
        ImGui.endTooltip();
    }
}
