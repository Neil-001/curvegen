package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.Lang;
import dev.curvegen.client.PatternStore;
import dev.curvegen.client.chroma.Chroma;
import dev.curvegen.core.Pieces.Family;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.PaintOptions;
import dev.curvegen.core.edit.Stepper;
import dev.curvegen.core.paint.Ladder.Why;
import dev.curvegen.core.paint.MixLayout;
import dev.curvegen.core.paint.Paint;
import dev.curvegen.core.paint.Paint.Arrange;
import dev.curvegen.core.paint.Paint.Edges;
import dev.curvegen.core.paint.Paint.Empty;
import dev.curvegen.core.paint.Paint.Fit;
import dev.curvegen.core.paint.Paint.Flow;
import dev.curvegen.core.paint.Paint.Mapping;
import dev.curvegen.core.paint.Paint.On;
import dev.curvegen.core.paint.Paint.Source;
import dev.curvegen.core.paint.Painted;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

public class PaintScreen extends ControlScreen {
    private static final ShapeSettings S = CurveGenClient.SETTINGS;
    private static final int M = 6,
            TOP = 24,
            ROWS = 8,
            NUM = 37,
            COLUMNS = 8,
            LABEL_SLACK = 4,
            PAD = 8,
            GROUP = 6,
            SETTINGS_ROW = 3;
    private final Screen parent;

    private int pw, pitch, h, fieldW, rightW, statusRow, cardBottom = -1;

    private record Label(int x, int y, String text, String full, boolean active) {}

    private final List<Label> labels = new ArrayList<>();
    private final List<EditBox> locked = new ArrayList<>();
    private int swatchY = -1;
    private boolean swatchActive;
    private boolean lineShown;

    private final PaintPicture picture = new PaintPicture();
    private boolean turning;

    public PaintScreen(Screen parent) {
        super(Component.translatable("curvegen.paint.title"));
        this.parent = parent;
    }

    static Component sourceName(Source s) {
        return Component.translatable("curvegen.paint.source." + s.name().toLowerCase(Locale.ROOT));
    }

    private static Component mappingName(Mapping m) {
        return Component.translatable("curvegen.paint.mapping." + m.name().toLowerCase(Locale.ROOT));
    }

    private static Component onName(On o) {
        return Component.translatable("curvegen.paint.on." + o.name().toLowerCase(Locale.ROOT));
    }

    private static Component fitName(Fit f) {
        return Component.translatable("curvegen.paint.fit." + f.name().toLowerCase(Locale.ROOT));
    }

    private static Component emptyName(Empty e) {
        return Component.translatable("curvegen.paint.empty." + e.name().toLowerCase(Locale.ROOT));
    }

    private static Component arrangeName(Arrange a) {
        return Component.translatable("curvegen.paint.arrange." + a.name().toLowerCase(Locale.ROOT));
    }

    private static Component flowName(Flow f) {
        return Component.translatable("curvegen.paint.flow." + f.name().toLowerCase(Locale.ROOT));
    }

    private static Component edgesName(Edges e) {
        return Component.translatable("curvegen.paint.edges." + e.name().toLowerCase(Locale.ROOT));
    }

    private int y(int row) {
        return TOP + row * pitch + (row >= SETTINGS_ROW ? GROUP : 0);
    }

    private int leftW() {
        return pw - COLUMNS - rightW;
    }

    private int rightX() {
        return M + pw - rightW;
    }

    private int pvX0() {
        return M + pw + 8;
    }

    private int pvY1() {
        return height - 32;
    }

    private int opt(String name, Component value) {
        return tw(
                CommonComponents.optionNameValue(Component.literal(name), value).getString());
    }

    private int onOffWidth(String name) {
        return Math.max(opt(name, Lang.optionStatus(true)), opt(name, Lang.optionStatus(false)));
    }

    private void layoutPanel() {
        int need = Math.max(
                170, Math.max(tw(tr("curvegen.paint.on_face_only")), tw(tr("curvegen.paint.empty_none"))) + PAD);
        for (Source s : Source.values()) need = Math.max(need, opt(tr("curvegen.paint.source"), sourceName(s)) + PAD);
        for (On o : On.values()) need = Math.max(need, opt(tr("curvegen.paint.pattern_on"), onName(o)) + PAD);
        for (Mapping m : Mapping.values())
            need = Math.max(need, opt(tr("curvegen.paint.mapping"), mappingName(m)) + PAD);
        int left = 0;
        for (Fit f : Fit.values()) left = Math.max(left, opt(tr("curvegen.paint.fit"), fitName(f)) + PAD);
        for (Edges e : Edges.values()) left = Math.max(left, opt(tr("curvegen.paint.edges"), edgesName(e)) + PAD);
        for (String k : new String[] {"curvegen.paint.turn", "curvegen.paint.along", "curvegen.paint.patch"})
            left = Math.max(left, LABEL_SLACK + tw(tr(k)) + 3 + fieldW);
        int right = rightWidth();
        need = Math.max(need, left + COLUMNS + right);
        for (Empty e : Empty.values()) need = Math.max(need, opt(tr("curvegen.paint.empty"), emptyName(e)) + PAD);
        need = Math.max(need, onOffWidth(tr("curvegen.paint.one_material")) + PAD);
        for (Arrange a : Arrange.values())
            need = Math.max(need, opt(tr("curvegen.paint.arrange"), arrangeName(a)) + PAD);
        for (Flow f : Flow.values()) need = Math.max(need, opt(tr("curvegen.paint.flow"), flowName(f)) + PAD);
        need = Math.max(need, tw(tr("curvegen.paint.open_chroma")) + PAD);
        pw = Math.min(need, width / 2);
        rightW = Math.min(right, (pw - COLUMNS) / 2);
    }

    private int rightWidth() {
        int w = Math.max(
                        Math.max(onOffWidth(tr("curvegen.paint.mirror")), onOffWidth(tr("curvegen.paint.reverse"))),
                        tw(tr("curvegen.paint.shuffle")))
                + PAD;
        for (String k : new String[] {"curvegen.paint.size", "curvegen.paint.across"})
            w = Math.max(w, LABEL_SLACK + tw(tr(k)) + 3 + fieldW);
        return w;
    }

    private <W extends AbstractWidget> W add(W w, String tip) {
        w.setHeight(h);
        if (tip != null) w.setTooltip(Tooltip.create(Component.literal(tip)));
        return addRenderableWidget(w);
    }

    private <W extends AbstractWidget> W add(W w, boolean active, String tip, String offTip) {
        w.active = active;
        return add(w, active ? tip : offTip);
    }

    private <T> void choice(
            List<T> values,
            T initial,
            Function<T, Component> names,
            int x,
            int y,
            int w,
            String label,
            String tip,
            String lock,
            Consumer<T> change) {
        boolean compact = values.stream().anyMatch(v -> opt(label, names.apply(v)) + 4 > w);
        CycleButton<T> button;
        if (compact) {
            Component name = Component.literal(label);
            button = CycleButton.builder(names, initial)
                    .withValues(values)
                    .displayOnlyValue()
                    .withTooltip(v -> {
                        String full = CommonComponents.optionNameValue(name, names.apply(v))
                                .getString();
                        return Tooltip.create(
                                Component.literal(lock == null ? full + '\n' + '\n' + tip : lock + '\n' + '\n' + full));
                    })
                    .create(x, y, w, h, name, (_, v) -> change.accept(v));
            reverse.put(button, () -> button.mouseScrolled(0, 0, 0, 1));
        } else {
            Tooltip help = Tooltip.create(Component.literal(lock == null ? tip : lock));
            button = cycler(values, initial, names, x, y, w, label, help, change);
        }
        button.active = lock == null;
        add(button, null);
    }

    private void toggleRow(
            boolean initial, int x, int y, int w, String label, String tip, String lock, Consumer<Boolean> change) {
        choice(List.of(true, false), initial, Lang::optionStatus, x, y, w, label, tip, lock, change);
    }

    @Override
    protected void init() {
        labels.clear();
        locked.clear();
        swatchY = -1;
        fieldW = Math.max(NUM, tw("-" + Paint.MAX_SLIDE) + 10 + ARROW_SLOT);
        layoutPanel();
        pitch = Math.min(22, (height - 30 - TOP - 12 - GROUP) / ROWS);
        h = Math.min(20, pitch - 1);
        lineShown = picture.line();

        Source src = S.paint.source;
        List<Source> sources = new ArrayList<>(List.of(Source.values()));
        if (!Chroma.available() && src != Source.GRADIENT) sources.remove(Source.GRADIENT);
        String tip = tr("curvegen.paint.source_tip");
        if (!Chroma.available()) tip = tip + '\n' + '\n' + tr("curvegen.paint.source_gradient_needs");
        choice(sources, src, PaintScreen::sourceName, M, y(0), pw, tr("curvegen.paint.source"), tip, null, v -> {
            S.paint.source = v;
            paintChanged(true);
        });
        statusRow = switch (src) {
            case OFF, PATTERN -> patternRows(src == Source.PATTERN);
            case MIX -> mixRows();
            case GRADIENT -> gradientRows();
        };

        int dw = Math.max(80, tw(tr("curvegen.screen.done")) + 24);
        addRenderableWidget(Button.builder(Component.translatable("curvegen.screen.done"), _ -> onClose())
                .bounds(width - M - dw, height - 26, dw, 20)
                .build());
    }

    private void paintChanged(boolean rebuild) {
        S.fullConnects = BlockChoices.fullConnects(S);
        if (rebuild) rebuildWidgets();
    }

    private PaintScreen afterCapture() {
        return new PaintScreen(parent instanceof CurveScreen curve ? curve.reopened() : new CurveScreen());
    }

    private int patternRows(boolean on) {
        Paint p = S.paint;
        String offTip = tr("curvegen.paint.off_tip");

        String chooseTip = on
                ? tr("curvegen.paint.choose_tip")
                : tr("curvegen.paint.choose_tip") + '\n' + '\n' + tr("curvegen.paint.choose_off_tip");
        chooser(
                PatternStore.shownName(p.pattern),
                chooseTip,
                () -> new PatternLibraryScreen(
                        this, chosen -> PatternLibraryScreen.use(S, chosen), this::afterCapture));
        String lock = on ? null : offTip;
        oneMaterialRow(lock);

        if (S.is3d()) {
            boolean wraps = S.gen != ShapeSettings.Gen.EQUATION3;
            List<Mapping> choices =
                    wraps ? List.of(Mapping.values()) : List.of(Mapping.ABOVE, Mapping.FRONT, Mapping.SIDE);
            String tip = tr("curvegen.paint.mapping_tip");
            if (!wraps) tip = tip + '\n' + '\n' + tr("curvegen.paint.mapping_no_wrap_tip");
            choice(
                    choices,
                    p.mappingFor(wraps),
                    PaintScreen::mappingName,
                    M,
                    y(3),
                    pw,
                    tr("curvegen.paint.mapping"),
                    tip,
                    lock,
                    v -> S.paint.mapping = v);
        } else if (S.depth <= 1) {
            unavailable(
                    y(3),
                    "curvegen.paint.on_face_only",
                    "curvegen.paint.on_face_only_short",
                    why(on, offTip, "curvegen.paint.on_depth_tip"));
        } else {
            choice(
                    List.of(On.values()),
                    p.onFor(S.depth),
                    PaintScreen::onName,
                    M,
                    y(3),
                    pw,
                    tr("curvegen.paint.pattern_on"),
                    tr("curvegen.paint.on_tip"),
                    lock,
                    v -> S.paint.on = v);
        }

        int lw = leftW(), rx = rightX();
        choice(
                List.of(Fit.values()),
                p.fitFor(lineShown),
                PaintScreen::fitName,
                M,
                y(4),
                lw,
                tr("curvegen.paint.fit"),
                tr("curvegen.paint.fit_tip"),
                lock,
                v -> {
                    S.paint.fit = v;
                    paintChanged(true);
                });
        toggleRow(
                p.mirror,
                rx,
                y(4),
                rightW,
                tr("curvegen.paint.mirror"),
                tr("curvegen.paint.mirror_tip"),
                lock,
                v -> S.paint.mirror = v);

        turn(M, y(5), lw, on, offTip);
        boolean sized = on && p.fitFor(lineShown) != Fit.STRETCH;
        number(
                rx,
                y(5),
                rightW,
                tr("curvegen.paint.size"),
                () -> S.paint.size,
                v -> S.paint.size = v,
                1,
                1,
                Paint.MAX_SIZE,
                sized,
                tr("curvegen.paint.size_tip"),
                on ? tr("curvegen.paint.size_stretch_tip") : offTip);

        number(
                M,
                y(6),
                lw,
                tr("curvegen.paint.along"),
                () -> S.paint.along,
                v -> S.paint.along = v,
                1,
                -Paint.MAX_SLIDE,
                Paint.MAX_SLIDE,
                on,
                tr("curvegen.paint.along_tip"),
                offTip);
        number(
                rx,
                y(6),
                rightW,
                tr("curvegen.paint.across"),
                () -> S.paint.across,
                v -> S.paint.across = v,
                1,
                -Paint.MAX_SLIDE,
                Paint.MAX_SLIDE,
                on,
                tr("curvegen.paint.across_tip"),
                offTip);

        boolean holes = Paint.hasHoles(p.pattern);
        if (!holes)
            unavailable(
                    y(7),
                    "curvegen.paint.empty_none",
                    "curvegen.paint.empty_none_short",
                    why(on, offTip, "curvegen.paint.empty_none_tip"));
        else
            choice(
                    List.of(Empty.values()),
                    p.empty,
                    PaintScreen::emptyName,
                    M,
                    y(7),
                    pw,
                    tr("curvegen.paint.empty"),
                    tr("curvegen.paint.empty_tip"),
                    lock,
                    v -> S.paint.empty = v);
        return 8;
    }

    private String why(boolean on, String offTip, String key) {
        return on ? tr(key) : offTip + '\n' + '\n' + tr(key);
    }

    private void unavailable(int y, String key, String shortKey, String why) {
        boolean compact = tw(tr(key)) + 4 > pw;
        Component label = Component.translatable(compact ? shortKey : key);
        add(
                Button.builder(label, _ -> {})
                        .createNarration(_ -> Component.translatable(key))
                        .bounds(M, y, pw, h)
                        .build(),
                false,
                null,
                compact ? why + '\n' + '\n' + tr(key) : why);
    }

    private void chooser(String name, String tip, Supplier<Screen> open) {
        chooser(name, true, tip, null, open);
    }

    private void chooser(String name, boolean active, String tip, String offTip, Supplier<Screen> open) {
        swatchY = y(1) + (h - 16) / 2;
        swatchActive = active;
        String text = name + "…";
        int bw = pw - 20;
        String shown = TwoLines.clip(font, text, bw - 8);
        String help = active ? tip : offTip;
        if (!shown.equals(text)) help = active ? name + '\n' + help : help + '\n' + '\n' + name;
        Button button = Button.builder(Component.literal(shown), _ -> minecraft.gui.setScreen(open.get()))
                .createNarration(_ -> Component.literal(text))
                .bounds(M + 20, y(1), bw, h)
                .build();
        button.active = active;
        add(button, help);
    }

    private int mixRows() {
        Paint p = S.paint;
        chooser(
                MixChooserScreen.name(p.mix),
                tr("curvegen.paint.mix_choose_tip"),
                () -> new MixChooserScreen(this, chosen -> {
                    S.paint.mix = chosen;
                    paintChanged(false);
                }));
        oneMaterialRow(null);

        choice(
                List.of(Arrange.values()),
                p.arrange,
                PaintScreen::arrangeName,
                M,
                y(3),
                pw,
                tr("curvegen.paint.arrange"),
                tr("curvegen.paint.arrange_tip"),
                null,
                v -> {
                    S.paint.arrange = v;
                    paintChanged(true);
                });
        boolean patches = p.arrange == Arrange.PATCHES;
        number(
                M,
                y(4),
                leftW(),
                tr("curvegen.paint.patch"),
                () -> S.paint.patch,
                v -> S.paint.patch = v,
                1,
                MixLayout.MIN_PATCH,
                MixLayout.MAX_PATCH,
                patches,
                tr("curvegen.paint.patch_tip"),
                tr("curvegen.paint.patch_scatter_tip"));

        add(
                Button.builder(Component.translatable("curvegen.paint.shuffle"), _ -> {
                            int seed;
                            do
                                seed = java.util.concurrent.ThreadLocalRandom.current()
                                        .nextInt();
                            while (seed == S.paint.seed);
                            S.paint.seed = seed;
                        })
                        .bounds(rightX(), y(4), rightW, h)
                        .build(),
                tr("curvegen.paint.shuffle_tip"));

        if (!S.is3d()) return 5;
        boolean wraps = S.gen != ShapeSettings.Gen.EQUATION3;
        choice(
                List.of(p.mappingFor(wraps)),
                p.mappingFor(wraps),
                PaintScreen::mappingName,
                M,
                y(5),
                pw,
                tr("curvegen.paint.mapping"),
                null,
                tr("curvegen.paint.mapping_mix_tip"),
                _ -> {});
        return 6;
    }

    private int gradientRows() {
        Paint p = S.paint;
        boolean ok = Chroma.available();
        String needs = tr("curvegen.paint.needs_chroma");
        chooser(
                p.gradient == null ? tr("curvegen.paint.gradient_choose") : p.gradient.name,
                ok,
                tr("curvegen.paint.gradient_choose_tip"),
                needs,
                () -> new GradientChooserScreen(this, chosen -> {
                    S.paint.gradient = chosen;
                    paintChanged(false);
                }));
        String reason = PaintOptions.gradientOff(p, ok);
        String lock = reason == null ? null : tr(reason);
        oneMaterialRow(lock);

        boolean wraps = !S.is3d() || S.gen != ShapeSettings.Gen.EQUATION3;
        List<Flow> flows = wraps ? List.of(Flow.values()) : List.of(Flow.UP, Flow.OUT);
        String tip = tr("curvegen.paint.flow_tip");
        if (!wraps) tip = tip + '\n' + '\n' + tr("curvegen.paint.flow_no_wrap_tip");
        choice(
                flows,
                p.flowFor(wraps),
                PaintScreen::flowName,
                M,
                y(3),
                pw,
                tr("curvegen.paint.flow"),
                tip,
                lock,
                v -> S.paint.flow = v);
        choice(
                List.of(Edges.values()),
                p.edges,
                PaintScreen::edgesName,
                M,
                y(4),
                leftW(),
                tr("curvegen.paint.edges"),
                tr("curvegen.paint.edges_tip"),
                lock,
                v -> S.paint.edges = v);
        toggleRow(
                p.reverse,
                rightX(),
                y(4),
                rightW,
                tr("curvegen.paint.reverse"),
                tr("curvegen.paint.reverse_tip"),
                lock,
                v -> S.paint.reverse = v);

        add(
                Button.builder(
                                Component.translatable("curvegen.paint.open_chroma"),
                                _ -> Chroma.openGradientTab(S.paint.gradient == null ? null : S.paint.gradient.name))
                        .bounds(M, y(5), pw, h)
                        .build(),
                ok,
                tr("curvegen.paint.open_chroma_tip"),
                needs);
        return 6;
    }

    private void oneMaterialRow(String lock) {
        Source src = S.paint.source;
        toggleRow(
                S.paint.oneMaterial(),
                M,
                y(2),
                pw,
                tr("curvegen.paint.one_material"),
                tr("curvegen.paint.one_material_tip"),
                lock,
                v -> {
                    switch (src) {
                        case OFF, PATTERN -> S.paint.patternOneMaterial = v;
                        case MIX -> S.paint.mixOneMaterial = v;
                        case GRADIENT -> S.paint.gradientOneMaterial = v;
                    }
                });
    }

    private void number(
            int x,
            int y,
            int w,
            String label,
            IntSupplier get,
            IntConsumer set,
            int step,
            int min,
            int max,
            boolean active,
            String tip,
            String offTip) {
        String full = fieldLabel(x, y, w, label, active);
        EditBox f = new EditBox(font, x + w - fieldW, y, fieldW - ARROW_SLOT, h, Component.literal(label));
        spin(
                f,
                String.valueOf(get.getAsInt()),
                v -> {
                    int n = parse(v, min, max, get.getAsInt());
                    if (n != get.getAsInt()) set.accept(n);
                },
                get::getAsInt,
                step,
                min,
                max,
                () -> active,
                true);
        f.setEditable(active);
        if (!active) locked.add(f);
        fieldTip(f, numberTip(full, active, tip, offTip));
    }

    private static Tooltip numberTip(String full, boolean active, String tip, String offTip) {
        if (full.isEmpty()) return Tooltip.create(Component.literal(active ? tip : offTip));
        return Tooltip.create(Component.literal(active ? full + '\n' + '\n' + tip : offTip + '\n' + '\n' + full));
    }

    private String fieldLabel(int x, int y, int w, String label, boolean active) {
        int room = w - fieldW - 3;
        String shown = TwoLines.clip(font, label, room);
        String full = shown.equals(label) ? "" : label;
        labels.add(new Label(x + w - fieldW - 3 - tw(shown), y + (h - 8) / 2, shown, full, active));
        return full;
    }

    private void turn(int x, int y, int w, boolean active, String offTip) {
        String label = tr("curvegen.paint.turn");
        String full = fieldLabel(x, y, w, label, active);
        EditBox f = new EditBox(font, x + w - fieldW, y, fieldW - ARROW_SLOT, h, Component.literal(label));
        f.setMaxLength(4);
        f.setValue(String.valueOf(S.paint.turn));
        f.setResponder(v -> {
            int n = parse(v, 0, 359, S.paint.turn);
            if (n != S.paint.turn) S.paint.turn = n;
        });
        f.setEditable(active);
        if (!active) locked.add(f);
        Tooltip tip = numberTip(full, active, tr("curvegen.paint.turn_tip"), offTip);
        fieldTip(f, tip);
        addRenderableWidget(f);
        IntConsumer step =
                dir -> write(f, Math.floorMod((int) Stepper.next(S.paint.turn, 15, dir, -15, 360), 360), true);
        int ax = x + w - ARROW_SLOT + 1, top = h / 2;
        var up = addRenderableWidget(arrow(ax, y, ARROW_SLOT - 1, top, true, () -> step.accept(1)));
        var down = addRenderableWidget(arrow(ax, y + top, ARROW_SLOT - 1, h - top, false, () -> step.accept(-1)));
        if (!active) {
            up.active = down.active = false;
            up.setTooltip(tip);
            down.setTooltip(tip);
        }
        wheel(f, up.getRight(), step, () -> active);
    }

    private static int parse(String v, int lo, int hi, int fallback) {
        try {
            return Math.max(lo, Math.min(hi, Integer.parseInt(v.trim())));
        } catch (NumberFormatException _) {
            return fallback;
        }
    }

    private void poll() {
        picture.poll(S);
        if (S.paint.fit == null && picture.line() != lineShown) rebuildWidgets();
    }

    private record Status(String notice, String line, String sub, String tip) {
        Status(String line, String sub, String tip) {
            this(null, line, sub, tip);
        }
    }

    private Status status() {
        boolean locked = S.paint.source == Source.GRADIENT && !Chroma.available();
        if (locked && !S.paint.on()) return new Status(tr("curvegen.paint.needs_chroma"), null, null);
        if (S.paint.source == Source.GRADIENT && !S.paint.on())
            return new Status(tr("curvegen.paint.status_no_gradient"), null, null);
        if (!S.paint.on())
            return new Status(
                    tr("curvegen.paint.status_off"),
                    tr("curvegen.paint.status_off_hint"),
                    tr("curvegen.paint.source_tip"));
        if (picture.error() != null) return new Status("", null, null);
        Status counts = counts();
        if (!locked) return counts;
        StringBuilder tip = new StringBuilder(tr("curvegen.paint.status_gradient_saved"));
        if (counts.tip() != null) paragraph(tip, counts.tip());
        return new Status(tr("curvegen.paint.status_gradient_locked"), counts.line(), counts.sub(), tip.toString());
    }

    private Status counts() {
        Painted painted = picture.painted();
        Paint paint = picture.paintedFor();
        if (painted == null || !paint.on()) return new Status(tr("curvegen.screen.working"), null, null);
        boolean colours = paint.source == Source.PATTERN && paint.pattern.colourOnly();
        StringBuilder tip = new StringBuilder();
        for (Why w : new Why[] {Why.CLOSEST, Why.EMPTY, Why.BLOCKS_TAB, Why.GAP}) {
            StringBuilder lines = new StringBuilder();
            for (Family f : BlockChoices.FAMILIES) {
                long n = painted.count(f, w) + (colours && w == Why.CLOSEST ? painted.count(f, Why.OWN) : 0);
                if (n > 0) lines.append('\n').append(tr("curvegen.paint.why.entry", BlockChoices.familyName(f), n));
            }
            if (lines.isEmpty()) continue;
            if (!tip.isEmpty()) tip.append('\n').append('\n');
            String head = colours && w == Why.CLOSEST
                    ? "curvegen.paint.why.colours"
                    : "curvegen.paint.why." + w.name().toLowerCase(Locale.ROOT);
            tip.append(tr(head)).append(lines);
        }
        if (tip.isEmpty()) tip.append(tr("curvegen.paint.why.none"));
        long open = painted.open(), total = painted.total();
        if (open > 0) tip.append('\n').append('\n').append(tr("curvegen.paint.why.open", open));
        String hover = tr("curvegen.paint.status_hover");
        if (colours) {
            long matched = painted.closest() + painted.sum(Why.OWN);
            String line = matched == total
                    ? open > 0
                            ? tr("curvegen.paint.status_colours_open", total, open)
                            : tr("curvegen.paint.status_colours", total)
                    : open > 0
                            ? tr("curvegen.paint.status_colours_some_open", matched, total, open)
                            : tr("curvegen.paint.status_colours_some", matched, total);
            return new Status(line, hover, tip.toString());
        }
        long swapped = painted.closest() + painted.fellBack();
        if (open == 0 && swapped == 0 && painted.sum(Why.EMPTY) == 0)
            return new Status(tr("curvegen.paint.status_exact", total), hover, tip.toString());
        if (open == 0) return new Status(tr("curvegen.paint.status", swapped, total), hover, tip.toString());
        return new Status(tr("curvegen.paint.status_open", swapped, total, open), hover, tip.toString());
    }

    private static void paragraph(StringBuilder text, String more) {
        if (!text.isEmpty()) text.append('\n').append('\n');
        text.append(more);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx) {
        super.extractBackground(ctx);
        ctx.fill(0, 0, width, height, 0x80101317);
        int bottom = cardBottom >= 0 ? cardBottom : y(statusRow) + 2;
        ctx.fill(M - 4, TOP - 4, M + pw + 4, bottom + 4, 0x60000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        int mx = ctx.mouseX(), my = ctx.mouseY();
        poll();
        super.extractRenderState(ctx);
        ctx.text(font, title, M, 10, 0xFFFFFFFF);
        for (Label l : labels) {
            ctx.text(font, l.text, l.x, l.y, l.active ? 0xFFC8CED6 : 0xFF9AA3AE);
            if (!l.full.isEmpty() && mx >= l.x && mx < l.x + tw(l.text) && my >= l.y && my < l.y + 9)
                ctx.setTooltipForNextFrame(font, Component.literal(l.full), mx, my);
        }
        int rule = y(2) + h + (pitch - h + GROUP) / 2;
        ctx.fill(M, rule, M + pw, rule + 1, 0x70FFFFFF);
        if (swatchY >= 0) {
            ctx.fill(M, y(1), M + 18, y(1) + h, 0xFF15181D);
            ctx.outline(M, y(1), 18, h, 0xFF3A424D);
        }
        if (swatchY >= 0 && S.paint.source == Source.MIX)
            MixChooserScreen.drawSwatch(ctx, S.paint.mix, M + 1, swatchY, 16);
        else if (swatchY >= 0 && S.paint.source == Source.GRADIENT) {
            if (S.paint.gradient != null)
                GradientChooserScreen.drawSwatch(ctx, S.paint.gradient, M + 1, swatchY, 16, 16);
        } else if (swatchY >= 0) PatternLibraryScreen.drawSwatch(ctx, S.paint.pattern, M + 1, swatchY, 16);
        if (swatchY >= 0 && !swatchActive) ctx.fill(M + 1, swatchY, M + 17, swatchY + 16, 0x99000000);
        for (EditBox f : locked) ctx.fill(f.getX(), f.getY(), f.getRight(), f.getBottom(), 0x80000000);

        Status status = status();
        cardBottom = -1;
        if (!status.line().isEmpty()) {
            int top = y(statusRow) + 4, textW = pw - 10;
            TwoLines notice = status.notice() == null ? null : TwoLines.of(font, status.notice(), textW);
            TwoLines two = TwoLines.of(font, status.line(), textW);
            String sub = two.lines().size() == 1 ? status.sub() : null;
            boolean subCut = sub != null && tw(sub) > textW;
            int noticeLines = notice == null ? 0 : notice.lines().size();
            int gap = noticeLines > 0 ? 4 : 0,
                    lines = Math.max(2, noticeLines + two.lines().size() + (sub == null ? 0 : 1)),
                    bottom = top + 9 + gap + 10 * lines;
            cardBottom = bottom;
            ctx.fill(M, top, M + pw, bottom, 0xD8000000);
            int ly = top + 5;
            for (int k = 0; k < noticeLines; k++, ly += 10)
                ctx.text(font, notice.lines().get(k), M + 5, ly, 0xFFFFC857, true);
            ly += gap;
            for (String l : two.lines()) {
                ctx.text(font, l, M + 5, ly, 0xFFE4E9EF, true);
                ly += 10;
            }
            if (sub != null) ctx.text(font, TwoLines.clip(font, sub, textW), M + 5, ly, 0xFF9AA5B3, true);
            StringBuilder tip = new StringBuilder();
            if (notice != null && notice.cut()) tip.append(status.notice());
            if (two.cut()) paragraph(tip, status.line());
            if (subCut || status.sub() != null && sub == null) paragraph(tip, status.sub());
            if (status.tip() != null) paragraph(tip, status.tip());
            boolean over = mx >= M && mx < M + pw && my >= top && my < bottom;
            if (!tip.isEmpty()) ctx.outline(M, top, pw, bottom - top, over ? 0xFF6B7684 : 0xFF3A424D);
            if (!tip.isEmpty() && over)
                ctx.setTooltipForNextFrame(font.split(Component.literal(tip.toString()), 240), mx, my);
        }

        picture.draw(ctx, font, S.is3d(), pvX0(), TOP, width - M, pvY1());
        if (S.is3d() && picture.painted() != null && picture.error() == null)
            ctx.text(font, tr("curvegen.paint.drag_hint"), pvX0() + 6, pvY1() - 14, 0xFF9AA5B3, true);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (super.mouseClicked(event, doubled)) return true;
        turning = S.is3d() && event.x() >= pvX0() && event.x() < width - M && event.y() >= TOP && event.y() < pvY1();
        return turning;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (turning) {
            picture.orbit(dx, dy);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        turning = false;
        return super.mouseReleased(event);
    }

    @Override
    public void removed() {
        picture.close();
        super.removed();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return parent != null && parent.isPauseScreen();
    }
}
