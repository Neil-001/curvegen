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
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
    private String copyMessage;
    private AxiomPose pose;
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
            bridge.forget();
            panel.reset();
            lastOrient = null;
            pose = null;
            discardPreview();
        });
    }

    private void discardPreview() {
        message = null;
        discardPlan();
        if (shape != null) shape.cancel();
        shape = null;
        selection = null;
    }

    private void discardPlan() {
        copyMessage = null;
        plan = null;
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
        discardPreview();
        try {
            shape = new AxiomShape(pose.orient(), tools.getSharedSingleThreadExecutor(), fitted);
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

    private AxiomPlan changes() {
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
            return AxiomPlan.make(
                    content,
                    pose.origin(),
                    S.overwrite,
                    S.carve,
                    pos -> {
                        if (!level.isInWorldBounds(pos) || !level.isLoaded(pos)) throw new IndexOutOfBoundsException();
                        return level.getBlockState(pos);
                    },
                    mask::allows);
        } catch (IndexOutOfBoundsException _) {
            refuse(tr("curvegen.axiom.bounds"));
        } catch (IllegalStateException _) {
            refuse(tr("curvegen.axiom.masked"));
        }
        return null;
    }

    private void preview() {
        plan = changes();
        if (plan == null) return;
        if (plan.changes().isEmpty()) {
            refuse(tr("curvegen.axiom.empty"));
            return;
        }
        blocks = regions.createBlock();
        if (plan.cleared() > 0) clears = regions.createBoolean();
        for (AxiomPlan.Change c : plan.changes()) {
            BlockPos pos = c.pos();
            if (c.after().isAir()) clears.add(pos.getX(), pos.getY(), pos.getZ());
            else blocks.addBlock(pos.getX(), pos.getY(), pos.getZ(), c.after());
        }
        if (shape.fitting()) panel.reset();
        shape.acceptFit();
        lastOrient = pose.orient();
    }

    private boolean stale() {
        return bridge.level() != Minecraft.getInstance().level || !shape.current(pose.orient());
    }

    @Override
    public void render(IAxiomWorldRenderContext rc) {
        if (shape == null) return;
        guard(() -> {
            if (!bridge.active()) return;
            if (busy() || stale()) {
                refuse(tr("curvegen.axiom.changed"));
                return;
            }
            if (!shape.ready()) return;
            if (plan == null) preview();
            if (plan == null) return;
            if (!blocks.isEmpty()) blocks.render(rc, Vec3.ZERO, 0.8f, 0.35f);
            if (clears != null) clears.render(rc, Vec3.ZERO, Effects.RED);
        });
    }

    private String blocked() {
        if (busy()) return tr("curvegen.axiom.busy");
        String input = panel.blocked();
        if (input != null) return input;
        if (shape == null) return pose != null && message != null ? message : tr("curvegen.axiom.preview");
        if (plan == null) return tr("curvegen.axiom.loading");
        if (!Placement.canPlace(Minecraft.getInstance())) return tr("curvegen.editor.permission");
        return null;
    }

    private void apply() {
        if (blocked() != null) return;
        if (!bridge.active() || stale()) {
            refuse(tr("curvegen.axiom.changed"));
            return;
        }
        AxiomPlan fresh = changes();
        if (fresh == null) return;
        if (!fresh.equals(plan)) {
            refuse(tr("curvegen.axiom.changed"));
            return;
        }
        BlockRegion send = regions.createBlock();
        for (AxiomPlan.Change c : fresh.changes()) {
            BlockPos p = c.pos();
            send.addBlock(p.getX(), p.getY(), p.getZ(), c.after());
        }
        pose = null;
        discardPreview();
        tools.pushBlockRegionChange(send);
        message = tr("curvegen.axiom.submitted", fresh.changes().size());
    }

    @Override
    public boolean callConfirm() {
        if (pose == null) return false;
        guard(this::apply);
        return true;
    }

    @Override
    public boolean callDelete() {
        if (pose == null) return false;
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
            if (ImGui.button(tr("curvegen.axiom.clear"))) reset();
            return;
        }
        if (bridge.level() == null) bridge.watch(Minecraft.getInstance().level);
        boolean changed = panel.choices();
        if (ImGui.button(tr("curvegen.axiom.edit"))) {
            edit();
            return;
        }
        changed |= panel.options();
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
        if (message != null) text(message);
        else if (plan != null)
            text(tr("curvegen.axiom.counts", plan.changes().size() - plan.cleared(), plan.cleared(), plan.masked()));
        else text(tr(shape == null ? "curvegen.axiom.target" : "curvegen.editor.working"));
        String reason = blocked();
        if (plan != null) text(reason == null ? tr("curvegen.axiom.confirm") : reason);
        if (button("curvegen.screen.apply", reason)) apply();
        if (button("curvegen.axiom.clear", pose == null ? tr("curvegen.axiom.preview") : null)) reset();
        String copyReason = plan == null
                ? blocked()
                : !bridge.active() || stale() ? tr("curvegen.axiom.changed") : clipboard.blocked(shape.content());
        if (button("curvegen.axiom.copy", copyReason))
            copyMessage = clipboard.copy(shape.content(), regions::createBlock);
        if (copyReason == null) tip(tr("curvegen.axiom.copy_tip"));
        if (copyMessage != null) text(copyMessage);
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
