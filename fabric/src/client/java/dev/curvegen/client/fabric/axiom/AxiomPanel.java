package dev.curvegen.client.fabric.axiom;

import static dev.curvegen.client.Lang.tr;
import static dev.curvegen.client.fabric.axiom.AxiomTool.text;
import static dev.curvegen.client.fabric.axiom.AxiomTool.tip;

import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.Placement;
import dev.curvegen.client.PresetStore;
import dev.curvegen.client.PresetStore.Preset;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.PresetData;
import dev.curvegen.core.Shape3;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.ShapeSettings.Gen;
import dev.curvegen.core.edit.Edit2D;
import dev.curvegen.core.edit.Option;
import imgui.moulberry92.ImGui;
import imgui.moulberry92.flag.ImGuiComboFlags;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;

final class AxiomPanel {
    private static final List<String> AXES =
            List.of("curvegen.screen.width", "curvegen.screen.height", "curvegen.screen.depth");
    private static final List<String> SHORT = List.of("curvegen.screen.w", "curvegen.screen.h", "curvegen.screen.d");
    private final ShapeSettings settings;
    private final AxiomFields fields = new AxiomFields();
    private final AxiomPaint paint = new AxiomPaint();
    private boolean loadBlocks = true;

    AxiomPanel(ShapeSettings settings) {
        this.settings = settings;
    }

    void reset() {
        fields.reset();
    }

    String blocked() {
        return fields.blocked();
    }

    boolean choices() {
        fields.begin();
        boolean changed = chooseShape();
        float editWidth = ImGui.calcTextSizeX(tr("curvegen.axiom.edit"))
                + 2 * ImGui.getStyle().getFramePaddingX();
        float room =
                ImGui.getContentRegionAvailX() - editWidth - ImGui.getStyle().getItemSpacingX();
        boolean beside = room >= ImGui.calcTextSizeX(tr("curvegen.radial.presets")) + ImGui.getFrameHeight() * 2;
        ImGui.setNextItemWidth(beside ? room : -1);
        changed |= presets();
        if (changed) fields.reset();
        if (beside) ImGui.sameLine();
        return changed;
    }

    boolean options() {
        EditShape shape = EditShape.of(settings);
        boolean changed = false;
        float gap = ImGui.getStyle().getItemSpacingX();
        float width = (ImGui.getContentRegionAvailX() - 2 * gap) / 3;
        int[] size = shape.size();
        for (int axis = 0; axis < 3; axis++) {
            if (axis > 0) ImGui.sameLine();
            Option.Number dimension = dimension(shape, size, axis);
            ImGui.beginDisabled(dimension.off() != null);
            String label = tr(SHORT.get(axis));
            ImGui.alignTextToFramePadding();
            ImGui.textUnformatted(label);
            ImGui.endDisabled();
            tip(tr(dimension.off() == null ? dimension.label() : dimension.off()));
            ImGui.sameLine();
            ImGui.setNextItemWidth(width - gap - ImGui.calcTextSizeX(label));
            changed |= fields.number(dimension);
        }
        if (ImGui.collapsingHeader(tr("curvegen.radial.options"))) {
            for (Option option : shape.options()) {
                boolean locked = locked();
                if (fields.option(option)) {
                    if (locked && !locked()) shape.resize(size, new boolean[] {true, true, true});
                    shape.settle();
                    changed = true;
                }
            }
        }
        if (ImGui.collapsingHeader(tr("curvegen.paint.title")) && paint.draw(settings, fields)) {
            settings.fullConnects = BlockChoices.fullConnects(settings);
            changed = true;
        }
        fields.end();
        return changed;
    }

    private boolean locked() {
        return settings.gen == Gen.EQUATION && settings.qLock || settings.gen == Gen.EQUATION3 && settings.q3Lock;
    }

    Option.Number dimension(EditShape shape, int[] size, int axis) {
        boolean locked = locked() && (axis == 1 || axis == 2 && settings.is3d());
        int limit = settings.is3d() ? Shape3.MAX_SIZE : axis == 2 ? Edit2D.MAX_DEPTH : Edit2D.MAX_SIZE;
        return new Option.Number(
                AXES.get(axis),
                locked ? "curvegen.screen.same_scale_works_this_out_from_the_width_and" : null,
                () -> size[axis],
                v -> {
                    int[] want = shape.size();
                    want[axis] = (int) v;
                    boolean[] dragged = new boolean[3];
                    dragged[axis] = true;
                    shape.resize(want, dragged);
                },
                1,
                limit,
                1,
                true);
    }

    private static String kind(Gen gen) {
        return tr("curvegen.radial.kind." + gen.name().toLowerCase(Locale.ROOT));
    }

    private boolean chooseShape() {
        ImGui.setNextItemWidth(-1);
        String title = EditShape.of(settings).describe();
        if (!ImGui.beginCombo("##" + tr("curvegen.option.shape"), title, ImGuiComboFlags.HeightLarge)) {
            tip(title);
            return false;
        }
        boolean changed = false;
        for (Gen gen : Gen.values()) {
            if (gen == Gen.ELLIPSE || gen == Gen.ELLIPSOID)
                ImGui.separatorText(tr(ShapeSettings.is3d(gen) ? "curvegen.radial.3d" : "curvegen.radial.2d"));
            boolean current = settings.gen == gen;
            if (ImGui.selectable(kind(gen), current) && !current) {
                settings.gen = gen;
                changed = true;
            }
            if (current) ImGui.setItemDefaultFocus();
        }
        ImGui.endCombo();
        return changed;
    }

    private boolean presets() {
        if (!ImGui.beginCombo(
                "##" + tr("curvegen.radial.presets"), tr("curvegen.radial.presets"), ImGuiComboFlags.HeightLarge))
            return false;
        List<Preset> presets = new ArrayList<>();
        for (Gen gen : Gen.values()) presets.addAll(PresetStore.list(gen));
        if (presets.isEmpty()) text(tr("curvegen.screen.no_presets_yet_use_save_preset_in_the_generator"));
        boolean blocks = presets.stream().anyMatch(p -> p.blocks != null);
        ImGui.beginDisabled(!blocks);
        if (ImGui.checkbox(tr("curvegen.axiom.load_blocks"), blocks && loadBlocks)) loadBlocks = !loadBlocks;
        ImGui.endDisabled();
        if (!blocks) tip(tr("curvegen.axiom.no_blocks"));
        Gen previous = null;
        boolean changed = false;
        for (int i = 0; i < presets.size(); i++) {
            Preset preset = presets.get(i);
            if (preset.gen() != previous) {
                previous = preset.gen();
                ImGui.separatorText(kind(previous));
            }
            ImGui.pushID(i);
            float start = ImGui.getCursorPosX();
            if (ImGui.selectable("##")) {
                load(preset, loadBlocks);
                changed = true;
            }
            ImGui.sameLine(start);
            ImGui.textUnformatted(preset.name);
            tip(preset.name
                    + '\n'
                    + tr(
                            preset.blocks == null
                                    ? "curvegen.screen.this_preset_was_saved_without_blocks"
                                    : "curvegen.screen.this_preset_includes_blocks"));
            ImGui.popID();
        }
        ImGui.endCombo();
        return changed;
    }

    void load(Preset preset, boolean blocks) {
        PresetData.apply(preset.data, preset.gen(), settings);
        if (blocks && preset.applyBlocks(settings, BlockChoices.CHOICE))
            Placement.say(Component.literal(tr("curvegen.paint.preset_no_gradient")));
    }
}
