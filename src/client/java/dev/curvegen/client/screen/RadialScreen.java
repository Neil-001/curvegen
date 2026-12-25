package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import com.mojang.blaze3d.platform.InputConstants;
import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.CushionOptions;
import dev.curvegen.client.Lang;
import dev.curvegen.client.ModSettings;
import dev.curvegen.client.PatternStore;
import dev.curvegen.client.Placement;
import dev.curvegen.client.PresetStore;
import dev.curvegen.client.chroma.Chroma;
import dev.curvegen.client.edit.Capture;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.client.edit.Editor;
import dev.curvegen.core.Pieces.Family;
import dev.curvegen.core.PresetData;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.ShapeSettings.Gen;
import dev.curvegen.core.edit.Option;
import dev.curvegen.core.edit.PaintOptions;
import dev.curvegen.core.edit.Radial;
import dev.curvegen.core.paint.Paint;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

public class RadialScreen extends Screen {
    private static final ShapeSettings S = CurveGenClient.SETTINGS;

    private enum Page {
        ROOT,
        SHAPES_2D,
        SHAPES_3D,
        OPTIONS,
        BLOCKS,
        PAINT
    }

    private enum Stay {
        ALWAYS,
        CLICK,
        NEVER
    }

    private record Wedge(
            String label,
            String value,
            String off,
            String tip,
            ItemStack icon,
            IntConsumer scroll,
            Stay stay,
            Runnable select,
            int color) {
        Wedge(
                String label,
                String value,
                String off,
                String tip,
                ItemStack icon,
                IntConsumer scroll,
                Stay stay,
                Runnable select) {
            this(label, value, off, tip, icon, scroll, stay, select, value == null ? TEXT : VALUE);
        }

        Wedge tinted(int c) {
            return new Wedge(label, value, off, tip, icon, scroll, stay, select, c);
        }
    }

    private static final int TEXT = 0xFFFFFFFF,
            VALUE = 0xFFFFE08A,
            OFF = 0xFFC4C9D2,
            MUTED = 0xFF8E98A4,
            PANEL = 0xF0101317,
            HOT_PANEL = 0xF02C4A78,
            EDGE = 0xFF5A6472,
            PLACE = 0xFF9CE89C,
            DISCARD = 0xFFFFA0A0;
    private static final int WEDGE = 0xB0202830,
            WEDGE_OFF = 0x70202830,
            WEDGE_HOT = 0xF0FFFFFF,
            WEDGE_HOT_OFF = 0xD8A8B0BA,
            HUB = 0xF0202830;

    private record Group(Object menu, String label) {}

    private record Kind(String label, Gen gen) {}

    private static final List<Kind>
            KINDS_2D =
                    List.of(
                            new Kind("curvegen.radial.kind.ellipse", Gen.ELLIPSE),
                            new Kind("curvegen.radial.kind.equation", Gen.EQUATION),
                            new Kind("curvegen.radial.kind.bezier", Gen.BEZIER)),
            KINDS_3D =
                    List.of(
                            new Kind("curvegen.radial.kind.ellipsoid", Gen.ELLIPSOID),
                            new Kind("curvegen.radial.kind.torus", Gen.TORUS),
                            new Kind("curvegen.radial.kind.equation3", Gen.EQUATION3),
                            new Kind("curvegen.radial.kind.bezier3", Gen.BEZIER3),
                            new Kind("curvegen.radial.kind.surface", Gen.SURFACE));

    static boolean offers(Gen gen) {
        for (List<Kind> kinds : List.of(KINDS_2D, KINDS_3D))
            for (Kind k : kinds) if (k.gen == gen) return EditShape.supports(gen);
        return false;
    }

    private Page page = Page.ROOT;
    private boolean latched = ModSettings.radialToggle;
    private boolean keyUp;
    private List<Wedge> wedges = List.of();

    public RadialScreen() {
        super(Component.literal(tr("curvegen.radial.title")));
    }

    private List<Wedge> build() {
        List<Wedge> out = new ArrayList<>();
        if (!Editor.isActive() && (page == Page.OPTIONS || page == Page.BLOCKS || page == Page.PAINT)) page = Page.ROOT;
        switch (page) {
            case ROOT -> {
                for (String id : Radial.order(Editor.isActive() ? Radial.EDIT : Radial.START, ModSettings.radialOrder))
                    out.add(top(id));
            }
            case SHAPES_2D -> {
                for (Kind k : KINDS_2D) out.add(kind(k));
            }
            case SHAPES_3D -> {
                for (Kind k : KINDS_3D) out.add(kind(k));
            }
            case OPTIONS -> {
                for (Option o : Editor.options()) out.add(option(o));
            }
            case BLOCKS -> {
                for (Family f : BlockChoices.FAMILIES) out.add(blocks(f));
                out.add(cushions());
                out.add(option(CushionOptions.level(S)));
            }
            case PAINT -> {
                for (Option o : PaintOptions.of(S.paint, Chroma.available(), S.gen != Gen.EQUATION3))
                    out.add(option(o));
                Wedge src = out.getFirst();
                if (!Chroma.available())
                    out.set(
                            0,
                            new Wedge(
                                    src.label(),
                                    src.value(),
                                    src.off(),
                                    tr("curvegen.paint.source_gradient_needs"),
                                    src.icon(),
                                    src.scroll(),
                                    src.stay(),
                                    src.select()));
                out.add(1, choose());
            }
        }
        return out;
    }

    private Wedge nav(String label, String off, Page to) {
        return new Wedge(label, null, off, null, null, null, Stay.ALWAYS, () -> page = to);
    }

    private Wedge leaf(String label, String off, Runnable select) {
        return new Wedge(label, null, off, null, null, null, Stay.NEVER, select);
    }

    private Wedge top(String id) {
        String name = tr(Radial.name(id));
        return switch (id) {
            case "2d" -> nav(name, null, Page.SHAPES_2D);
            case "3d" -> nav(name, null, Page.SHAPES_3D);
            case "presets" ->
                leaf(
                        name,
                        null,
                        () -> minecraft.gui.setScreen(new PresetsScreen(null, S.gen, RadialScreen::loadPreset)));
            case "last" -> leaf(name, Editor.hasLast() ? null : tr("curvegen.radial.no_last"), Editor::restoreLast);
            case "capture" ->
                new Wedge(
                        name,
                        null,
                        null,
                        tr("curvegen.patterns.capture_tip"),
                        null,
                        null,
                        Stay.NEVER,
                        () -> Capture.start(PatternLibraryScreen::choose));
            case "options" ->
                nav(name, Editor.options().isEmpty() ? tr("curvegen.radial.no_options") : null, Page.OPTIONS);
            case "blocks" -> nav(name, null, Page.BLOCKS);
            case "paint" -> nav(name, null, Page.PAINT);
            case "export" -> leaf(name, Editor.notReady(), () -> Placement.say(Component.literal(Editor.export())));
            case "full" -> leaf(name, null, () -> minecraft.gui.setScreen(new CurveScreen()));
            case "place" ->
                leaf(
                                name,
                                !Placement.canPlace(minecraft) ? tr("curvegen.editor.permission") : Editor.notReady(),
                                Editor::confirm)
                        .tinted(PLACE);
            default ->
                new Wedge(name, null, null, null, null, null, Stay.ALWAYS, () -> {
                            Editor.cancel();
                            page = Page.ROOT;
                        })
                        .tinted(DISCARD);
        };
    }

    private Wedge kind(Kind k) {
        String off = !EditShape.supports(k.gen) ? tr("curvegen.radial.unsupported") : null;
        return leaf(tr(k.label), off, () -> {
            S.gen = k.gen;
            if (!Placement.canPlace(minecraft)) Placement.say(Component.literal(tr("curvegen.editor.permission_hint")));
            Editor.start();
        });
    }

    private static void loadPreset(PresetStore.Preset p, boolean withBlocks) {
        Gen g = p.gen();
        if (g == null) return;
        PresetData.apply(p.data, g, S);
        if (withBlocks && p.applyBlocks(S, BlockChoices.CHOICE))
            Placement.say(Component.literal(tr("curvegen.paint.preset_no_gradient")));
        if (!Editor.isActive() && EditShape.supports(S.gen)) Editor.start();
    }

    private Wedge option(Option o) {
        Group group = new Group(this, o.label());
        return switch (o) {
            case Option.Number n ->
                new Wedge(
                        tr(n.label()),
                        InputScreen.fmt(n.get().getAsDouble()),
                        n.off() == null ? null : tr(n.off()),
                        null,
                        null,
                        d -> Editor.edit(
                                group, () -> n.set().accept(n.stepped(n.get().getAsDouble(), d))),
                        Stay.NEVER,
                        () -> minecraft.gui.setScreen(InputScreen.number(
                                        tr(n.label()),
                                        n,
                                        v -> Editor.edit(null, () -> n.set().accept(v)))
                                .ignoring(CurveGenClient.RADIAL)));
            case Option.Cycler c -> {
                IntConsumer step = d -> Editor.edit(
                        group,
                        () -> c.set()
                                .accept(Math.floorMod(
                                        c.get().getAsInt() + d, c.names().size())));
                String key = c.names().get(c.get().getAsInt());
                boolean on = key.equals("curvegen.choice.on"), toggle = on || key.equals("curvegen.choice.off");
                yield new Wedge(
                        tr(c.label()),
                        tr(key),
                        c.off() == null ? null : tr(c.off()),
                        null,
                        null,
                        step,
                        Stay.CLICK,
                        () -> step.accept(1),
                        toggle ? (on ? PLACE : OFF) : VALUE);
            }
            case Option.Text t ->
                new Wedge(
                        tr(t.label()),
                        t.get().get(),
                        t.off() == null ? null : tr(t.off()),
                        null,
                        null,
                        null,
                        Stay.NEVER,
                        () -> minecraft.gui.setScreen(InputScreen.text(
                                        tr(t.label()),
                                        t.get().get(),
                                        tr(
                                                S.gen == Gen.EQUATION3
                                                        ? "curvegen.screen.anything_in_x_y_and_z_with_or_where"
                                                        : "curvegen.screen.equation_2d_tooltip"),
                                        v -> Lang.text(t.check().apply(v)),
                                        v -> Editor.edit(null, () -> t.set().accept(v)))
                                .ignoring(CurveGenClient.RADIAL)));
            case Option.Action a ->
                new Wedge(
                        tr(a.label()),
                        null,
                        a.off() == null ? null : tr(a.off()),
                        null,
                        null,
                        null,
                        Stay.CLICK,
                        () -> Editor.edit(null, a.run()));
        };
    }

    private Wedge choose() {
        if (S.paint.source == Paint.Source.GRADIENT) {
            String name = S.paint.gradient == null ? null : S.paint.gradient.name;
            return new Wedge(
                    tr("curvegen.radial.paint.choose"),
                    name,
                    Chroma.available() ? null : tr("curvegen.paint.needs_chroma"),
                    tr("curvegen.paint.gradient_choose_tip"),
                    null,
                    null,
                    Stay.NEVER,
                    () -> minecraft.gui.setScreen(new GradientChooserScreen(
                            null, g -> Editor.edit(null, () -> S.paint.gradient = g))));
        }
        boolean mix = S.paint.source == Paint.Source.MIX;
        String name = mix ? MixChooserScreen.name(S.paint.mix) : PatternStore.shownName(S.paint.pattern);
        return new Wedge(
                tr("curvegen.radial.paint.choose"),
                name,
                null,
                tr(mix ? "curvegen.paint.mix_choose_tip" : "curvegen.paint.choose_tip"),
                null,
                null,
                Stay.NEVER,
                () -> minecraft.gui.setScreen(
                        mix
                                ? new MixChooserScreen(null, m -> Editor.edit(null, () -> S.paint.mix = m))
                                : new PatternLibraryScreen(null, PatternLibraryScreen::choose, null)));
    }

    private Wedge blocks(Family f) {
        Block block = BlockChoices.CHOICE.get(f);
        String name = BlockChoices.familyName(f), off = null;
        if (!S.is3d() && S.floor && (f == Family.SLAB || f == Family.STAIRS))
            off = tr(f == Family.SLAB ? "curvegen.radial.flat_slab" : "curvegen.radial.flat_stairs");
        boolean full = f == Family.FULL, on = full || S.allows(f);
        return new Wedge(
                name,
                full ? tr("curvegen.radial.always_on") : Lang.optionStatus(on).getString(),
                off,
                tr(
                        full ? "curvegen.radial.block_tip_full" : "curvegen.radial.block_tip",
                        block.getName().getString()),
                new ItemStack(block),
                full ? null : _ -> Editor.edit(new Group(this, name), () -> S.allow(f, !S.allows(f))),
                Stay.NEVER,
                () -> minecraft.gui.setScreen(new BlockPickerScreen(null, f, chosen -> {
                    BlockChoices.CHOICE.put(f, chosen);
                    S.fullConnects = BlockChoices.fullConnects(S);
                })),
                on ? PLACE : OFF);
    }

    private Wedge cushions() {
        String name = tr("curvegen.cushions"), off = CushionOptions.off(S);
        DyeColor color = CushionOptions.color(S);
        return new Wedge(
                name,
                Lang.optionStatus(S.cushions).getString(),
                off == null ? null : tr(off),
                tr("curvegen.cushions.radial_tip", CushionOptions.colorName(color)),
                CushionOptions.icon(color),
                _ -> Editor.edit(new Group(this, name), () -> S.cushions = !S.cushions),
                Stay.NEVER,
                () -> minecraft.gui.setScreen(
                        new CushionPickerScreen(null, chosen -> Editor.edit(null, () -> S.cushionColor = chosen))),
                S.cushions ? PLACE : OFF);
    }

    private Radial.Layout layout;
    private int layoutFor, layoutW, layoutH, footerBottom;

    private Radial.Layout layout() {
        if (layout == null || layoutFor != wedges.size() || layoutW != width || layoutH != height) {
            layout = Radial.layout(wedges.size(), width, height);
            footerBottom = Radial.footerBottom(height, layout.at());
            layoutFor = wedges.size();
            layoutW = width;
            layoutH = height;
        }
        return layout;
    }

    private int ringRadius() {
        return layout().ring();
    }

    private double stretch() {
        return layout().stretch();
    }

    private int hovered(double mx, double my) {
        boolean round = ModSettings.radialRound;
        int midX = width / 2, midY = height / 2;
        int label = Radial.labelAt(layout().at(), mx - midX, my - midY);
        if (label >= 0) return label;
        return Radial.wedgeAt(
                mx - Radial.centre(width, round),
                my - Radial.centre(height, round),
                wedges.size(),
                Radial.RING_IN,
                stretch(),
                round);
    }

    private void choose(int index, boolean released) {
        wedges = build();
        Wedge w = index >= 0 && index < wedges.size() ? wedges.get(index) : null;
        if (w == null || w.off != null) {
            if (released) onClose();
            return;
        }
        AbstractWidget.playButtonClickSound(minecraft.getSoundManager());
        if (w.stay == Stay.NEVER || w.stay == Stay.CLICK && released) minecraft.gui.setScreen(null);
        else latched = true;
        w.select.run();
    }

    private void back() {
        if (page == Page.ROOT) onClose();
        else page = Page.ROOT;
    }

    private void keyCameUp() {
        boolean chooses = !latched && !keyUp;
        keyUp = true;
        if (chooses)
            choose(
                    hovered(
                            minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()),
                            minecraft.mouseHandler.getScaledYPos(minecraft.getWindow())),
                    true);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (CurveGenClient.RADIAL.matches(event)) {
            keyCameUp();
            return true;
        }
        return super.keyReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (CurveGenClient.RADIAL.matches(event)) {
            if (latched && keyUp) onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void tick() {
        if (keyUp) return;
        InputConstants.Key key = InputConstants.getKey(CurveGenClient.RADIAL.saveString());
        if (key.getType() == InputConstants.Type.KEYBOARD && !InputConstants.isKeyDown(key.getValue())) keyCameUp();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        int at = hovered(event.x(), event.y());
        if (CurveGenClient.RADIAL.matchesMouse(event)) {
            keyUp = true;
            if (at >= 0) choose(at, false);
            else back();
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && at >= 0) choose(at, false);
        else back();
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (CurveGenClient.RADIAL.matchesMouse(event)) {
            keyCameUp();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        wedges = build();
        int at = hovered(mx, my);
        if (at >= 0 && v != 0) {
            Wedge w = wedges.get(at);
            if (w.off == null && w.scroll != null) w.scroll.accept(v > 0 ? 1 : -1);
        }
        return true;
    }

    private byte[] ring;
    private boolean[] hub;
    private int ringFor, ringScale, ringRadius;
    private double ringStretch;
    private boolean ringRound;

    private static boolean[] hub(double stretch, boolean round, int scale, int radius) {
        int half = Radial.ringHalf(stretch, round, scale, radius), w = 2 * half, high = radius * scale;
        boolean[] out = new boolean[w * 2 * high];
        for (int j = 0; j < 2 * high; j++)
            for (int i = 0; i < w; i++) {
                double dx = i + 0.5 - half, dy = j + 0.5 - high;
                out[j * w + i] = Math.hypot(round ? dx : dx / stretch, dy) < (Radial.RING_IN - 1.5) * scale;
            }
        return out;
    }

    private static void glyph(GuiGraphicsExtractor ctx, boolean back, int scale, int color) {
        int h = scale * 3 / 4, a = (back ? 5 : 4) * scale;
        if (!back) {
            for (int j = -a; j < a; j++) {
                ctx.fill(j - h, j, j + h + 1, j + 1, color);
                ctx.fill(-j - 1 - h, j, -j + h, j + 1, color);
            }
            return;
        }
        int k = Math.max(1, (int) Math.round((2 * h + 1) / (2 * Math.sqrt(2)))), b = 4 * scale;
        ctx.fill(-a, -k, a + h, k, color);
        for (int j = -b; j < b; j++) {
            int d = j >= 0 ? j : -j - 1;
            ctx.fill(-a + d - h, j, -a + d + h + 1, j + 1, color);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        int mx = ctx.mouseX(), my = ctx.mouseY();
        wedges = build();
        int n = wedges.size(), cx = width / 2, cy = height / 2, hot = hovered(mx, my);
        boolean round = ModSettings.radialRound;
        int scale = Math.max(1, minecraft.getWindow().getGuiScale());
        int radius = ringRadius(),
                half = Radial.ringHalf(stretch(), round, scale, radius),
                ringW = 2 * half,
                high = radius * scale;
        if (ring == null
                || ringFor != n
                || ringStretch != stretch()
                || ringRound != round
                || ringScale != scale
                || ringRadius != radius) {
            ring = Radial.ring(n, stretch(), round, scale, radius);
            hub = hub(stretch(), round, scale, radius);
            ringFor = n;
            ringStretch = stretch();
            ringRound = round;
            ringScale = scale;
            ringRadius = radius;
        }
        var m = ctx.pose();
        m.pushMatrix();
        m.translate((float) Radial.centre(width, round), (float) Radial.centre(height, round));
        m.scale(1f / scale, 1f / scale);
        for (int j = 0; j < 2 * high; j++)
            for (int i = 0; i < ringW; ) {
                int at = j * ringW + i;
                byte w = ring[at];
                boolean inHub = hub[at];
                int end = i + 1;
                while (end < ringW && ring[at + end - i] == w && hub[at + end - i] == inHub) end++;
                boolean off = w >= 0 && wedges.get(w).off != null;
                int color = inHub
                        ? (hot < 0 ? WEDGE_HOT : HUB)
                        : w < 0 ? 0 : w != hot ? (off ? WEDGE_OFF : WEDGE) : off ? WEDGE_HOT_OFF : WEDGE_HOT;
                if (color != 0) ctx.fill(i - half, j - high, end - half, j - high + 1, color);
                i = end;
            }
        glyph(ctx, page != Page.ROOT, scale, hot < 0 ? 0xFF202830 : TEXT);
        m.popMatrix();
        int[][] at = layout().at();
        double mid = (Radial.RING_IN + radius) / 2.0 + 2;
        for (int k = 0; k < n; k++) {
            Wedge w = wedges.get(k);
            if (w.icon == null) continue;
            double a = 2 * Math.PI * k / n,
                    spread = Math.PI / n,
                    x = stretch() * Math.sin(a),
                    y = -Math.cos(a),
                    len = round ? Math.hypot(x, y) : 1;
            double slice = round
                    ? Math.atan2(stretch() * Math.sin(a + spread), Math.cos(a + spread))
                            - Math.atan2(stretch() * Math.sin(a - spread), Math.cos(a - spread))
                    : 2 * spread;
            if (Math.abs(Math.IEEEremainder(slice, 2 * Math.PI)) * mid < 22 && n > 1) continue;
            int ix = (int) Math.round(Radial.centre(width, round) + mid * x / len),
                    iy = (int) Math.round(Radial.centre(height, round) + mid * y / len);
            ctx.item(w.icon, ix - 8, iy - 8);
        }

        for (int k = 0; k < n; k++) {
            Wedge w = wedges.get(k);
            int x = cx + at[k][0], y = cy + at[k][1];
            boolean on = w.off == null, lit = k == hot;
            ctx.fill(x, y, x + Radial.LABEL_W, y + Radial.LABEL_H, lit ? (on ? HOT_PANEL : 0xF02A3038) : PANEL);
            if (lit && on) ctx.outline(x - 1, y - 1, Radial.LABEL_W + 2, Radial.LABEL_H + 2, TEXT);
            ctx.outline(x, y, Radial.LABEL_W, Radial.LABEL_H, lit ? (on ? TEXT : 0xFFB8C0CA) : EDGE);
            int left = x + 4, room = Radial.LABEL_W - 8;
            if (w.icon != null) {
                ctx.fill(x + 2, y + 3, x + 20, y + 21, 0xFF4E5866);
                ctx.item(w.icon, x + 3, y + 4);
                left += 18;
                room -= 18;
            }
            String label = TwoLines.clip(font, w.label, room);
            int labelColor = !on ? MUTED : w.value == null ? w.color : TEXT;
            if (w.value == null)
                ctx.text(
                        font,
                        label,
                        w.icon != null ? left : x + (Radial.LABEL_W - font.width(label)) / 2,
                        y + 8,
                        labelColor);
            else {
                String value = TwoLines.clip(font, w.value, room);
                ctx.text(
                        font,
                        label,
                        w.icon != null ? left : x + (Radial.LABEL_W - font.width(label)) / 2,
                        y + 3,
                        labelColor);
                ctx.text(
                        font,
                        value,
                        w.icon != null ? left : x + (Radial.LABEL_W - font.width(value)) / 2,
                        y + 13,
                        on ? w.color : MUTED);
            }
        }

        String key = CurveGenClient.RADIAL.getTranslatedKeyMessage().getString();
        String title = switch (page) {
            case ROOT -> Editor.isActive() ? Editor.describe() : tr("curvegen.radial.start");
            case SHAPES_2D -> tr("curvegen.radial.2d");
            case SHAPES_3D -> tr("curvegen.radial.3d");
            case OPTIONS -> tr("curvegen.radial.options");
            case BLOCKS -> tr("curvegen.radial.blocks");
            case PAINT -> tr("curvegen.paint.title");
        };
        Wedge lit = hot >= 0 ? wedges.get(hot) : null;
        String tip = lit == null ? (latched && page != Page.ROOT ? tr("curvegen.radial.back") : null) : lit.tip;
        boolean why = lit != null && lit.off != null;
        List<String> help = new ArrayList<>();
        if (why) help.add(lit.off);
        if (lit != null) {
            int room = Radial.LABEL_W - 8 - (lit.icon != null ? 18 : 0);
            if (font.width(lit.label) > room) help.add(lit.label);
            if (lit.value != null && font.width(lit.value) > room) help.add(lit.value);
        }
        if (!why) {
            boolean scrolls = wedges.stream().anyMatch(w -> w.scroll != null);
            help.add(
                    tip != null
                            ? tip
                            : tr(
                                    "curvegen.radial.hint." + (latched ? "click" : "release")
                                            + (scrolls ? ".scroll" : ""),
                                    title,
                                    key));
        }
        String foot = String.join(String.valueOf('\n'), help);
        TwoLines two = TwoLines.of(font, foot, width - 12);
        List<String> lines = two.lines();
        int shown = lines.size(), top = footerBottom - shown * 10, w = two.width(font);
        ctx.fill((width - w) / 2 - 4, top - 3, (width + w) / 2 + 4, footerBottom + 1, PANEL);
        int reasonLines =
                why ? font.split(Component.literal(lit.off), width - 12).size() : 0;
        for (int k = 0; k < shown; k++)
            ctx.text(
                    font,
                    lines.get(k),
                    (width - font.width(lines.get(k))) / 2,
                    top + k * 10,
                    k < reasonLines ? VALUE : 0xFFDDE3EA);
        if (two.cut()) ctx.setTooltipForNextFrame(font.split(Component.literal(foot), 240), mx, my);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx) {}

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
