package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import com.mojang.blaze3d.platform.InputConstants;
import dev.curvegen.client.chroma.Chroma;
import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.ModSettings;
import dev.curvegen.client.Placement;
import dev.curvegen.client.PatternStore;
import dev.curvegen.client.PresetStore;
import dev.curvegen.client.edit.Capture;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.client.edit.Editor;
import dev.curvegen.core.Pieces.Family;
import dev.curvegen.core.PresetData;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.ShapeSettings.Gen;
import dev.curvegen.core.edit.Option;
import dev.curvegen.core.edit.PaintOptions;
import dev.curvegen.core.paint.Paint;
import dev.curvegen.core.edit.Radial;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

public class RadialScreen extends Screen {
    private static final ShapeSettings S = CurveGenClient.SETTINGS;

    private enum Page { ROOT, SHAPES_2D, SHAPES_3D, OPTIONS, BLOCKS, PAINT }

    private enum Stay { ALWAYS, CLICK, NEVER }

    private record Wedge(String label, String value, String off, String tip, ItemStack icon, IntConsumer scroll, Stay stay, Runnable select, int color) {
        Wedge(String label, String value, String off, String tip, ItemStack icon, IntConsumer scroll, Stay stay, Runnable select) {
            this(label, value, off, tip, icon, scroll, stay, select, TEXT);
        }

        Wedge tinted(int c) { return new Wedge(label, value, off, tip, icon, scroll, stay, select, c); }
    }

    private static final int TEXT = 0xFFFFFFFF, VALUE = 0xFFFFE08A, FIXED = 0xFFE8A8A0, MUTED = 0xFF8E98A4, PANEL = 0xF0101317,
            HOT_PANEL = 0xF02C4A78, HOT_WEDGE = 0xFF4F80C8, HOT_OFF = 0xFF4A525C, HOTBAR = 25, EDGE = 0xFF5A6472, PLACE = 0xFF9CE89C, DISCARD = 0xFFFFA0A0;

    private record Group(Object menu, String label) {}

    private record Kind(String label, Gen gen) {}
    private static final List<Kind> KINDS_2D = List.of(new Kind("curvegen.radial.kind.ellipse", Gen.ELLIPSE), new Kind("curvegen.radial.kind.equation", Gen.EQUATION), new Kind("curvegen.radial.kind.bezier", Gen.BEZIER)),
            KINDS_3D = List.of(new Kind("curvegen.radial.kind.ellipsoid", Gen.ELLIPSOID), new Kind("curvegen.radial.kind.torus", Gen.TORUS), new Kind("curvegen.radial.kind.equation3", Gen.EQUATION3),
                    new Kind("curvegen.radial.kind.bezier3", Gen.BEZIER3), new Kind("curvegen.radial.kind.surface", Gen.SURFACE));

    static boolean offers(Gen gen) {
        for (List<Kind> kinds : List.of(KINDS_2D, KINDS_3D))
            for (Kind k : kinds) if (k.gen == gen) return EditShape.supports(gen);
        return false;
    }

    private Page page = Page.ROOT;
    private boolean latched = ModSettings.radialToggle;
    private boolean keyUp;
    private List<Wedge> wedges = List.of();

    public RadialScreen() { super(Component.literal(tr("curvegen.radial.title"))); }

    private List<Wedge> build() {
        List<Wedge> out = new ArrayList<>();
        if (!Editor.isActive() && (page == Page.OPTIONS || page == Page.BLOCKS || page == Page.PAINT)) page = Page.ROOT;
        switch (page) {
            case ROOT -> { for (String id : Radial.order(Editor.isActive() ? Radial.EDIT : Radial.START, ModSettings.radialOrder)) out.add(top(id)); }
            case SHAPES_2D -> { for (Kind k : KINDS_2D) out.add(kind(k)); }
            case SHAPES_3D -> { for (Kind k : KINDS_3D) out.add(kind(k)); }
            case OPTIONS -> { for (Option o : Editor.options()) out.add(option(o)); }
            case BLOCKS -> { for (Family f : BlockChoices.FAMILIES) out.add(blocks(f)); }
            case PAINT -> {
                for (Option o : PaintOptions.of(S.paint, Chroma.available(), S.gen != Gen.EQUATION3)) out.add(option(o));
                Wedge src = out.getFirst();
                if (!Chroma.available()) out.set(0, new Wedge(src.label(), src.value(), src.off(), tr("curvegen.paint.source_gradient_needs"),
                        src.icon(), src.scroll(), src.stay(), src.select()));
                out.add(1, choose());
            }
        }
        return out;
    }

    private Wedge nav(String label, String off, Page to) { return new Wedge(label, null, off, null, null, null, Stay.ALWAYS, () -> page = to); }
    private Wedge leaf(String label, String off, Runnable select) { return new Wedge(label, null, off, null, null, null, Stay.NEVER, select); }

    private Wedge top(String id) {
        String name = tr(Radial.name(id));
        return switch (id) {
            case "2d" -> nav(name, null, Page.SHAPES_2D);
            case "3d" -> nav(name, null, Page.SHAPES_3D);
            case "presets" -> leaf(name, null, () -> minecraft.gui.setScreen(new PresetsScreen(null, S.gen, RadialScreen::loadPreset)));
            case "last" -> leaf(name, Editor.hasLast() ? null : tr("curvegen.radial.no_last"), Editor::restoreLast);
            case "capture" -> new Wedge(name, null, null, tr("curvegen.patterns.capture_tip"), null, null, Stay.NEVER,
                    () -> Capture.start(PatternLibraryScreen::choose));
            case "options" -> nav(name, Editor.options().isEmpty() ? tr("curvegen.radial.no_options") : null, Page.OPTIONS);
            case "blocks" -> nav(name, null, Page.BLOCKS);
            case "paint" -> nav(name, null, Page.PAINT);
            case "export" -> leaf(name, Editor.notReady(), () -> Placement.say(Component.literal(Editor.export())));
            case "full" -> leaf(name, null, () -> minecraft.gui.setScreen(new CurveScreen()));
            case "place" -> leaf(name, !Placement.canPlace(minecraft) ? tr("curvegen.editor.permission") : Editor.notReady(), Editor::confirm).tinted(PLACE);
            default -> new Wedge(name, null, null, null, null, null, Stay.ALWAYS, () -> { Editor.cancel(); page = Page.ROOT; }).tinted(DISCARD);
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
        if (withBlocks && p.applyBlocks(S, BlockChoices.CHOICE)) Placement.say(Component.literal(tr("curvegen.paint.preset_no_gradient")));
        if (!Editor.isActive() && EditShape.supports(S.gen)) Editor.start();
    }

    private Wedge option(Option o) {
        Group group = new Group(this, o.label());
        return switch (o) {
            case Option.Number n -> new Wedge(tr(n.label()), InputScreen.fmt(n.get().getAsDouble()), n.off() == null ? null : tr(n.off()), null, null,
                    d -> Editor.edit(group, () -> n.set().accept(n.stepped(n.get().getAsDouble(), d))), Stay.NEVER,
                    () -> minecraft.gui.setScreen(InputScreen.number(tr(n.label()), InputScreen.fmt(n.get().getAsDouble()), n.whole(), n.min(), n.max(),
                            v -> Editor.edit(null, () -> n.set().accept(v)))));
            case Option.Cycler c -> {
                IntConsumer step = d -> Editor.edit(group, () -> c.set().accept(Math.floorMod(c.get().getAsInt() + d, c.names().size())));
                yield new Wedge(tr(c.label()), tr(c.names().get(c.get().getAsInt())), c.off() == null ? null : tr(c.off()), null, null, step, Stay.CLICK, () -> step.accept(1));
            }
            case Option.Text t -> new Wedge(tr(t.label()), t.get().get(), t.off() == null ? null : tr(t.off()), null, null, null, Stay.NEVER,
                    () -> minecraft.gui.setScreen(InputScreen.text(tr(t.label()), t.get().get(), v -> dev.curvegen.client.Lang.text(t.check().apply(v)), v -> Editor.edit(null, () -> t.set().accept(v)))));
            case Option.Action a -> new Wedge(tr(a.label()), null, a.off() == null ? null : tr(a.off()), null, null, null, Stay.CLICK, () -> Editor.edit(null, a.run()));
        };
    }

    private Wedge choose() {
        if (S.paint.source == Paint.Source.GRADIENT) {
            String name = S.paint.gradient == null ? null : S.paint.gradient.name;
            return new Wedge(tr("curvegen.radial.paint.choose"), name, Chroma.available() ? null : tr("curvegen.paint.needs_chroma"),
                    tr("curvegen.paint.gradient_choose_tip"), null, null, Stay.NEVER,
                    () -> minecraft.gui.setScreen(new GradientChooserScreen(null, g -> Editor.edit(null, () -> S.paint.gradient = g))));
        }
        boolean mix = S.paint.source == Paint.Source.MIX;
        String name = mix ? MixChooserScreen.name(S.paint.mix) : PatternStore.shownName(S.paint.pattern);
        return new Wedge(tr("curvegen.radial.paint.choose"), name, null, tr(mix ? "curvegen.paint.mix_choose_tip" : "curvegen.paint.choose_tip"), null, null, Stay.NEVER,
                () -> minecraft.gui.setScreen(mix
                        ? new MixChooserScreen(null, m -> Editor.edit(null, () -> S.paint.mix = m))
                        : new PatternLibraryScreen(null, PatternLibraryScreen::choose, null)));
    }

    private Wedge blocks(Family f) {
        Block block = BlockChoices.CHOICE.get(f);
        String name = BlockChoices.familyName(f), off = null;
        if (!S.is3d() && S.floor && (f == Family.SLAB || f == Family.STAIRS))
            off = tr(f == Family.SLAB ? "curvegen.radial.flat_slab" : "curvegen.radial.flat_stairs");
        boolean full = f == Family.FULL;
        return new Wedge(name, full ? tr("curvegen.radial.always_on") : S.allows(f) ? tr("curvegen.option.on") : tr("curvegen.option.off"), off,
                tr(full ? "curvegen.radial.block_tip_full" : "curvegen.radial.block_tip", block.getName().getString()),
                new ItemStack(block), full ? null : _ -> Editor.edit(new Group(this, name), () -> S.allow(f, !S.allows(f))), Stay.NEVER,
                () -> minecraft.gui.setScreen(new BlockPickerScreen(null, f, chosen -> {
                    BlockChoices.CHOICE.put(f, chosen);
                    S.fullConnects = BlockChoices.fullConnects(S);
                })));
    }

    private Radial.Layout layout;
    private int layoutFor, layoutW, layoutH;

    private Radial.Layout layout() {
        if (layout == null || layoutFor != wedges.size() || layoutW != width || layoutH != height) {
            layout = Radial.layout(wedges.size(), width, height);
            layoutFor = wedges.size(); layoutW = width; layoutH = height;
        }
        return layout;
    }

    private int ringRadius() { return layout().ring(); }

    private double stretch() { return layout().stretch(); }

    private int hovered(double mx, double my) {
        boolean round = ModSettings.radialRound;
        // A label picks its own wedge even where a squeezed layout puts it across a neighbour's angle.
        int label = Radial.labelAt(layout().at(), mx - width / 2, my - height / 2);
        if (label >= 0) return label;
        return Radial.wedgeAt(mx - Radial.centre(width, round), my - Radial.centre(height, round), wedges.size(), Radial.RING_IN, stretch(), round);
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
        if (page == Page.ROOT) onClose(); else page = Page.ROOT;
    }

    private void keyCameUp() {
        boolean chooses = !latched && !keyUp;
        keyUp = true;
        if (chooses) choose(hovered(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()), minecraft.mouseHandler.getScaledYPos(minecraft.getWindow())), true);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (CurveGenClient.RADIAL.matches(event)) { keyCameUp(); return true; }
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
            if (at >= 0) choose(at, false); else back();
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && at >= 0) choose(at, false);
        else back();
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (CurveGenClient.RADIAL.matchesMouse(event)) { keyCameUp(); return true; }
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
    private byte[] zones;
    private int ringFor, ringScale, ringRadius;
    private double ringStretch;
    private boolean ringRound;

    private String fit(String text, int room) {
        if (font.width(text) <= room) return text;
        String cut = font.plainSubstrByWidth(text, room - font.width("…"));
        int space = cut.lastIndexOf(' ');
        return (space > 0 ? cut.substring(0, space) : cut) + "…";
    }

    private static int valueColor(Wedge w) {
        if (w.off != null) return MUTED;
        if (w.value.equals(tr("curvegen.option.on")) || w.scroll == null && w.icon != null) return PLACE;
        if (w.value.equals(tr("curvegen.option.off"))) return FIXED;
        return VALUE;
    }

    /** Marks each pixel of the ring's box as outside it, in the hub, or in the disc behind the wedges and their seams. */
    private static byte[] zones(double stretch, boolean round, int scale, int radius) {
        int half = Radial.ringHalf(stretch, round, scale, radius), w = 2 * half, high = radius * scale;
        byte[] out = new byte[w * 2 * high];
        for (int j = 0; j < 2 * high; j++)
            for (int i = 0; i < w; i++) {
                double dx = i + 0.5 - half, dy = j + 0.5 - high, r = Math.hypot(round ? dx : dx / stretch, dy);
                out[j * w + i] = r < (Radial.RING_IN - 1) * scale ? HUB : r <= high ? DISC : 0;
            }
        return out;
    }

    private static final byte HUB = 1, DISC = 2;

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        int mx = ctx.mouseX(), my = ctx.mouseY();
        wedges = build();
        int n = wedges.size(), cx = width / 2, cy = height / 2, hot = hovered(mx, my);
        boolean round = ModSettings.radialRound;
        int scale = Math.max(1, minecraft.getWindow().getGuiScale());
        int radius = ringRadius(), half = Radial.ringHalf(stretch(), round, scale, radius), ringW = 2 * half, high = radius * scale;
        if (ring == null || ringFor != n || ringStretch != stretch() || ringRound != round || ringScale != scale || ringRadius != radius) {
            ring = Radial.ring(n, stretch(), round, scale, radius); zones = zones(stretch(), round, scale, radius);
            ringFor = n; ringStretch = stretch(); ringRound = round; ringScale = scale; ringRadius = radius;
        }
        var m = ctx.pose();
        m.pushMatrix();
        m.translate((float) Radial.centre(width, round), (float) Radial.centre(height, round));
        m.scale(1f / scale, 1f / scale);
        for (int j = 0; j < 2 * high; j++)
            for (int i = 0; i < ringW; ) {
                byte w = ring[j * ringW + i];
                byte zone = zones[j * ringW + i];
                int end = i + 1;
                while (end < ringW && ring[j * ringW + end] == w && zones[j * ringW + end] == zone) end++;
                int color = zone == HUB ? (hot < 0 ? 0xFF2C4A78 : 0xFF101317) : zone == 0 ? 0 : w < 0 ? 0xFF0B0E11
                        : w != hot ? (wedges.get(w).off != null ? 0xFF1E242B : w % 2 == 0 ? 0xFF2A323C : 0xFF323B46) : wedges.get(w).off != null ? HOT_OFF : HOT_WEDGE;
                if (color != 0) ctx.fill(i - half, j - high, end - half, j - high + 1, color);
                i = end;
            }
        int[][] at = layout().at();
        for (int k = 0; k < n; k++) {
            double dx = cx + at[k][0] + Radial.LABEL_W / 2.0 - Radial.centre(width, round), dy = cy + at[k][1] + Radial.LABEL_H / 2.0 - Radial.centre(height, round);
            double from = radius / Math.hypot(round ? dx : dx / stretch(), dy), to = 1 - Math.min(Radial.LABEL_W / 2.0 / Math.abs(dx), Radial.LABEL_H / 2.0 / Math.abs(dy));
            int steps = (int) (Math.hypot(dx, dy) * (to - from) * scale);
            int color = k != hot ? 0xFF9AA4B0 : wedges.get(k).off != null ? 0xFFB8C0CA : 0xFF9CC0F2;
            for (int pass = 0; pass < 2; pass++)
                for (int step = 0; step <= steps; step++) {
                    double t = from + (to - from) * step / Math.max(1, steps);
                    int px = (int) Math.floor(dx * t * scale), py = (int) Math.floor(dy * t * scale), dot = pass == 0 ? scale : Math.max(1, scale - 1);
                    ctx.fill(px - dot, py - dot, px + dot, py + dot, pass == 0 ? 0xC00B0E11 : color);
                }
        }
        m.popMatrix();
        double mid = (Radial.RING_IN + radius) / 2.0 + 2;
        for (int k = 0; k < n; k++) {
            Wedge w = wedges.get(k);
            if (w.icon == null) continue;
            // Picking measures angles in the stretched layout, so on a round ring the icon follows that direction and checks the slice it really gets.
            double a = 2 * Math.PI * k / n, spread = Math.PI / n, x = stretch() * Math.sin(a), y = -Math.cos(a), len = round ? Math.hypot(x, y) : 1;
            double slice = round ? Math.atan2(stretch() * Math.sin(a + spread), Math.cos(a + spread)) - Math.atan2(stretch() * Math.sin(a - spread), Math.cos(a - spread)) : 2 * spread;
            if (Math.abs(Math.IEEEremainder(slice, 2 * Math.PI)) * mid < 22 && n > 1) continue;
            int ix = (int) Math.round(Radial.centre(width, round) + mid * x / len), iy = (int) Math.round(Radial.centre(height, round) + mid * y / len);
            ctx.item(w.icon, ix - 8, iy - 8);
        }
        String glyph = page == Page.ROOT ? "×" : "←";
        m.pushMatrix();
        m.translate(cx, cy);
        m.scale(2, 2);
        ctx.text(font, glyph, -font.width(glyph) / 2, -4, hot < 0 ? TEXT : 0xFFC8CED6, false);
        m.popMatrix();

        for (int k = 0; k < n; k++) {
            Wedge w = wedges.get(k);
            int x = cx + at[k][0], y = cy + at[k][1];
            boolean on = w.off == null, lit = k == hot;
            ctx.fill(x, y, x + Radial.LABEL_W, y + Radial.LABEL_H, lit ? (on ? HOT_PANEL : 0xF02A3038) : PANEL);
            if (lit && on) ctx.outline(x - 1, y - 1, Radial.LABEL_W + 2, Radial.LABEL_H + 2, TEXT);
            ctx.outline(x, y, Radial.LABEL_W, Radial.LABEL_H, lit ? (on ? TEXT : 0xFFB8C0CA) : EDGE);
            int left = x + 4, room = Radial.LABEL_W - 8;
            if (w.icon != null) { ctx.fill(x + 2, y + 3, x + 20, y + 21, 0xFF4E5866); ctx.item(w.icon, x + 3, y + 4); left += 18; room -= 18; }
            String label = fit(w.label, room);
            int labelColor = !on ? MUTED : lit ? TEXT : w.color;
            if (w.value == null) ctx.text(font, label, w.icon != null ? left : x + (Radial.LABEL_W - font.width(label)) / 2, y + 8, labelColor);
            else {
                String value = fit(w.value, room);
                ctx.text(font, label, w.icon != null ? left : x + (Radial.LABEL_W - font.width(label)) / 2, y + 3, labelColor);
                int valueColor = valueColor(w);
                ctx.text(font, value, w.icon != null ? left : x + (Radial.LABEL_W - font.width(value)) / 2, y + 13, lit && valueColor == PLACE ? 0xFFC8FFC8 : valueColor);
            }
        }

        String key = CurveGenClient.RADIAL.getTranslatedKeyMessage().getString();
        String title = switch (page) {
            case ROOT -> Editor.isActive() ? Editor.describe() : tr("curvegen.radial.start");
            case SHAPES_2D -> tr("curvegen.radial.2d"); case SHAPES_3D -> tr("curvegen.radial.3d"); case OPTIONS -> tr("curvegen.radial.options"); case BLOCKS -> tr("curvegen.radial.blocks");
            case PAINT -> tr("curvegen.paint.title");
        };
        Wedge lit = hot >= 0 ? wedges.get(hot) : null;
        String tip = lit == null ? (latched && page != Page.ROOT ? tr("curvegen.radial.back") : null) : lit.off != null ? lit.off : lit.tip;
        boolean scrolls = wedges.stream().anyMatch(w -> w.scroll != null);
        String hint = tr("curvegen.radial.hint." + (latched ? "click" : "release") + (scrolls ? ".scroll" : ""), title, key);
        String foot = tip != null ? tip : hint;
        // Text clipped at a word can lose the part that tells it apart, so the footer leads with it in full.
        List<String> head = new ArrayList<>();
        if (lit != null) {
            int room = Radial.LABEL_W - 8 - (lit.icon != null ? 18 : 0);
            if (font.width(lit.label) > room) head.add(lit.label);
            if (lit.value != null && font.width(lit.value) > room && !foot.startsWith(lit.value + '\n')) head.add(lit.value);
        }
        for (String line : head.reversed()) foot = line + '\n' + foot;
        TwoLines two = TwoLines.of(font, foot, width - 12);
        List<String> lines = two.lines();
        int shown = lines.size(), bottom = height - HOTBAR, top = bottom - shown * 10, w = two.width(font), low = 0;
        for (int[] a : at) low = Math.max(low, cy + a[1] + Radial.LABEL_H);
        // On a short screen a two-line hint would reach the lowest label, so it covers the top of the hotbar instead.
        if (top - 3 < low + 2) { bottom = height - 2; top = bottom - shown * 10; }
        ctx.fill((width - w) / 2 - 4, top - 3, (width + w) / 2 + 4, bottom + 1, PANEL);
        boolean why = lit != null && lit.off != null;
        for (int k = 0; k < shown; k++)
            ctx.text(font, lines.get(k), (width - font.width(lines.get(k))) / 2, top + k * 10, why && !head.contains(lines.get(k)) ? VALUE : 0xFFDDE3EA);
        if (two.cut()) ctx.setTooltipForNextFrame(font.split(Component.literal(foot), 240), mx, my);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx) { ctx.fill(0, 0, width, height, 0x40000000); }

    @Override
    public boolean isPauseScreen() { return false; }
}
