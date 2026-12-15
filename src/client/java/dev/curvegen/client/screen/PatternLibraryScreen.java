package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import com.mojang.blaze3d.platform.InputConstants;
import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.ColorIndex;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.ImageFile;
import dev.curvegen.client.PaintBlocks;
import dev.curvegen.client.PatternStore;
import dev.curvegen.client.PatternStore.Saved;
import dev.curvegen.client.chroma.Chroma;
import dev.curvegen.client.edit.Capture;
import dev.curvegen.client.edit.Editor;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.paint.Paint;
import dev.curvegen.core.paint.Pattern;
import dev.curvegen.core.paint.PatternNames;
import dev.curvegen.core.paint.Patterns;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.block.Block;

public class PatternLibraryScreen extends Screen {
    private static final ShapeSettings S = CurveGenClient.SETTINGS;
    private static final int M = 8, ROW = 22, SWATCH = 18, ICON = 12, TOP = 50;
    static final int SELECTED = 0x603F7BE0, HOVERED = 0x20FFFFFF, IN_USE = 0xFF7FD38A;
    static final int TEXT = 0xFFE4E9EF, MUTED = 0xFF9AA5B3, ERROR = 0xFFFF6B7F, DIM = 0x80101317, PANEL = 0xD0101317;
    private final Screen parent;
    private final Consumer<Pattern> onPick;
    private final Supplier<Screen> reopen;

    private EditBox search;
    private String query = "";
    private List<Saved> shown = List.of();
    private Pattern unsaved, selected = S.paint.pattern;
    private int scroll;
    private final PaintPicture picture = new PaintPicture();
    private Button pinButton, renameButton, deleteButton;
    private AbstractButton useButton;
    private String dropProblem, dropProblemTip;

    public PatternLibraryScreen(Screen parent, Consumer<Pattern> onPick, Supplier<Screen> reopen) {
        super(Component.translatable("curvegen.paint.choose_title"));
        this.parent = parent; this.onPick = onPick; this.reopen = reopen;
    }

    private static String tip(Pattern p) {
        return p.sameCells(Patterns.TWO_LANE_ROAD) ? tr("curvegen.paint.two_lane_road_tip") : p.sameCells(Patterns.LATTICE) ? tr("curvegen.paint.lattice_tip") : null;
    }

    static int colour(Pattern.Cell c) {
        Block b = c.block() == null ? null : PaintBlocks.block(c.block());
        return b != null ? 0xFF000000 | ColorIndex.of(b) : c.rgb() >= 0 ? 0xFF000000 | c.rgb() : 0;
    }

    static void drawSwatch(GuiGraphicsExtractor ctx, Pattern p, int x, int y, int size) {
        ctx.fill(x - 1, y - 1, x + size + 1, y + size + 1, 0x40FFFFFF);
        ctx.fill(x, y, x + size, y + size, PreviewTexture.BG);
        int[] colour = new int[p.paletteSize()];
        for (int k = 0; k < colour.length; k++) colour[k] = colour(p.cell(k));
        int cell = size / Math.max(p.width, p.height);
        if (cell >= 1) {
            int ox = x + (size - p.width * cell) / 2, oy = y + (size - p.height * cell) / 2;
            for (int r = 0; r < p.height; r++)
                for (int c = 0; c < p.width; c++) {
                    int argb = colour[p.at(c, p.height - 1 - r)];
                    if (argb != 0) ctx.fill(ox + c * cell, oy + r * cell, ox + (c + 1) * cell, oy + (r + 1) * cell, argb);
                }
            return;
        }
        int n = Math.max(p.width, p.height), dw = size * p.width / n, dh = size * p.height / n;
        int ox = x + (size - dw) / 2, oy = y + (size - dh) / 2;
        for (int py = 0; py < dh; py++)
            for (int px = 0; px < dw; px++) {
                int argb = colour[p.at(px * p.width / dw, p.height - 1 - py * p.height / dh)];
                if (argb != 0) ctx.fill(ox + px, oy + py, ox + px + 1, oy + py + 1, argb);
            }
    }

    /** Draws a modal dialog's dimmed backdrop and frame over the parent screen. */
    static void drawDialog(GuiGraphicsExtractor ctx, Screen parent, int width, int height, int x, int y, int w, int h) {
        ctx.extractWithoutMouse(() -> {
            parent.extractBackground(ctx);
            parent.extractRenderState(ctx);
        });
        ctx.nextStratum();
        ctx.fill(0, 0, width, height, 0xA0000000);
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF5A6472);
        ctx.fill(x, y, x + w, y + h, 0xFF1F252C);
    }

    /**
     * Draws an "In use" tag that ends at {@code end} and returns where the row's name must end. Leaves the tag out
     * when it would squeeze the name below 40 pixels, since the green bar and the tooltip still mark the row.
     */
    static int drawInUse(GuiGraphicsExtractor ctx, Font font, int nameX, int end, int y) {
        String tag = tr("curvegen.patterns.in_use");
        int x = end - font.width(tag);
        if (x - 6 - nameX < 40) return end;
        ctx.text(font, tag, x, y + 7, IN_USE, false);
        return x - 6;
    }

    static void frame(GuiGraphicsExtractor ctx, int x0, int y0, int x1, int y1, int argb) {
        ctx.fill(x0, y0, x1, y0 + 1, argb);
        ctx.fill(x0, y1 - 1, x1, y1, argb);
        ctx.fill(x0, y0 + 1, x0 + 1, y1 - 1, argb);
        ctx.fill(x1 - 1, y0 + 1, x1, y1 - 1, argb);
    }

    private static void dashedFrame(GuiGraphicsExtractor ctx, int x0, int y0, int x1, int y1, int argb) {
        for (int x = x0; x < x1; x += 4) {
            ctx.fill(x, y0, Math.min(x + 2, x1), y0 + 1, argb);
            ctx.fill(x, y1 - 1, Math.min(x + 2, x1), y1, argb);
        }
        for (int y = y0; y < y1; y += 4) {
            ctx.fill(x0, y, x0 + 1, Math.min(y + 2, y1), argb);
            ctx.fill(x1 - 1, y, x1, Math.min(y + 2, y1), argb);
        }
    }

    private int listX() { return M; }
    private int listW() { return Math.max(150, Math.min(240, (int) (width * 0.42))); }
    private int barY() { return height - 26; }
    private int actionY() { return barY() - 26; }
    private int listBottom() { return TOP + visible() * ROW; }
    private int zoneBottom() { return actionY() - 8; }
    private int zoneTop() { return zoneBottom() - 30; }
    private int visible() { return Math.max(1, (zoneTop() - 4 - TOP) / ROW); }
    private int rows() { return shown.size() + (unsaved != null ? 1 : 0); }
    private int pvX0() { return listX() + listW() + 10; }

    @Override
    protected void init() {
        search = new EditBox(font, listX(), 26, listW(), 20, Component.translatable("curvegen.screen.search"));
        search.setHint(Component.translatable("curvegen.patterns.search").withColor(MUTED));
        search.setValue(query);
        search.setResponder(v -> { query = v; scroll = 0; refilter(); });
        addRenderableWidget(search);

        int by = barY();
        int cw = Math.max(60, font.width(tr("curvegen.screen.cancel")) + 20), uw = Math.max(60, font.width(tr("curvegen.screen.use")) + 20);
        addRenderableWidget(Button.builder(Component.translatable("curvegen.screen.cancel"), _ -> onClose()).bounds(width - M - cw, by, cw, 20).build());
        useButton = addRenderableWidget(new TintButton(width - M - cw - 4 - uw, by, uw, 20, Component.translatable("curvegen.screen.use"), false, this::use));
        int nw = Math.min(listW(), useButton.getX() - 8 - listX());
        Button capture = Button.builder(Component.translatable("curvegen.patterns.capture"), _ -> capture()).bounds(listX(), by, nw, 20).build();
        capture.setTooltip(Tooltip.create(Component.translatable("curvegen.patterns.capture_tip")));
        addRenderableWidget(capture);

        int ay = actionY(), aw = (listW() - 8) / 3;
        pinButton = addRenderableWidget(Button.builder(Component.translatable("curvegen.patterns.pin"), _ -> { Saved s = savedSelected(); if (s != null) { PatternStore.togglePin(s); refilter(); } })
                .bounds(listX(), ay, aw, 20).build());
        renameButton = addRenderableWidget(Button.builder(Component.translatable("curvegen.screen.rename"), _ -> { Saved s = savedSelected(); if (s != null) rename(s); })
                .bounds(listX() + aw + 4, ay, aw, 20).build());
        deleteButton = addRenderableWidget(Button.builder(Component.translatable("curvegen.screen.delete"), _ -> { Saved s = savedSelected(); if (s != null) delete(s); })
                .bounds(listX() + listW() - aw, ay, aw, 20).build());
        refilter();
        int row = selectedRow();
        if (row >= scroll + visible()) scroll = row - visible() + 1;
    }

    /** Focuses the field even when the screen opened from the keyboard, where vanilla would move focus to the next widget. */
    @Override
    protected void setInitialFocus() { setInitialFocus(search); }

    private void refilter() {
        Pattern current = S.paint.pattern;
        List<Saved> all = PatternStore.list();
        unsaved = all.stream().anyMatch(s -> s.pattern.sameCells(current)) || !PatternNames.matches(PatternStore.shownName(current), query) ? null : current;
        shown = all.stream().filter(s -> PatternNames.matches(s.name(), query)).toList();
        if (selectedRow() < 0) {
            Pattern match = null;
            for (int i = 0; i < rows() && selected != null && match == null; i++) if (patternAt(i).sameCells(selected)) match = patternAt(i);
            selected = match != null ? match : rows() > 0 ? patternAt(0) : null;
        }
        scroll = Math.max(0, Math.min(scroll, rows() - visible()));
        refreshActions();
    }

    private void refreshActions() {
        if (useButton == null) return;
        Saved s = savedSelected();
        boolean inUse = selected != null && inUse(selected);
        useButton.active = selected != null && !inUse;
        useButton.setTooltip(Tooltip.create(Component.translatable(selected == null ? "curvegen.patterns.select_first" : inUse ? "curvegen.paint.chooser_in_use" : "curvegen.patterns.use_tip")));
        pinButton.setMessage(Component.translatable(s != null && s.pinned ? "curvegen.screen.unpin" : "curvegen.patterns.pin"));
        Tooltip why = Tooltip.create(Component.translatable(selected == null ? "curvegen.patterns.select_first" : "curvegen.patterns.unsaved_actions"));
        for (Button b : List.of(pinButton, renameButton, deleteButton)) { b.active = s != null; b.setTooltip(s != null ? null : why); }
        if (s != null) pinButton.setTooltip(Tooltip.create(Component.translatable(s.pinned ? "curvegen.patterns.unpin_tip" : "curvegen.patterns.pin_tip")));
    }

    private Pattern patternAt(int row) { return unsaved != null ? row == 0 ? unsaved : shown.get(row - 1).pattern : shown.get(row).pattern; }

    private Saved savedAt(int row) { return unsaved != null ? row == 0 ? null : shown.get(row - 1) : shown.get(row); }

    private int selectedRow() {
        if (selected == null) return -1;
        for (int i = 0; i < rows(); i++) if (patternAt(i) == selected) return i;
        return -1;
    }

    private Saved savedSelected() { int i = selectedRow(); return i < 0 ? null : savedAt(i); }

    private void select(int row) {
        selected = patternAt(row);
        if (row < scroll) scroll = row;
        else if (row >= scroll + visible()) scroll = row - visible() + 1;
        refreshActions();
    }

    private void use() {
        if (selected == null) return;
        onPick.accept(selected);
        minecraft.gui.setScreen(parent);
    }

    private int rowAt(double mx, double my) {
        if (mx < listX() || mx >= rowRight() || my < TOP || my >= listBottom()) return -1;
        int i = scroll + (int) ((my - TOP) / ROW);
        return i < rows() ? i : -1;
    }

    /** The rows' right edge, leaving room for the scrollbar inside the panel when the list scrolls. */
    private int rowRight() { return listX() + listW() - (rows() > visible() ? 6 : 0); }
    private int iconX(int k) { return rowRight() - 4 - (3 - k) * (ICON + 2); }

    private int iconAt(int row, double mx, double my) {
        if (row < 0 || savedAt(row) == null) return -1;
        int y = TOP + (row - scroll) * ROW + (ROW - ICON) / 2;
        for (int k = 0; k < 3; k++) {
            int x = iconX(k);
            if (mx >= x && mx < x + ICON && my >= y && my < y + ICON) return k;
        }
        return -1;
    }

    private static ShapeSettings with(Pattern p) {
        ShapeSettings s = S.copy();
        use(s, p);
        return s;
    }

    private static String dims(Pattern p) { return p.width + "×" + p.height; }

    /** How many different blocks the pattern places, counted as the mix chooser counts them. */
    private static String blocks(Pattern p) {
        int n = 0;
        for (int k = 0; k < p.paletteSize(); k++) if (!p.cell(k).empty() && p.count(k) > 0) n++;
        return n == 1 ? tr("curvegen.paint.mix_count_one") : tr("curvegen.paint.mix_count", n);
    }

    /** Whether painting already uses this pattern. With paint off, using the current pattern turns paint on. */
    static boolean inUse(Pattern p) {
        return S.paint.source == Paint.Source.PATTERN && p.sameCells(S.paint.pattern);
    }

    static void use(ShapeSettings s, Pattern p) {
        s.paint.pattern = p;
        s.paint.source = Paint.Source.PATTERN;
        s.fullConnects = BlockChoices.fullConnects(s);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx) {
        super.extractBackground(ctx);
        ctx.fill(0, 0, width, height, DIM);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        int mx = ctx.mouseX(), my = ctx.mouseY();
        int hover = rowAt(mx, my);
        Pattern target = hover >= 0 ? patternAt(hover) : selected != null ? selected : S.paint.pattern;
        picture.poll(with(target));
        // The hint hides while the box has focus, so show it as a suggestion until the player types. The space clears the cursor.
        search.setSuggestion(query.isEmpty() && search.isFocused() ? " " + tr("curvegen.patterns.search") : null);
        super.extractRenderState(ctx);
        ctx.text(font, title, listX(), 10, 0xFFFFFFFF);

        int x0 = listX(), x1 = rowRight(), edge = x0 + listW();
        ctx.fill(x0, TOP - 1, edge, actionY() - 4, PANEL);
        if (rows() == 0) ctx.textWithWordWrap(font, Component.translatable(query.isBlank() ? "curvegen.patterns.none" : "curvegen.patterns.no_match"),
                x0 + 6, TOP + 6, listW() - 12, MUTED, false);
        String tip = null;
        for (int i = scroll; i < rows() && i < scroll + visible(); i++) {
            Pattern p = patternAt(i);
            Saved saved = savedAt(i);
            int y = TOP + (i - scroll) * ROW;
            boolean hov = i == hover, icons = hov && saved != null, inUse = inUse(p);
            if (p == selected) ctx.fill(x0, y, x1, y + ROW, SELECTED);
            else if (hov) ctx.fill(x0, y, x1, y + ROW, HOVERED);
            if (inUse) ctx.fill(x0, y, x0 + 2, y + ROW, IN_USE);
            drawSwatch(ctx, p, x0 + 4, y + (ROW - SWATCH) / 2, SWATCH);
            String n = saved != null ? saved.name() : tr("curvegen.patterns.unsaved", PatternStore.shownName(p));
            String size = dims(p);
            boolean pinned = saved != null && saved.pinned;
            int sizeX = x1 - 5 - font.width(size), pinX = sizeX - 4 - ICON;
            int nameX = x0 + SWATCH + 10, right = icons ? iconX(0) - 4 : (pinned ? pinX : sizeX) - 6;
            if (inUse && !icons) right = drawInUse(ctx, font, nameX, right, y);
            String whole = null;
            if (font.width(n) > right - nameX) { whole = n; n = font.plainSubstrByWidth(n, right - nameX - font.width("…")) + "…"; }
            ctx.text(font, n, nameX, y + 7, TEXT, false);
            int iy = y + (ROW - ICON) / 2;
            if (icons) {
                int over = iconAt(i, mx, my);
                for (int k = 0; k < 3; k++) {
                    int ix = iconX(k);
                    boolean on = over == k;
                    if (on) ctx.fill(ix, iy, ix + ICON, iy + ICON, k == 2 ? 0x50FF3355 : 0x30FFFFFF);
                    int c = k == 2 && on ? 0xFFFF5566 : k == 0 && saved.pinned ? 0xFFFFC04D : on ? 0xFFFFFFFF : 0xFFB8C0CA;
                    PresetsScreen.drawArt(ctx, k == 0 ? PresetsScreen.PIN : k == 1 ? PresetsScreen.PENCIL : PresetsScreen.TRASH, ix, iy, c);
                    if (on) tip = k == 0 ? tr(saved.pinned ? "curvegen.screen.unpin" : "curvegen.screen.pin_to_the_top")
                            : tr(k == 1 ? "curvegen.screen.rename" : "curvegen.screen.delete");
                }
            } else {
                if (pinned) PresetsScreen.drawArt(ctx, PresetsScreen.PIN, pinX, iy, 0xFFFFC04D);
                ctx.text(font, size, sizeX, y + 7, MUTED, false);
            }
            if (hov && tip == null) {
                tip = saved == null ? tr("curvegen.patterns.unsaved_tip") : tip(p);
                if (inUse) tip = tip == null ? tr("curvegen.patterns.in_use") : tr("curvegen.patterns.in_use") + '\n' + '\n' + tip;
                if (whole != null) tip = tip == null ? whole : whole + '\n' + '\n' + tip;
            }
        }
        if (rows() > visible()) {
            int h = visible() * ROW, bar = Math.max(8, h * visible() / rows());
            int by = TOP + (h - bar) * scroll / (rows() - visible());
            ctx.fill(edge - 4, TOP, edge - 1, TOP + h, 0x40FFFFFF);
            ctx.fill(edge - 4, by, edge - 1, by + bar, 0xC0FFFFFF);
        }

        int px0 = pvX0(), py0 = 26, px1 = width - M, py1 = actionY() + 20, infoH = 20;
        picture.draw(ctx, font, S.is3d(), px0, py0, px1, py1 - infoH);
        ctx.fill(px0, py1 - infoH, px1, py1, 0xB0000000);
        String name = PatternStore.shownName(target), size = dims(target) + "  ·  " + blocks(target);
        int room = px1 - px0 - 12 - font.width(size) - 8;
        String shownName = font.width(name) > room ? font.plainSubstrByWidth(name, Math.max(0, room - font.width("…"))) + "…" : name;
        ctx.text(font, shownName, px0 + 6, py1 - infoH + 6, 0xFFFFFFFF, false);
        ctx.text(font, size, px0 + 6 + font.width(shownName) + 8, py1 - infoH + 6, MUTED, false);
        if (tip == null && !shownName.equals(name) && mx >= px0 && mx < px1 && my >= py1 - infoH && my < py1) tip = name;

        int hx0 = x0 + 4, hx1 = x1 - 4, hy = zoneTop(), hy1 = zoneBottom();
        {
            boolean can = Chroma.available();
            String hint = dropProblem != null ? dropProblem : tr(can ? "curvegen.patterns.drop_hint" : "curvegen.patterns.drop_needs");
            TwoLines two = TwoLines.of(font, hint, hx1 - hx0 - 12);
            List<String> lines = two.lines();
            ctx.fill(hx0, hy, hx1, hy1, 0x60000000);
            if (can && dropProblem == null) dashedFrame(ctx, hx0, hy, hx1, hy1, 0x70FFFFFF);
            else frame(ctx, hx0, hy, hx1, hy1, dropProblem != null ? 0x90FF6B7F : 0x30FFFFFF);
            int colour = dropProblem != null ? ERROR : MUTED, ty = hy + (hy1 - hy - 10 * lines.size()) / 2 + 1;
            for (int k = 0; k < lines.size(); k++)
                ctx.text(font, lines.get(k), (hx0 + hx1 - font.width(lines.get(k))) / 2, ty + 10 * k, colour, false);
            if (mx >= hx0 && mx < hx1 && my >= hy && my < hy1) {
                // Without Chroma Studio a drop is refused, so don't invite one.
                tip = dropProblem != null ? dropProblemTip : can ? tr("curvegen.patterns.drop_hint_tip") : null;
                if (two.cut() && dropProblem == null) tip = tip == null ? hint : hint + '\n' + '\n' + tip;
            }
        }
        if (tip != null) ctx.setTooltipForNextFrame(font.split(Component.literal(tip), 200), mx, my);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (super.mouseClicked(event, doubled)) return true;
        int row = rowAt(event.x(), event.y());
        if (row < 0 || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        Saved saved = savedAt(row);
        switch (iconAt(row, event.x(), event.y())) {
            case 0 -> { PatternStore.togglePin(saved); refilter(); return true; }
            case 1 -> { rename(saved); return true; }
            case 2 -> { delete(saved); return true; }
            default -> { }
        }
        boolean again = patternAt(row) == selected;
        select(row);
        // Return focus to the search box, so Enter uses the row instead of pressing a button clicked earlier.
        setFocused(search);
        if (doubled && again) { if (useButton.active) use(); else onClose(); }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int row = selectedRow();
        switch (event.key()) {
            case InputConstants.KEY_UP -> { if (rows() > 0) select(Math.max(0, row - 1)); return true; }
            case InputConstants.KEY_DOWN -> { if (rows() > 0) select(Math.min(rows() - 1, row + 1)); return true; }
            default -> { }
        }
        if (MixChooserScreen.confirms(this, event)) { if (useButton.active) use(); else if (selected != null) onClose(); return true; }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (mx < pvX0()) {
            scroll = Math.max(0, Math.min(Math.max(0, rows() - visible()), scroll - (int) Math.signum(v)));
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        if (!Chroma.available()) { problem("curvegen.patterns.drop_needs", null); return; }
        if (files.size() != 1) { problem("curvegen.patterns.drop_one", null); return; }
        String file = files.getFirst().getFileName().toString();
        ImageFile.Result read = ImageFile.read(files.getFirst());
        if (read.image() == null) {
            problem(read.problem() == ImageFile.Problem.TOO_LARGE ? "curvegen.patterns.drop_too_large" : "curvegen.patterns.drop_unreadable", file);
            return;
        }
        problem(null, null);
        String name = PatternStore.unique(defaultName(file));
        minecraft.gui.setScreen(new ImagePatternScreen(this, read.image(), name, p -> {
            if (p == null) { problem("curvegen.patterns.drop_clear", file); return; }
            onPick.accept(p);
            minecraft.gui.setScreen(parent);
        }));
    }

    /** A pattern name from a file name: its stem with dashes and underscores as spaces and a capital first letter. */
    private static String defaultName(String file) {
        int dot = file.lastIndexOf('.');
        String stem = (dot > 0 ? file.substring(0, dot) : file).replace('_', ' ').replace('-', ' ').replaceAll("\\s+", " ").trim();
        return stem.isEmpty() ? tr("curvegen.image.default_name") : Character.toUpperCase(stem.charAt(0)) + stem.substring(1);
    }

    private void problem(String key, String file) {
        String shortFile = file;
        if (file != null && font.width(file) > 80) {
            String end = font.plainSubstrByWidth(file, 30, true);
            shortFile = font.plainSubstrByWidth(file, 80 - 30 - font.width("…")) + "…" + end;
        }
        dropProblem = key == null ? null : file == null ? tr(key) : tr(key, shortFile);
        dropProblemTip = key == null ? null : file == null ? tr(key) : tr(key, file);
    }

    private void rename(Saved s) {
        selected = s.pattern;
        refreshActions();
        minecraft.gui.setScreen(new NameDialogScreen(this, tr("curvegen.patterns.rename_title"), s.name(), name -> {
            if (name.isBlank()) return new NameDialogScreen.Check(false, tr("curvegen.screen.rename"), tr("curvegen.capture.type_a_name"));
            Saved other = PatternStore.find(name);
            if (other != null && other != s) return new NameDialogScreen.Check(false, tr("curvegen.screen.rename"), tr("curvegen.patterns.name_used"));
            return new NameDialogScreen.Check(true, tr("curvegen.screen.rename"), null);
        }, name -> {
            PatternStore.rename(s, name);
            selected = s.pattern;
            refilter();
        }).requireChange());
    }

    private void delete(Saved s) {
        selected = s.pattern;
        refreshActions();
        minecraft.gui.setScreen(new DeleteDialog(this, s));
    }

    private void capture() {
        Supplier<Screen> then = reopen;
        minecraft.gui.setScreen(null);
        Capture.start(p -> {
            choose(p);
            if (then != null) minecraft.gui.setScreen(then.get());
        });
    }

    public static void choose(Pattern p) {
        Editor.edit(null, () -> use(S, p));
    }

    @Override
    public void removed() {
        picture.close();
        super.removed();
    }

    @Override
    public void onClose() { minecraft.gui.setScreen(parent); }

    @Override
    public boolean isPauseScreen() { return parent != null && parent.isPauseScreen(); }

    /** A vanilla button tinted to mark a screen's main action blue or an action that can't be undone red. */
    static final class TintButton extends AbstractButton {
        private final Runnable action;
        private final boolean danger;

        TintButton(int x, int y, int w, int h, Component label, boolean danger, Runnable action) {
            super(x, y, w, h, label);
            this.danger = danger;
            this.action = action;
        }

        @Override public void onPress(InputWithModifiers input) { action.run(); }

        @Override
        protected void extractContents(GuiGraphicsExtractor ctx) {
            int x = getX(), y = getY();
            extractDefaultSprite(ctx);
            // Tint inside the vanilla frame so the bevel and focus outline still show. A disabled button keeps the vanilla look.
            boolean lit = isHovered() || isFocused();
            if (active) ctx.fill(x + 1, y + 1, x + width - 1, y + height - 1,
                    danger ? (lit ? 0xB0D03A48 : 0xB0A82A37) : (lit ? 0xA05A93F0 : 0x803F7BE0));
            Font font = Minecraft.getInstance().font;
            ctx.text(font, getMessage(), x + (width - font.width(getMessage())) / 2, y + (height - 8) / 2, active ? 0xFFFFFFFF : 0xFFA0A0A0);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput builder) { defaultButtonNarrationText(builder); }
    }

    /** Asks before deleting a saved pattern, over the dimmed library. */
    private static final class DeleteDialog extends Screen {
        private static final int W = 240;
        private final PatternLibraryScreen parent;
        private final Saved saved;
        private List<FormattedCharSequence> lines = List.of();
        private Button cancel;

        DeleteDialog(PatternLibraryScreen parent, Saved saved) {
            super(Component.translatable("curvegen.patterns.delete_title"));
            this.parent = parent; this.saved = saved;
        }

        private int h() { return 58 + lines.size() * 10 + 34; }
        private int x0() { return (width - W) / 2; }
        private int y0() { return (height - h()) / 2; }

        @Override
        protected void init() {
            boolean inUse = inUse(saved.pattern);
            lines = font.split(Component.translatable(inUse ? "curvegen.patterns.delete_body_in_use" : "curvegen.patterns.delete_body"), W - 20);
            int x = x0() + 10, by = y0() + h() - 28, bw = (W - 30) / 2;
            addRenderableWidget(new TintButton(x, by, bw, 20, Component.translatable("curvegen.screen.delete"), true, () -> {
                PatternStore.delete(saved);
                if (parent.selected == saved.pattern) parent.selected = null;
                minecraft.gui.setScreen(parent);
                parent.refilter();
            }));
            cancel = addRenderableWidget(Button.builder(Component.translatable("curvegen.screen.cancel"), _ -> onClose()).bounds(x + bw + 10, by, bw, 20).build());
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor ctx) {
            int x = x0(), y = y0();
            drawDialog(ctx, parent, width, height, x, y, W, h());
            ctx.text(font, title, x + 10, y + 9, 0xFFFFFFFF);
            drawSwatch(ctx, saved.pattern, x + 10, y + 24, SWATCH);
            String n = saved.name(), dims = dims(saved.pattern);
            int nx = x + 18 + SWATCH, room = x + W - 10 - font.width(dims) - 8 - nx;
            boolean cut = font.width(n) > room;
            if (cut) n = font.plainSubstrByWidth(n, room - font.width("…")) + "…";
            ctx.text(font, n, nx, y + 29, TEXT, false);
            ctx.text(font, dims, x + W - 10 - font.width(dims), y + 29, MUTED, false);
            int mx = ctx.mouseX(), my = ctx.mouseY();
            if (cut && mx >= nx && mx < nx + room && my >= y + 24 && my < y + 24 + SWATCH)
                ctx.setTooltipForNextFrame(font.split(Component.literal(saved.name()), 220), mx, my);
            int ly = y + 52;
            for (FormattedCharSequence line : lines) { ctx.text(font, line, x + 10, ly, MUTED, false); ly += 10; }
            for (var child : children()) if (child instanceof Renderable r) r.extractRenderState(ctx);
        }

        /** Starts on Cancel, so a stray Enter keeps the pattern. */
        @Override
        protected void setInitialFocus() { setInitialFocus(cancel); }

        /** Narrates which pattern goes and the warning, as the vanilla confirmation did. */
        @Override
        public Component getNarrationMessage() {
            boolean inUse = inUse(saved.pattern);
            return CommonComponents.joinForNarration(title, Component.literal(saved.name() + ", " + dims(saved.pattern)),
                    Component.translatable(inUse ? "curvegen.patterns.delete_body_in_use" : "curvegen.patterns.delete_body"));
        }

        @Override
        public void extractBackground(GuiGraphicsExtractor ctx) { }

        @Override
        public void onClose() { minecraft.gui.setScreen(parent); }

        @Override
        public boolean isPauseScreen() { return parent.isPauseScreen(); }
    }
}
