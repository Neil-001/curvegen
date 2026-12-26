package dev.curvegen.client.fabric.axiom;

import static dev.curvegen.client.Lang.tr;
import static dev.curvegen.client.fabric.axiom.AxiomTool.text;
import static dev.curvegen.client.fabric.axiom.AxiomTool.tip;

import dev.curvegen.client.MixSources;
import dev.curvegen.client.PatternStore;
import dev.curvegen.client.chroma.Chroma;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Option;
import dev.curvegen.core.edit.PaintOptions;
import dev.curvegen.core.paint.Gradient;
import dev.curvegen.core.paint.Mix;
import dev.curvegen.core.paint.MixLayout;
import dev.curvegen.core.paint.Paint;
import dev.curvegen.core.paint.Paint.Source;
import dev.curvegen.core.paint.Palette;
import dev.curvegen.core.paint.Pattern;
import dev.curvegen.core.paint.Patterns;
import imgui.moulberry92.ImGui;
import imgui.moulberry92.flag.ImGuiComboFlags;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

final class AxiomPaint {
    private List<? extends Palette> entries = List.of();
    private List<Mix> palettes;

    boolean draw(ShapeSettings settings, AxiomFields fields) {
        Paint p = settings.paint;
        boolean chroma = Chroma.available();
        boolean wraps = settings.gen != ShapeSettings.Gen.EQUATION3;
        boolean changed = fields.option(PaintOptions.of(p, chroma, wraps).getFirst());
        tip(chroma ? tr("curvegen.paint.source_tip") : tr("curvegen.paint.source_gradient_needs"));
        changed |= choose(p);
        if (p.source == Source.OFF) return changed;
        if (p.source == Source.MIX) return mix(p, fields) || changed;
        if (p.source == Source.PATTERN) changed |= pattern(settings, fields, wraps);
        List<Option> options = PaintOptions.of(p, chroma, wraps);
        for (Option option : options.subList(1, options.size())) changed |= fields.option(option);
        return changed;
    }

    private static boolean pattern(ShapeSettings settings, AxiomFields fields, boolean wraps) {
        Paint p = settings.paint;
        boolean changed;
        if (settings.is3d()) {
            List<String> names = List.of(
                    "curvegen.paint.mapping.wrap",
                    "curvegen.paint.mapping.above",
                    "curvegen.paint.mapping.front",
                    "curvegen.paint.mapping.side");
            int first = wraps ? 0 : 1;
            changed = fields.option(new Option.Cycler(
                    "curvegen.paint.mapping",
                    null,
                    names.subList(first, names.size()),
                    () -> p.mappingFor(wraps).ordinal() - first,
                    i -> p.mapping = Paint.Mapping.values()[i + first]));
            tip(tr(wraps ? "curvegen.paint.mapping_tip" : "curvegen.paint.mapping_no_wrap_tip"));
        } else {
            changed = fields.option(new Option.Cycler(
                    "curvegen.paint.pattern_on",
                    settings.depth > 1 ? null : "curvegen.paint.on_depth_tip",
                    List.of("curvegen.paint.on.face", "curvegen.paint.on.edge"),
                    () -> p.onFor(settings.depth).ordinal(),
                    i -> p.on = Paint.On.values()[i]));
        }
        changed |= fields.option(new Option.Cycler(
                "curvegen.paint.fit",
                null,
                List.of(
                        "curvegen.axiom.auto_fit",
                        "curvegen.paint.fit.repeat",
                        "curvegen.paint.fit.repeat_along",
                        "curvegen.paint.fit.stretch"),
                () -> p.fit == null ? 0 : p.fit.ordinal() + 1,
                i -> p.fit = i == 0 ? null : Paint.Fit.values()[i - 1]));
        tip(tr("curvegen.paint.fit_tip"));
        boolean holes = Paint.hasHoles(p.pattern);
        changed |= fields.option(new Option.Cycler(
                "curvegen.paint.empty",
                holes ? null : "curvegen.paint.empty_none_tip",
                List.of("curvegen.paint.empty.fill", "curvegen.paint.empty.open"),
                () -> p.empty.ordinal(),
                i -> p.empty = Paint.Empty.values()[i]));
        if (holes) tip(tr("curvegen.paint.empty_tip"));
        return changed;
    }

    private static boolean mix(Paint p, AxiomFields fields) {
        boolean changed = fields.option(new Option.Cycler(
                "curvegen.paint.arrange",
                null,
                List.of("curvegen.paint.arrange.scatter", "curvegen.paint.arrange.patches"),
                () -> p.arrange.ordinal(),
                i -> p.arrange = Paint.Arrange.values()[i]));
        changed |= fields.option(new Option.Number(
                "curvegen.paint.patch",
                p.arrange == Paint.Arrange.PATCHES ? null : "curvegen.paint.patch_scatter_tip",
                () -> p.patch,
                v -> p.patch = (int) v,
                MixLayout.MIN_PATCH,
                MixLayout.MAX_PATCH,
                1,
                true));
        if (ImGui.button(tr("curvegen.paint.shuffle"))) {
            p.seed += ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
            changed = true;
        }
        tip(tr("curvegen.paint.shuffle_tip"));
        return changed;
    }

    static List<Pattern> patterns(Pattern current) {
        var patterns = new LinkedHashSet<>(MixSources.patterns.get());
        patterns.addAll(Patterns.BUNDLED);
        patterns.add(current);
        return List.copyOf(patterns);
    }

    private void load(Paint p) {
        switch (p.source) {
            case OFF, PATTERN -> entries = patterns(p.pattern);
            case MIX -> {
                entries = patterns(p.pattern).stream()
                        .map(Mix::of)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
                palettes = MixSources.palettes.get();
            }
            case GRADIENT -> entries = Chroma.gradients();
        }
    }

    private static String name(Palette entry) {
        return switch (entry) {
            case Pattern pattern -> PatternStore.shownName(pattern);
            case Mix mix -> PatternStore.shownName(mix.name);
            case Gradient gradient -> gradient.name;
            default -> throw new IllegalArgumentException();
        };
    }

    private boolean choose(Paint p) {
        boolean locked = p.source == Source.GRADIENT && !Chroma.available();
        String title = p.source == Source.GRADIENT && p.gradient == null
                ? tr("curvegen.paint.gradient_choose")
                : name(p.palette());
        ImGui.beginDisabled(locked);
        ImGui.setNextItemWidth(-1);
        if (!ImGui.beginCombo("##" + tr("curvegen.radial.paint.choose"), title, ImGuiComboFlags.HeightLarge)) {
            ImGui.endDisabled();
            tip(locked ? tr("curvegen.paint.needs_chroma") : title);
            return false;
        }
        if (ImGui.isWindowAppearing()) load(p);
        if (entries.isEmpty()) text(tr("curvegen.paint.gradient_none"));
        if (p.source == Source.MIX) ImGui.separatorText(tr("curvegen.paint.mix_patterns"));
        boolean changed = rows(p, entries);
        if (p.source == Source.MIX) {
            ImGui.separatorText(tr("curvegen.paint.mix_palettes"));
            if (palettes == null || palettes.isEmpty())
                text(tr(palettes == null ? "curvegen.paint.mix_palettes_none" : "curvegen.paint.mix_palettes_empty"));
            else {
                ImGui.pushID(-1);
                changed |= rows(p, palettes);
                ImGui.popID();
            }
        }
        ImGui.endCombo();
        ImGui.endDisabled();
        return changed;
    }

    private static boolean rows(Paint p, List<? extends Palette> entries) {
        boolean changed = false;
        for (int i = 0; i < entries.size(); i++) {
            Palette entry = entries.get(i);
            boolean current = p.on() && entry.equals(p.palette());
            ImGui.pushID(i);
            float start = ImGui.getCursorPosX();
            if (ImGui.selectable("##", current) && !current) {
                switch (entry) {
                    case Pattern pattern -> {
                        p.source = Source.PATTERN;
                        p.pattern = pattern;
                    }
                    case Mix mix -> p.mix = mix;
                    case Gradient gradient -> p.gradient = gradient;
                    default -> throw new IllegalArgumentException();
                }
                changed = true;
            }
            if (current) ImGui.setItemDefaultFocus();
            ImGui.sameLine(start);
            String name = name(entry);
            ImGui.textUnformatted(name);
            tip(name);
            ImGui.popID();
        }
        return changed;
    }
}
