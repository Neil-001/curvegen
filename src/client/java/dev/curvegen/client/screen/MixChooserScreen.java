package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import com.mojang.blaze3d.platform.InputConstants;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.MixSources;
import dev.curvegen.client.PaintBlocks;
import dev.curvegen.client.PatternStore;
import dev.curvegen.core.paint.Mix;
import dev.curvegen.core.paint.MixLayout;
import dev.curvegen.core.paint.Paint.Arrange;
import dev.curvegen.core.paint.Pattern;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

public class MixChooserScreen extends Screen {
    private static final int M = 8, ROW = 22, SWATCH = 18, TOP = 26, SEARCH = 26, HEADING = 0xFF8FB4E8;
    private final Screen parent;
    private final Consumer<Mix> onPick;

    private record Row(String text, boolean heading, Mix mix, Pattern pattern) {
        static Row of(Mix m) {
            return new Row(null, false, m, null);
        }
    }

    private final List<Row> all = new ArrayList<>(), rows = new ArrayList<>();
    private EditBox search;
    private String query = "";
    private int scroll;
    private Mix selected;
    private AbstractButton useButton;
    private long lastClick;

    public MixChooserScreen(Screen parent, Consumer<Mix> onPick) {
        super(Component.translatable("curvegen.paint.mix_title"));
        this.parent = parent;
        this.onPick = onPick;
        List<Mix> fromPatterns = new ArrayList<>();
        Map<Mix, Pattern> sources = new HashMap<>();
        List<Pattern> patterns = new ArrayList<>(MixSources.patterns.get());
        Pattern own = CurveGenClient.SETTINGS.paint.pattern;
        if (!patterns.contains(own)) patterns.addFirst(own);
        for (Pattern p : patterns) {
            Mix m = Mix.of(p);
            if (m != null && !fromPatterns.contains(m)) {
                fromPatterns.add(m);
                sources.put(m, p);
            }
        }
        List<Mix> palettes = MixSources.palettes.get();
        Mix current = CurveGenClient.SETTINGS.paint.mix;
        if (!fromPatterns.contains(current) && (palettes == null || !palettes.contains(current)))
            all.add(Row.of(current));
        all.add(new Row(tr("curvegen.paint.mix_patterns"), true, null, null));
        for (Mix m : fromPatterns) all.add(new Row(null, false, m, sources.get(m)));
        all.add(new Row(tr("curvegen.paint.mix_palettes"), true, null, null));
        if (palettes == null || palettes.isEmpty())
            all.add(new Row(
                    tr(palettes == null ? "curvegen.paint.mix_palettes_none" : "curvegen.paint.mix_palettes_empty"),
                    false,
                    null,
                    null));
        else for (Mix m : palettes) all.add(Row.of(m));
        selected = current;
        refilter();
    }

    private void refilter() {
        rows.clear();
        String q = query.strip().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) rows.addAll(all);
        else {
            Row heading = null;
            for (Row row : all) {
                if (row.heading) heading = row;
                else if (row.mix != null
                        && name(row.mix).toLowerCase(Locale.ROOT).contains(q)) {
                    if (heading != null) {
                        rows.add(heading);
                        heading = null;
                    }
                    rows.add(row);
                }
            }
            if (rows.isEmpty()) rows.add(new Row(tr("curvegen.paint.mix_no_match"), false, null, null));
        }
        if (selectedRow() < 0) {
            selected = null;
            for (Row row : rows)
                if (row.mix != null) {
                    selected = row.mix;
                    break;
                }
        }
        scroll = Math.max(0, Math.min(scroll, rows.size() - visible()));
        refreshUse();
    }

    static AbstractButton addButtons(
            Consumer<AbstractButton> add, Font font, int right, int y, Runnable use, Runnable cancel) {
        int cw = Math.max(60, font.width(tr("curvegen.screen.cancel")) + 20),
                uw = Math.max(60, font.width(tr("curvegen.screen.use")) + 20);
        AbstractButton useButton = new AccentButton(
                right - cw - 4 - uw, y, uw, Component.translatable("curvegen.screen.use"), AccentButton.PRIMARY, use);
        add.accept(useButton);
        add.accept(new AccentButton(
                right - cw, y, cw, Component.translatable("curvegen.screen.cancel"), AccentButton.SECONDARY, cancel));
        return useButton;
    }

    static boolean confirms(Screen screen, int key) {
        return (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER)
                && !(screen.getFocused() instanceof AbstractButton);
    }

    static String name(Mix m) {
        return PatternStore.shownName(m.name);
    }

    static void drawSwatch(GuiGraphics ctx, Mix m, int x, int y, int size) {
        ctx.fill(x - 1, y - 1, x + size + 1, y + size + 1, 0x40FFFFFF);
        int[] colour = new int[m.paletteSize()];
        for (int k = 0; k < colour.length; k++) colour[k] = PatternLibraryScreen.colour(m.cell(k)) | 0xFF000000;
        MixLayout scatter = new MixLayout(m, Arrange.SCATTER, MixLayout.MIN_PATCH, 0);
        for (int py = 0; py < size; py += 2)
            for (int px = 0; px < size; px += 2)
                ctx.fill(
                        x + px,
                        y + py,
                        x + Math.min(size, px + 2),
                        y + Math.min(size, py + 2),
                        colour[scatter.at(px, py, 0)]);
    }

    private static String tip(Mix m) {
        long total = 0;
        List<Integer> order = new ArrayList<>();
        for (int k = 0; k < m.paletteSize(); k++) {
            total += m.count(k);
            order.add(k);
        }
        order.sort((a, b) -> Integer.compare(m.count(b), m.count(a)));
        StringBuilder s = new StringBuilder(name(m));
        for (int k : order) {
            Pattern.Cell c = m.cell(k);
            Block b = c.block() == null ? null : PaintBlocks.block(c.block());
            String what = b != null
                    ? b.getName().getString()
                    : c.block() != null ? c.block() : String.format(java.util.Locale.ROOT, "#%06x", c.rgb());
            s.append('\n').append(tr("curvegen.paint.mix_share", what, Math.round(100.0 * m.count(k) / total)));
        }
        return s.toString();
    }

    private int listW() {
        return Math.min(320, width - 2 * M);
    }

    private int listX() {
        return (width - listW()) / 2;
    }

    private int visible() {
        return Math.max(1, Math.min(all.size(), (height - 32 - SEARCH - TOP) / ROW));
    }

    private int listTop() {
        return top() + SEARCH;
    }

    private int listBottom() {
        return listTop() + visible() * ROW;
    }

    private int top() {
        return Math.max(TOP, (height - visible() * ROW - SEARCH - 26 + 16) / 2);
    }

    @Override
    protected void init() {
        search = new EditBox(
                font, listX() - 2, top(), listW() + 4, 20, Component.translatable("curvegen.screen.search"));
        search.setHint(Component.translatable("curvegen.paint.mix_search").withColor(PatternLibraryScreen.MUTED));
        search.setValue(query);
        search.setResponder(v -> {
            query = v;
            scroll = 0;
            refilter();
        });
        addRenderableWidget(search);
        useButton = addButtons(
                this::addRenderableWidget, font, listX() + listW() + 2, listBottom() + 8, this::use, this::onClose);
        refreshUse();
        scroll = Math.max(0, Math.min(scroll, rows.size() - visible()));
        int row = selectedRow();
        if (row >= scroll + visible()) scroll = row - visible() + 1;
    }

    @Override
    protected void setInitialFocus() {
        setInitialFocus(search);
    }

    private int selectedRow() {
        for (int i = 0; i < rows.size(); i++)
            if (rows.get(i).mix != null && rows.get(i).mix.equals(selected)) return i;
        return -1;
    }

    private void refreshUse() {
        if (useButton == null) return;
        boolean inUse = selected != null && selected.equals(CurveGenClient.SETTINGS.paint.mix);
        useButton.active = selected != null;
        useButton.setTooltip(Tooltip.create(Component.translatable(
                selected == null
                        ? "curvegen.paint.mix_no_match"
                        : inUse ? "curvegen.paint.chooser_in_use" : "curvegen.paint.mix_use_tip")));
    }

    private void use() {
        if (!selected.equals(CurveGenClient.SETTINGS.paint.mix)) onPick.accept(selected);
        onClose();
    }

    private void select(int row) {
        selected = rows.get(row).mix;
        refreshUse();
        int top = row > 0 && rows.get(row - 1).heading ? row - 1 : row;
        if (top < scroll) scroll = top;
        else if (row >= scroll + visible()) scroll = row - visible() + 1;
    }

    private void step(int dir) {
        for (int i = selectedRow() + dir; i >= 0 && i < rows.size(); i += dir)
            if (rows.get(i).mix != null) {
                select(i);
                return;
            }
    }

    private int rowAt(double mx, double my) {
        if (mx < listX()
                || mx >= listX() + listW() - (rows.size() > visible() ? 6 : 0)
                || my < listTop()
                || my >= listBottom()) return -1;
        int i = scroll + (int) ((my - listTop()) / ROW);
        return i < rows.size() ? i : -1;
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        search.setSuggestion(query.isEmpty() && search.isFocused() ? " " + tr("curvegen.paint.mix_search") : null);
        super.render(ctx, mx, my, delta);
        ctx.drawString(font, title, listX() - 2, top() - 16, 0xFFFFFFFF);
        int x0 = listX(), edge = x0 + listW(), x1 = edge - (rows.size() > visible() ? 6 : 0), hover = rowAt(mx, my);
        ctx.fill(x0 - 1, listTop() - 1, edge + 1, listBottom() + 3, PatternLibraryScreen.PANEL);
        PatternLibraryScreen.frame(ctx, x0 - 2, listTop() - 2, edge + 2, listBottom() + 4, 0xFF5A6472);
        Mix current = CurveGenClient.SETTINGS.paint.mix;
        for (int i = scroll; i < rows.size() && i < scroll + visible(); i++) {
            Row row = rows.get(i);
            int y = listTop() + (i - scroll) * ROW;
            if (row.mix == null) {
                String t = TwoLines.clip(font, row.text, x1 - x0 - 10 - (row.heading ? 6 : SWATCH + 6));
                if (row.heading) {
                    ctx.drawString(font, t, x0 + 4, y + 9, HEADING, false);
                    ctx.fill(x0 + 4 + font.width(t) + 6, y + 13, x1 - 5, y + 14, 0x40FFFFFF);
                } else ctx.drawString(font, t, x0 + SWATCH + 10, y + 7, PatternLibraryScreen.MUTED, false);
                continue;
            }
            Mix m = row.mix;
            if (m.equals(selected)) ctx.fill(x0, y, x1, y + ROW, PatternLibraryScreen.SELECTED);
            else if (i == hover) ctx.fill(x0, y, x1, y + ROW, PatternLibraryScreen.HOVERED);
            if (m.equals(current)) ctx.fill(x0, y, x0 + 2, y + ROW, PatternLibraryScreen.IN_USE);
            if (row.pattern != null)
                PatternLibraryScreen.drawSwatch(ctx, row.pattern, x0 + 4, y + (ROW - SWATCH) / 2, SWATCH);
            else drawSwatch(ctx, m, x0 + 4, y + (ROW - SWATCH) / 2, SWATCH);
            String n = name(m),
                    count =
                            m.paletteSize() == 1
                                    ? tr("curvegen.paint.mix_count_one")
                                    : tr("curvegen.paint.mix_count", m.paletteSize());
            int sw = font.width(count), room = x1 - x0 - SWATCH - 14 - sw - 8;
            if (m.equals(current))
                room = PatternLibraryScreen.drawInUse(ctx, font, x0 + SWATCH + 10, x1 - 5 - sw - 8, y)
                        - (x0 + SWATCH + 10);
            n = TwoLines.clip(font, n, room);
            ctx.drawString(font, n, x0 + SWATCH + 10, y + 7, PatternLibraryScreen.TEXT, false);
            ctx.drawString(font, count, x1 - 5 - sw, y + 7, PatternLibraryScreen.MUTED, false);
        }
        if (rows.size() > visible()) {
            int h = visible() * ROW, bar = Math.max(8, h * visible() / rows.size());
            int by = listTop() + (h - bar) * scroll / (rows.size() - visible());
            ctx.fill(edge - 4, listTop(), edge - 1, listTop() + h, 0x40FFFFFF);
            ctx.fill(edge - 4, by, edge - 1, by + bar, 0xC0FFFFFF);
        }
        Row over = hover >= 0 ? rows.get(hover) : null;
        String tip = over == null || over.heading && font.width(over.text) <= x1 - x0 - 16
                ? null
                : over.mix == null
                        ? over.text
                        : over.mix.equals(current)
                                ? tr("curvegen.patterns.in_use") + '\n' + tip(over.mix)
                                : tip(over.mix);
        if (tip != null) setTooltipForNextRenderPass(font.split(Component.literal(tip), 220));
    }

    @Override
    public void renderBackground(GuiGraphics ctx, int mx, int my, float delta) {
        super.renderBackground(ctx, mx, my, delta);
        ctx.fill(0, 0, width, height, PatternLibraryScreen.DIM);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        int row = rowAt(mx, my);
        if (row < 0 || rows.get(row).mix == null || button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        boolean again = rows.get(row).mix.equals(selected);
        long now = Util.getMillis();
        boolean doubled = now - lastClick < 250;
        lastClick = now;
        select(row);
        setFocused(search);
        if (doubled && again) use();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scancode, int modifiers) {
        switch (key) {
            case InputConstants.KEY_UP -> {
                step(-1);
                return true;
            }
            case InputConstants.KEY_DOWN -> {
                step(1);
                return true;
            }
            default -> {}
        }
        if (confirms(this, key)) {
            if (useButton.active) use();
            return true;
        }
        return super.keyPressed(key, scancode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll = Math.max(0, Math.min(Math.max(0, rows.size() - visible()), scroll - (int) Math.signum(v)));
        return true;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return parent != null && parent.isPauseScreen();
    }
}
