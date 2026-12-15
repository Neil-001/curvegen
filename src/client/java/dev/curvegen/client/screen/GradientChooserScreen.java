package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import dev.curvegen.client.ColorIndex;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.PaintBlocks;
import dev.curvegen.client.chroma.Chroma;
import dev.curvegen.core.paint.Gradient;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

public class GradientChooserScreen extends Screen {
    private static final int M = 8, ROW = 22, SWATCH_W = 48, SWATCH_H = 16, TOP = 26;
    private final Screen parent;
    private final Consumer<Gradient> onPick;
    private final List<Gradient> rows = new ArrayList<>();
    private final String empty;
    private int scroll;
    private Gradient selected;
    private AbstractButton useButton;

    public GradientChooserScreen(Screen parent, Consumer<Gradient> onPick) {
        super(Component.translatable("curvegen.paint.gradient_title"));
        this.parent = parent; this.onPick = onPick;
        List<Gradient> saved = Chroma.gradients();
        Gradient current = CurveGenClient.SETTINGS.paint.gradient;
        if (current != null && !saved.contains(current)) rows.add(current);
        rows.addAll(saved);
        empty = rows.isEmpty() ? tr("curvegen.paint.gradient_none") : null;
        selected = rows.contains(current) ? current : rows.isEmpty() ? null : rows.getFirst();
    }

    private static int colour(Gradient g, int step) {
        String id = g.cell(step).block();
        Block b = id == null ? null : PaintBlocks.block(id);
        return 0xFF000000 | (b != null ? ColorIndex.of(b) : g.cell(step).rgb());
    }

    static void drawSwatch(GuiGraphicsExtractor ctx, Gradient g, int x, int y, int w, int h) {
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0x40FFFFFF);
        int n = g.paletteSize();
        for (int k = 0; k < n; k++) ctx.fill(x + k * w / n, y, x + (k + 1) * w / n, y + h, colour(g, k));
    }

    private static String tip(Gradient g) {
        StringBuilder s = new StringBuilder(g.name).append('\n').append(tr("curvegen.paint.gradient_steps", g.paletteSize()));
        boolean any = false;
        for (int k = 0; k < g.paletteSize(); k++) {
            String id = g.cell(k).block();
            Block b = PaintBlocks.block(id);
            s.append('\n').append(b != null ? b.getName().getString() : id);
            if (g.steps().get(k).byHand()) s.append(' ').append(tr("curvegen.paint.gradient_by_hand"));
            if (!PaintBlocks.placeable(id)) { s.append(' ').append(tr("curvegen.paint.gradient_unplaceable")); any = true; }
        }
        if (any) s.append('\n').append('\n').append(tr("curvegen.paint.gradient_unplaceable_tip"));
        return s.toString();
    }

    private int listW() { return Math.min(320, width - 2 * M); }
    private int listX() { return (width - listW()) / 2; }
    private int visible() { return Math.max(1, Math.min(Math.max(rows.size(), 2), (height - 32 - TOP) / ROW)); }
    private int listBottom() { return top() + visible() * ROW; }
    /** Centres a short list, its title and its buttons. */
    private int top() { return Math.max(TOP, (height - visible() * ROW - 26 + 16) / 2); }

    @Override
    protected void init() {
        useButton = MixChooserScreen.addButtons(this::addRenderableWidget, font, listX() + listW() + 2, listBottom() + 8, this::use, this::onClose);
        refreshUse();
        scroll = Math.max(0, Math.min(scroll, rows.size() - visible()));
        int row = selected == null ? -1 : rows.indexOf(selected);
        if (row >= scroll + visible()) scroll = row - visible() + 1;
    }

    /**
     * Focuses nothing, so Enter uses the selected row. When the screen opens from the keyboard, vanilla would focus
     * the first active button, which is Cancel while the selection is already in use.
     */
    @Override
    protected void setInitialFocus() { }

    private void refreshUse() {
        boolean inUse = selected != null && selected.equals(CurveGenClient.SETTINGS.paint.gradient);
        useButton.active = selected != null;
        useButton.setTooltip(Tooltip.create(Component.translatable(selected == null ? "curvegen.paint.gradient_none"
                : inUse ? "curvegen.paint.chooser_in_use" : "curvegen.paint.gradient_use_tip")));
    }

    private void use() {
        if (selected == null) return;
        // Using the gradient already in use keeps it as it is.
        if (!selected.equals(CurveGenClient.SETTINGS.paint.gradient)) onPick.accept(selected);
        onClose();
    }

    private void select(int row) {
        selected = rows.get(row);
        refreshUse();
        if (row < scroll) scroll = row;
        else if (row >= scroll + visible()) scroll = row - visible() + 1;
    }

    private int rowAt(double mx, double my) {
        if (mx < listX() || mx >= listX() + listW() - (rows.size() > visible() ? 6 : 0) || my < top() || my >= listBottom()) return -1;
        int i = scroll + (int) ((my - top()) / ROW);
        return i < rows.size() ? i : -1;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        int mx = ctx.mouseX(), my = ctx.mouseY();
        super.extractRenderState(ctx);
        ctx.text(font, title, listX() - 2, top() - 16, 0xFFFFFFFF);
        int x0 = listX(), edge = x0 + listW(), x1 = edge - (rows.size() > visible() ? 6 : 0), hover = rowAt(mx, my);
        ctx.fill(x0 - 1, top() - 1, edge + 1, listBottom() + 3, PatternLibraryScreen.PANEL);
        PatternLibraryScreen.frame(ctx, x0 - 2, top() - 2, edge + 2, listBottom() + 4, 0xFF5A6472);
        if (empty != null) {
            int ly = top() + 7;
            for (var line : font.split(Component.literal(empty), listW() - 8)) { ctx.text(font, line, x0 + 4, ly, 0xFF9AA5B3, false); ly += 10; }
        }
        Gradient current = CurveGenClient.SETTINGS.paint.gradient;
        for (int i = scroll; i < rows.size() && i < scroll + visible(); i++) {
            Gradient g = rows.get(i);
            int y = top() + (i - scroll) * ROW;
            if (g.equals(selected)) ctx.fill(x0, y, x1, y + ROW, PatternLibraryScreen.SELECTED);
            else if (i == hover) ctx.fill(x0, y, x1, y + ROW, PatternLibraryScreen.HOVERED);
            if (g.equals(current)) ctx.fill(x0, y, x0 + 2, y + ROW, PatternLibraryScreen.IN_USE);
            drawSwatch(ctx, g, x0 + 4, y + (ROW - SWATCH_H) / 2, SWATCH_W, SWATCH_H);
            String n = g.name, count = tr("curvegen.paint.gradient_steps", g.paletteSize());
            int sw = font.width(count), room = x1 - x0 - SWATCH_W - 14 - sw - 8;
            if (g.equals(current)) room = PatternLibraryScreen.drawInUse(ctx, font, x0 + SWATCH_W + 10, x1 - 5 - sw - 8, y) - (x0 + SWATCH_W + 10);
            if (font.width(n) > room) n = font.plainSubstrByWidth(n, room - font.width("…")) + "…";
            ctx.text(font, n, x0 + SWATCH_W + 10, y + 7, PatternLibraryScreen.TEXT, false);
            ctx.text(font, count, x1 - 5 - sw, y + 7, PatternLibraryScreen.MUTED, false);
        }
        if (rows.size() > visible()) {
            int h = visible() * ROW, bar = Math.max(8, h * visible() / rows.size());
            int by = top() + (h - bar) * scroll / (rows.size() - visible());
            ctx.fill(edge - 4, top(), edge - 1, top() + h, 0x40FFFFFF);
            ctx.fill(edge - 4, by, edge - 1, by + bar, 0xC0FFFFFF);
        }
        if (hover >= 0) {
            Gradient g = rows.get(hover);
            String tip = g.equals(current) ? tr("curvegen.patterns.in_use") + '\n' + tip(g) : tip(g);
            ctx.setTooltipForNextFrame(font.split(Component.literal(tip), 220), mx, my);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx) {
        super.extractBackground(ctx);
        ctx.fill(0, 0, width, height, PatternLibraryScreen.DIM);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (super.mouseClicked(event, doubled)) return true;
        int row = rowAt(event.x(), event.y());
        if (row < 0 || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        boolean again = rows.get(row).equals(selected);
        select(row);
        // Clear focus, so Enter uses the row instead of pressing a button clicked earlier.
        setFocused(null);
        if (doubled && again) { if (useButton.active) use(); else onClose(); }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int row = selected == null ? -1 : rows.indexOf(selected);
        switch (event.key()) {
            case InputConstants.KEY_UP -> { if (!rows.isEmpty()) select(Math.max(0, row - 1)); return true; }
            case InputConstants.KEY_DOWN -> { if (!rows.isEmpty()) select(Math.min(rows.size() - 1, row + 1)); return true; }
            default -> { }
        }
        if (MixChooserScreen.confirms(this, event)) { if (useButton.active) use(); else if (selected != null) onClose(); return true; }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll = Math.max(0, Math.min(Math.max(0, rows.size() - visible()), scroll - (int) Math.signum(v)));
        return true;
    }

    @Override
    public void onClose() { minecraft.gui.setScreen(parent); }

    @Override
    public boolean isPauseScreen() { return parent != null && parent.isPauseScreen(); }
}
