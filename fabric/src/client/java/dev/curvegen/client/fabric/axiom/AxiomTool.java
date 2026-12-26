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
    private ClientLevel level;
    private BlockPos target;
    private int facing = -1;
    private AxiomShape shape;
    private AxiomPlan plan;
    private BlockRegion blocks;
    private BooleanRegion clears;
    private boolean drawn;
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
            clear();
            facing = -1;
            message = null;
        });
    }

    private void clear() {
        discardPlan();
        if (shape != null) shape.cancel();
        shape = null;
        level = null;
        target = null;
    }

    private void discardPlan() {
        drawn = false;
        plan = null;
        if (blocks != null) blocks.clear();
        blocks = null;
        if (clears != null) clears.close();
        clears = null;
    }

    private void refuse(String text) {
        clear();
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
            if (level != world) clear();
            if (facing < 0) {
                Vec3 look = tools.getLookDirection();
                facing = Direction.getApproximateNearest(look.x, 0, look.z).get3DDataValue();
            }
            level = world;
            target = hit.getBlockPos().relative(hit.getDirection());
            position();
        });
        return true;
    }

    private void position() {
        message = null;
        if (target == null) return;
        discardPlan();
        if (shape == null || !shape.current()) {
            if (shape != null) shape.cancel();
            shape = new AxiomShape(facing, tools.getSharedSingleThreadExecutor());
        }
    }

    private AxiomPlan changes() {
        EditShape.Content content = shape.content();
        if (content.error() != null) {
            refuse(tr("curvegen.editor.fix_shape", Lang.text(content.error())));
            return null;
        }
        if (!content.cushions().isEmpty()) {
            refuse(tr("curvegen.axiom.cushions"));
            return null;
        }
        try {
            AxiomMask mask = AxiomMask.read(level);
            return AxiomPlan.make(
                    content,
                    shape.origin(target),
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
    }

    @Override
    public void render(IAxiomWorldRenderContext rc) {
        if (shape == null) return;
        guard(() -> {
            if (busy() || level != Minecraft.getInstance().level || !bridge.active() || !shape.current()) {
                refuse(tr("curvegen.axiom.changed"));
                return;
            }
            if (!shape.ready()) return;
            if (plan == null) preview();
            if (plan == null) return;
            if (!blocks.isEmpty()) blocks.render(rc, Vec3.ZERO, 0.8f, 0.35f);
            if (clears != null) clears.render(rc, Vec3.ZERO, Effects.RED);
            drawn = true;
        });
    }

    private String blocked() {
        if (busy()) return tr("curvegen.axiom.busy");
        if (shape == null) return tr("curvegen.axiom.preview");
        if (!drawn) return tr("curvegen.axiom.loading");
        if (!Placement.canPlace(Minecraft.getInstance())) return tr("curvegen.editor.permission");
        return null;
    }

    private void apply() {
        if (blocked() != null) return;
        if (!bridge.active() || level != Minecraft.getInstance().level || !shape.current()) {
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
        clear();
        tools.pushBlockRegionChange(send);
        message = tr("curvegen.axiom.submitted", fresh.changes().size());
    }

    @Override
    public boolean callConfirm() {
        if (shape == null) return false;
        guard(this::apply);
        return true;
    }

    @Override
    public boolean callDelete() {
        if (shape == null) return false;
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
        text(EditShape.of(S).describe());
        if (ImGui.button(tr("curvegen.axiom.edit"))) bridge.edit();
        if (button("curvegen.axiom.facing", target == null ? tr("curvegen.axiom.preview") : null)) {
            facing = Orient.clockwise(facing);
            shape.cancel();
            shape = null;
            position();
        }
        if (ImGui.checkbox(tr("curvegen.screen.replace"), S.overwrite)) {
            S.overwrite = !S.overwrite;
            position();
        }
        tip(tr("curvegen.screen.on_the_shape_replaces_blocks_already_in_its_way"));
        if (ImGui.checkbox(tr("curvegen.screen.carve"), S.carve)) {
            S.carve = !S.carve;
            position();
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
        if (button("curvegen.axiom.clear", shape == null ? tr("curvegen.axiom.preview") : null)) reset();
    }

    private static boolean button(String key, String reason) {
        ImGui.beginDisabled(reason != null);
        boolean pressed = ImGui.button(tr(key));
        ImGui.endDisabled();
        if (reason != null) tip(reason);
        return pressed && reason == null;
    }

    private static void text(String text) {
        ImGui.pushTextWrapPos(0);
        ImGui.textUnformatted(text);
        ImGui.popTextWrapPos();
    }

    private static void tip(String tip) {
        if (!ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled)) return;
        ImGui.beginTooltip();
        try {
            ImGui.pushTextWrapPos(ImGui.getFontSize() * 28);
            ImGui.textUnformatted(tip);
            ImGui.popTextWrapPos();
        } finally {
            ImGui.endTooltip();
        }
    }
}
