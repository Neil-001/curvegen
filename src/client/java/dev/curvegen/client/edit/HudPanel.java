package dev.curvegen.client.edit;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** The card the editor and capture draw in the top left: a title band, status lines, then rows of key hints. */
final class HudPanel {
    static final int TEXT = 0xFFFFFFFF, MUTED = 0xFFC4C9D2, NOTICE = 0xFFFFC857, ERROR = 0xFFFF6B6B, ON = 0xFF7EE08A, OFF = 0xFFA0A6B0;
    private static final int BACK = 0xD8101216, BAND = 0xE0222834, EDGE = 0x55FFFFFF, RULE = 0x30FFFFFF,
            CAP = 0xFF3B414D, CAP_EDGE = 0xFF5A6272, CAP_SHADOW = 0xFF15181E;
    private static final int PAD = 5, ROW = 12, GAP = 9;
    /** Stand-ins for key names and values inside a translated hint, so each locale keeps its own word order. */
    static final String FIRST = "", SECOND = "";

    /** One piece of a hint row: a key cap, or text in a colour. */
    record Token(String text, int colour, boolean key) {}

    private record Line(String text, int colour) {}

    private final Font font;
    private String title, aside;
    private final List<Line> lines = new ArrayList<>();
    private final List<List<List<Token>>> groups = new ArrayList<>();
    private final List<int[]> swatches = new ArrayList<>();
    private final List<String> swatchLabels = new ArrayList<>();

    HudPanel() { font = Minecraft.getInstance().font; }

    HudPanel title(String text) { title = text; return this; }

    /** Sets short muted text for the right end of the title band. It moves under the title when they don't fit together. */
    HudPanel aside(String text) { aside = text.isEmpty() ? null : text; return this; }

    HudPanel line(String text, int colour) { if (!text.isEmpty()) lines.add(new Line(text, colour)); return this; }

    boolean isEmpty() { return title == null && lines.isEmpty() && groups.isEmpty() && swatches.isEmpty(); }

    /** Starts a row of hints. Hints in one row stay together and wrap only when the row is too wide. */
    HudPanel row() { groups.add(new ArrayList<>()); return this; }

    /**
     * Adds a hint built from a translation in which {@link #FIRST} and {@link #SECOND} stand for its arguments.
     * Arguments marked as keys draw as key caps; the others draw as text in their own colour.
     */
    HudPanel hint(String translated, Token... args) {
        List<Token> out = new ArrayList<>();
        int at = 0;
        while (at < translated.length()) {
            int a = translated.indexOf(FIRST, at), b = translated.indexOf(SECOND, at);
            int next = a < 0 ? b : b < 0 ? a : Math.min(a, b);
            if (next < 0) next = translated.length();
            String text = translated.substring(at, next).strip();
            if (!text.isEmpty()) out.add(new Token(text, MUTED, false));
            if (next < translated.length()) {
                int index = translated.startsWith(FIRST, next) ? 0 : 1;
                if (index < args.length) out.add(args[index]);
                next++;
            }
            at = next;
        }
        if (groups.isEmpty()) row();
        groups.getLast().add(out);
        return this;
    }

    static Token key(String name) { return new Token(name, TEXT, true); }

    static Token value(String text, int colour) { return new Token(text, colour, false); }

    /** Adds a legend entry: small squares in the given colours, then what they mean. */
    HudPanel swatch(String label, int... colours) { swatches.add(colours); swatchLabels.add(label); return this; }

    private int tokenWidth(Token t) { return t.key ? font.width(t.text) + 6 : font.width(t.text); }

    private int hintWidth(List<Token> hint) {
        int w = 0;
        for (int k = 0; k < hint.size(); k++) w += (k > 0 ? 3 : 0) + tokenWidth(hint.get(k));
        return w;
    }

    private int swatchWidth(int k) { return swatches.get(k).length * 7 + 2 + font.width(swatchLabels.get(k)); }

    /** Splits each group into lines no wider than {@code room}. */
    private List<List<List<Token>>> wrap(int room) {
        List<List<List<Token>>> out = new ArrayList<>();
        for (List<List<Token>> group : groups) {
            List<List<Token>> line = new ArrayList<>();
            int w = 0;
            for (List<Token> hint : group) {
                int hw = hintWidth(hint);
                if (!line.isEmpty() && w + GAP + hw > room) { out.add(line); line = new ArrayList<>(); w = 0; }
                w += (line.isEmpty() ? 0 : GAP) + hw;
                line.add(hint);
            }
            if (!line.isEmpty()) out.add(line);
        }
        return out;
    }

    private int lineWidth(List<List<Token>> line) {
        int w = 0;
        for (int k = 0; k < line.size(); k++) w += (k > 0 ? GAP : 0) + hintWidth(line.get(k));
        return w;
    }

    /** Draws the card with its top left at (x, y), at most {@code maxWidth} wide, and returns its bottom edge. */
    int render(GuiGraphicsExtractor dc, int x, int y, int maxWidth) {
        if (isEmpty()) return y;
        int room = maxWidth - 2 * PAD;
        List<List<List<Token>>> rows = wrap(room);
        List<FormattedCharSequence> wrappedTitle = title == null ? List.of() : split(title, room);
        List<FormattedCharSequence> text = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        boolean besideTitle = aside != null && wrappedTitle.size() == 1 && font.width(wrappedTitle.getFirst()) + 12 + font.width(aside) <= room;
        if (aside != null && !besideTitle)
            for (FormattedCharSequence s : split(aside, room)) { text.add(s); colours.add(MUTED); }
        for (Line l : lines)
            for (FormattedCharSequence s : split(l.text, room)) { text.add(s); colours.add(l.colour); }
        int legend = 0;
        for (int k = 0; k < swatches.size(); k++) legend += (k > 0 ? GAP : 0) + swatchWidth(k);

        int inner = legend;
        for (FormattedCharSequence s : wrappedTitle) inner = Math.max(inner, font.width(s) + (besideTitle ? 12 + font.width(aside) : 0));
        for (FormattedCharSequence s : text) inner = Math.max(inner, font.width(s));
        for (var row : rows) inner = Math.max(inner, lineWidth(row));
        inner = Math.min(inner, room);
        int w = inner + 2 * PAD;
        int titleH = wrappedTitle.size() * ROW;
        boolean keys = !rows.isEmpty() || !swatches.isEmpty();
        int h = (titleH > 0 ? titleH + 3 : 0) + text.size() * ROW + (keys ? (text.isEmpty() && titleH == 0 ? 0 : 4) + rows.size() * ROW + (swatches.isEmpty() ? 0 : ROW) : 0) + 3;

        dc.fill(x, y, x + w, y + h, BACK);
        dc.outline(x, y, w, h, EDGE);
        int cy = y + 3;
        if (titleH > 0) {
            dc.fill(x + 1, y + 1, x + w - 1, y + titleH + 3, BAND);
            if (besideTitle) dc.text(font, aside, x + w - PAD - font.width(aside), cy + 1, MUTED);
            for (FormattedCharSequence s : wrappedTitle) { dc.text(font, s, x + PAD, cy + 1, TEXT); cy += ROW; }
            cy += 3;
        }
        for (int k = 0; k < text.size(); k++) { dc.text(font, text.get(k), x + PAD, cy + 1, colours.get(k)); cy += ROW; }
        if (keys && (titleH > 0 || !text.isEmpty())) {
            if (!text.isEmpty()) dc.fill(x + PAD, cy, x + w - PAD, cy + 1, RULE);
            cy += 4;
        }
        for (var row : rows) {
            int cx = x + PAD;
            for (List<Token> hint : row) {
                for (Token t : hint) {
                    if (t.key) {
                        int tw = tokenWidth(t);
                        dc.fill(cx, cy - 1, cx + tw, cy + 11, CAP_SHADOW);
                        dc.fill(cx, cy - 1, cx + tw, cy + 10, CAP_EDGE);
                        dc.fill(cx + 1, cy, cx + tw - 1, cy + 9, CAP);
                        dc.text(font, t.text, cx + 3, cy + 1, t.colour, false);
                    } else dc.text(font, t.text, cx, cy + 1, t.colour);
                    cx += tokenWidth(t) + 3;
                }
                cx += GAP - 3;
            }
            cy += ROW;
        }
        if (!swatches.isEmpty()) {
            int cx = x + PAD;
            for (int k = 0; k < swatches.size(); k++) {
                for (int c : swatches.get(k)) {
                    dc.fill(cx, cy + 1, cx + 6, cy + 8, 0xFF000000);
                    dc.fill(cx + 1, cy + 2, cx + 5, cy + 7, c);
                    cx += 7;
                }
                cx += 2;
                dc.text(font, swatchLabels.get(k), cx, cy + 1, MUTED);
                cx += font.width(swatchLabels.get(k)) + GAP;
            }
        }
        return y + h;
    }

    private List<FormattedCharSequence> split(String s, int room) { return font.split(Component.literal(s), room); }

    /** Draws one line of text centred at x on a dark band, the way the editor labels things over the world. */
    static void label(GuiGraphicsExtractor dc, Font font, String text, int cx, int y, int colour) {
        int w = font.width(text), x = cx - w / 2;
        dc.fill(x - 4, y - 3, x + w + 4, y + 11, BACK);
        dc.outline(x - 4, y - 3, w + 8, 14, EDGE);
        dc.text(font, text, x, y, colour);
    }
}
