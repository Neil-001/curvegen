package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.ColorIndex;
import dev.curvegen.core.Pieces.Family;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

public class BlockPickerScreen extends ControlScreen {
    private enum Sort { NAME, COLOUR }

    private final Screen parent;
    private final Family family;
    private final Consumer<Block> onPick;
    private final List<Block> all;
    private List<Block> shown = new ArrayList<>();
    private String query = "";
    private static Sort sort = Sort.NAME;
    private int scroll;
    /** Index in {@link #shown} of the tile the arrow keys move, or -1 while the search box has the keys. */
    private int cursor = -1;
    private EditBox search;
    private Button cancel;
    /** Whether the player has moved the grid; until then each layout centres it on the current block. */
    private boolean moved;

    static final int BORDER = 0xFF5A6472, PANEL = 0xFF1F252C, TEXT = 0xFFFFFFFF, SECONDARY = 0xFFC8CED6, DIM = 0xFF9AA5B3,
            CURRENT = 0xFFFFB84D, TILE = 0xFF414A56, TILE_HOVER = 0xFF5C6878, TILE_EDGE = 0xFF4C5664, PRIMARY = 0xFF8FD694;
    private static final int CELL = 22, MARGIN = 6, PAD = 8, HEADER = 50, FOOTER = 30, MIN_W = 360, BAR = 6, MAX_COLS = 22;

    public BlockPickerScreen(Screen parent, Family family, Consumer<Block> onPick) {
        super(Component.translatable("curvegen.screen.choose_s", BlockChoices.familyName(family)));
        this.parent = parent; this.family = family; this.onPick = onPick;
        this.all = BlockChoices.candidates(family);
    }

    private int reference() {
        return BlockChoices.pickedColor >= 0 ? BlockChoices.pickedColor : ColorIndex.of(BlockChoices.CHOICE.get(family));
    }

    private int panelX() { return (width - panelW()) / 2; }
    /** The panel wraps the grid exactly, with room for the scroll bar only when the whole family cannot fit. */
    private int panelW() { return cols() * CELL - 2 + 2 * PAD + (scrolls() ? BAR : 0); }
    private int fitRows() { return Math.max(1, (height - 2 * MARGIN - HEADER - FOOTER) / CELL); }
    private boolean scrolls() { return (all.size() + columns(false) - 1) / columns(false) > fitRows(); }
    private int cols() { return columns(scrolls()); }
    /**
     * Small families get a narrower panel, about four times wider than tall, so their tiles are not strung out in a line.
     * Large ones stop at {@link #MAX_COLS} so a wide screen does not spread the grid edge to edge.
     */
    private int columns(boolean bar) {
        int want = Math.min(MAX_COLS, Math.max((int) Math.ceil(Math.sqrt(all.size() * 4.0)), (MIN_W - 2 * PAD + 2) / CELL));
        return Math.max(1, Math.min(want, (width - 2 * MARGIN - 2 * PAD + 2 - (bar ? BAR : 0)) / CELL));
    }
    private int maxRows() { return Math.min(fitRows(), Math.max(2, (all.size() + cols() - 1) / cols())); }
    /** A search shrinks the grid to its results; the panel keeps its top edge, so the search box stays put while typing. */
    private int rows() { return query.isBlank() ? maxRows() : Math.min(maxRows(), Math.max(2, (shown.size() + cols() - 1) / cols())); }
    private int panelH() { return HEADER + rows() * CELL + FOOTER; }
    private int panelY() { return (height - HEADER - maxRows() * CELL - FOOTER) / 2; }
    private int gridX() { return panelX() + PAD; }
    private int gridY() { return panelY() + HEADER; }
    private int footerY() { return panelY() + panelH() - FOOTER + 5; }
    private int maxScroll() { return Math.max(0, (shown.size() + cols() - 1) / cols() - rows()); }

    @Override
    protected void init() {
        int x = panelX() + PAD, y = panelY() + 22, right = panelX() + panelW() - PAD;
        Component sortLabel = Component.translatable("curvegen.screen.sort");
        int sortW = 0;
        for (Sort s : Sort.values()) sortW = Math.max(sortW, tw(sortLabel.getString() + ": " + sortName(s).getString()) + 20);
        sortW = Math.min(sortW, (right - x) / 2);
        search = new EditBox(font, x, y, right - x - sortW - 6, 20, Component.translatable("curvegen.screen.search_blocks"));
        search.setMaxLength(64);
        search.setValue(query);
        search.setResponder(v -> { query = v; scroll = 0; cursor = -1; moved = true; refilter(); });
        addRenderableWidget(search);
        search.setHint(Component.translatable("curvegen.screen.search_blocks").withColor(DIM & 0xFFFFFF));
        CycleButton<Sort> sorter = cycler(List.of(Sort.values()), sort, BlockPickerScreen::sortName, right - sortW, y, sortW,
                sortLabel.getString(), v -> { sort = v; cursor = -1; refilter(); });
        sorter.setTooltip(Tooltip.create(Component.translatable("curvegen.screen.sort_tip")));
        addRenderableWidget(sorter);
        int cancelW = tw(tr("curvegen.screen.cancel")) + 24;
        cancel = addRenderableWidget(Button.builder(Component.translatable("curvegen.screen.cancel"), _ -> onClose())
                .bounds(right - cancelW, footerY(), cancelW, 20).build());
        refilter();
        // A resize changes the columns, so the grid finds the current block or the highlighted tile again.
        int at = cursor >= 0 ? cursor : moved ? -1 : shown.indexOf(BlockChoices.CHOICE.get(family));
        if (at >= 0) scroll = Math.max(0, Math.min(maxScroll(), at / cols() - rows() / 2));
    }

    /**
     * The search box starts unfocused so its hint shows, even when the screen opens from the keyboard; typing reaches it
     * anyway. After a resize it keeps the focus while it holds a search, so editing keys still reach it.
     */
    @Override
    protected void setInitialFocus() {
        if (!query.isEmpty() && cursor < 0) setInitialFocus(search);
    }

    /** The arrow keys and Enter drive the grid only while nothing else has the focus, so a click or Tab hands them back. */
    @Override
    public void setFocused(net.minecraft.client.gui.components.events.GuiEventListener focused) {
        super.setFocused(focused);
        if (focused != null) cursor = -1;
    }

    private static Component sortName(Sort s) {
        return Component.translatable(s == Sort.NAME ? "curvegen.screen.name" : "curvegen.screen.closest_colour");
    }

    private void refilter() {
        String q = query.toLowerCase(Locale.ROOT).trim();
        shown = new ArrayList<>();
        for (Block b : all)
            if (q.isEmpty() || b.getName().getString().toLowerCase(Locale.ROOT).contains(q)
                    || BuiltInRegistries.BLOCK.getKey(b).getPath().contains(q)) shown.add(b);
        if (sort == Sort.COLOUR) {
            int ref = reference();
            shown.sort(Comparator.comparingDouble(b -> ColorIndex.distance(ColorIndex.of(b), ref)));
        }
        scroll = Math.min(scroll, maxScroll());
    }

    private int tileAt(double mx, double my) {
        int gx = gridX(), gy = gridY(), cols = cols();
        if (mx < gx || my < gy) return -1;
        int c = (int) ((mx - gx) / CELL), r = (int) ((my - gy) / CELL);
        if (c >= cols || r >= rows() || mx - gx - c * CELL >= CELL - 2 || my - gy - r * CELL >= CELL - 2) return -1;
        int n = (r + scroll) * cols + c;
        return n < shown.size() ? n : -1;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        int mx = ctx.mouseX(), my = ctx.mouseY();
        cancel.setY(footerY());
        super.extractRenderState(ctx);
        int px = panelX(), py = panelY(), pw = panelW(), ph = panelH();

        ctx.text(font, BlockChoices.familyName(family), px + PAD, py + 8, TEXT);
        String count = query.isBlank() ? tr("curvegen.screen.s_blocks", all.size()) : tr("curvegen.screen.s_of_s_blocks", shown.size(), all.size());
        ctx.text(font, count, px + pw - PAD - font.width(count), py + 8, SECONDARY, false);

        int cols = cols(), gx = gridX(), gy = gridY(), rows = rows();
        Block current = BlockChoices.CHOICE.get(family);
        int hovered = tileAt(mx, my);
        for (int n = scroll * cols; n < shown.size(); n++) {
            int r = n / cols - scroll, c = n % cols;
            if (r >= rows) break;
            int x = gx + c * CELL, y = gy + r * CELL;
            Block b = shown.get(n);
            ctx.fill(x, y, x + CELL - 2, y + CELL - 2, n == hovered || n == cursor ? TILE_HOVER : TILE);
            // A faint edge keeps dark and see-through blocks such as glass readable against the tile.
            ctx.outline(x, y, CELL - 2, CELL - 2, TILE_EDGE);
            ctx.item(new ItemStack(b), x + (CELL - 18) / 2, y + (CELL - 18) / 2);
            if (b == current) {
                ctx.outline(x - 1, y - 1, CELL, CELL, CURRENT);
                ctx.outline(x, y, CELL - 2, CELL - 2, CURRENT);
            }
            if (n == cursor) {
                ctx.outline(x - 1, y - 1, CELL, CELL, TEXT);
                ctx.outline(x, y, CELL - 2, CELL - 2, TEXT);
            }
            else if (n == hovered) ctx.outline(x, y, CELL - 2, CELL - 2, TEXT);
        }
        if (shown.isEmpty()) {
            int cy = gy + rows * CELL / 2 - 10;
            ctx.centeredText(font, tr("curvegen.screen.no_blocks_match_your_search"), px + pw / 2, cy, TEXT);
            ctx.centeredText(font, tr("curvegen.screen.try_another_name"), px + pw / 2, cy + 12, DIM);
        }
        int maxScroll = maxScroll();
        if (maxScroll > 0) {
            int sx = px + pw - PAD - 4, h = rows * CELL - 2, bar = Math.max(10, h * rows / (maxScroll + rows));
            int by = gy + (h - bar) * scroll / maxScroll;
            ctx.fill(sx, gy, sx + 4, gy + h, 0xFF353D47);
            ctx.outline(sx - 1, gy - 1, 6, h + 2, BORDER);
            ctx.fill(sx, by, sx + 4, by + bar, SECONDARY);
        }

        // Footer: the current choice on the left, and the tile under the mouse or arrow keys on the right.
        int focus = hovered >= 0 ? hovered : cursor;
        int fy = footerY(), cancelX = cancel.getX(), avail = cancelX - 8 - (px + PAD), textX = px + PAD + 24;
        String focusText = focus >= 0 ? tr("curvegen.screen.highlighted_s", shown.get(focus).getName().getString()) : "";
        // The way to use the highlighted block sits under its name, so the two read together.
        String action = tr(hovered >= 0 ? "curvegen.screen.click_to_use_it" : "curvegen.screen.press_enter_to_use_it");
        int rightW = focus < 0 ? 0 : Math.min(avail / 2 - 32, Math.max(font.width(focusText), font.width(action)));
        int leftW = avail - 24 - (focus < 0 ? 0 : rightW + 24 + 20);
        ctx.fill(px + PAD, fy + 1, px + PAD + 18, fy + 19, TILE);
        ctx.item(new ItemStack(current), px + PAD + 1, fy + 2);
        ctx.outline(px + PAD, fy + 1, 18, 18, CURRENT);
        // Once a block is highlighted its own hint takes over, so the general one steps back.
        ctx.text(font, clip(font, tr("curvegen.screen.current_s", current.getName().getString()), leftW), textX, focus >= 0 ? fy + 6 : fy + 1, TEXT);
        String help = tr(cursor < 0 && !query.isBlank() && !shown.isEmpty() ? "curvegen.screen.press_down_to_browse_the_results" : "curvegen.screen.click_a_block_to_use_it");
        if (focus < 0) ctx.text(font, clip(font, help, leftW), textX, fy + 11, DIM, false);
        int rx = cancelX - 14 - rightW;
        if (focus >= 0) {
            Block b = shown.get(focus);
            int ix = rx - 24;
            ctx.fill(ix, fy + 1, ix + 18, fy + 19, TILE_HOVER);
            ctx.item(new ItemStack(b), ix + 1, fy + 2);
            ctx.outline(ix, fy + 1, 18, 18, TEXT);
            ctx.text(font, clip(font, focusText, rightW), rx, fy + 1, TEXT);
            ctx.text(font, clip(font, action, rightW), rx, fy + 11, DIM, false);
        }

        if (hovered >= 0) {
            // The footer cannot be hovered without leaving the tile, so a cut instruction joins the tile's own tooltip.
            Block b = shown.get(hovered);
            String tile = b.getName().getString() + "  " + String.format(Locale.ROOT, "#%06X", ColorIndex.of(b));
            ctx.setTooltipForNextFrame(font.split(Component.literal(font.width(action) > rightW ? tile + '\n' + action : tile), 240), mx, my);
        } else if (mx >= textX && mx < textX + leftW && my >= fy && my < fy + 20) {
            // Narrow screens cut the footer text, so its full wording shows on hover.
            String currentText = tr("curvegen.screen.current_s", current.getName().getString());
            if (font.width(currentText) > leftW || focus < 0 && font.width(help) > leftW)
                ctx.setTooltipForNextFrame(font.split(Component.literal(focus < 0 ? currentText + '\n' + help : currentText), 240), mx, my);
        } else if (focus >= 0 && (font.width(focusText) > rightW || font.width(action) > rightW) && mx >= rx && mx < rx + rightW && my >= fy && my < fy + 20) {
            ctx.setTooltipForNextFrame(font.split(Component.literal(focusText + '\n' + action), 240), mx, my);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx) {
        super.extractBackground(ctx);
        panel(ctx, panelX(), panelY(), panelW(), panelH());
    }

    static void panel(GuiGraphicsExtractor ctx, int x, int y, int w, int h) {
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, BORDER);
        ctx.fill(x, y, x + w, y + h, PANEL);
    }

    /** Shortens text to a width, ending it with an ellipsis when cut. */
    static String clip(net.minecraft.client.gui.Font font, String text, int width) {
        if (font.width(text) <= width) return text;
        return font.plainSubstrByWidth(text, width - font.width("…")).stripTrailing() + "…";
    }

    /** Marks the button that confirms a dialog with a green frame while it can be pressed. */
    static void primary(GuiGraphicsExtractor ctx, Button b) {
        if (b.active) ctx.outline(b.getX(), b.getY(), b.getWidth(), b.getHeight(), PRIMARY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (super.mouseClicked(event, doubled)) return true;
        int n = tileAt(event.x(), event.y());
        if (n >= 0) { pick(n); return true; }
        return false;
    }

    private void pick(int n) { onPick.accept(shown.get(n)); onClose(); }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(v)));
        moved = true;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (cursor < 0) {
            if ((search.isFocused() || getFocused() == null) && event.isDown() && !shown.isEmpty()) {
                int at = shown.indexOf(BlockChoices.CHOICE.get(family));
                moveCursor(at >= scroll * cols() && at < (scroll + rows()) * cols() ? at : scroll * cols());
                return true;
            }
            return super.keyPressed(event);
        }
        int cols = cols();
        if (event.isConfirmation()) { pick(cursor); return true; }
        if (event.isEscape()) return super.keyPressed(event);
        if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE) { toSearch(); return search.keyPressed(event); }
        if (event.isLeft()) moveCursor(Math.max(0, cursor - 1));
        else if (event.isRight()) moveCursor(Math.min(shown.size() - 1, cursor + 1));
        else if (event.isDown()) moveCursor(Math.min(shown.size() - 1, cursor + cols));
        else if (event.isUp()) {
            if (cursor < cols) toSearch();
            else moveCursor(cursor - cols);
        } else return super.keyPressed(event);
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        // The search box starts unfocused so its hint shows; typing anywhere goes to it.
        if (cursor >= 0 || getFocused() == null) { toSearch(); return search.charTyped(event); }
        return super.charTyped(event);
    }

    private void toSearch() {
        cursor = -1;
        setFocused(search);
    }

    private void moveCursor(int n) {
        if (cursor < 0) setFocused(null);
        cursor = n;
        moved = true;
        int row = n / cols();
        if (row < scroll) scroll = row;
        else if (row >= scroll + rows()) scroll = row - rows() + 1;
        Block b = shown.get(n);
        minecraft.getNarrator().saySystemNow(Component.literal(b.getName().getString()));
    }

    @Override
    public void onClose() { minecraft.gui.setScreen(parent); }
}
