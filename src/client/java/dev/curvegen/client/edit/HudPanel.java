package dev.curvegen.client.edit;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/** The card the editor and capture draw in the top left: a title band, status lines, then rows of key hints. */
final class HudPanel {
    static final int TEXT = 0xFFFFFFFF, MUTED = 0xFFC4C9D2, NOTICE = 0xFFFFC857, ERROR = 0xFFFF6B6B, ON = 0xFF7EE08A;
    private static final int BACK = 0xD8101216, BAND = 0xE0222834, EDGE = 0x55FFFFFF, RULE = 0x30FFFFFF,
            CAP = 0xFF3B414D, CAP_EDGE = 0xFF5A6272, CAP_SHADOW = 0xFF15181E;
    private static final int PAD = 5, ROW = 12, GAP = 9;
    /** Stand-ins for key names and values inside a translated hint, so each locale keeps its own word order. */
    static final String FIRST = "", SECOND = "";

    /** One piece of a hint row: a key cap, a colour swatch, or text in a colour. */
    record Token(String text, int colour, boolean key, boolean swatch) {}

    private record Line(String text, int colour) {}

    private final Font font;
    private String title, aside, asideIdle, asideShort;
    private boolean fill;
    private final List<Line> lines = new ArrayList<>(), notes = new ArrayList<>();
    private final List<List<List<Token>>> groups = new ArrayList<>();
    private final Set<Integer> gridRows = new HashSet<>();
    private int maxBottom = Integer.MAX_VALUE;

    /** A laid-out row of hints. Rows of a grid share {@code stops}, the x offset of each column; flowing rows have none. */
    private record Row(List<List<Token>> hints, int[] stops) {}

    HudPanel() { font = Minecraft.getInstance().font; }

    HudPanel title(String text) { title = text; return this; }

    /** Makes the card as wide as it may be, so it keeps one width while its contents change. */
    HudPanel fill() { fill = true; return this; }

    /**
     * Sets short muted text for the right end of the title band. {@code idle} decides whether it sits beside or under
     * the title, so the card keeps its height while the text grows; beside the title, {@code compact} stands in when
     * {@code text} doesn't fit.
     */
    HudPanel aside(String text, String idle, String compact) {
        aside = text.isEmpty() ? null : text;
        asideIdle = idle;
        asideShort = compact;
        return this;
    }

    /** Adds a line above the key hints. */
    HudPanel line(String text, int colour) { if (!text.isEmpty()) lines.add(new Line(text, colour)); return this; }

    /** Adds a line below the key hints, so notes that come and go don't move the keys. */
    HudPanel note(String text, int colour) { if (!text.isEmpty()) notes.add(new Line(text, colour)); return this; }

    boolean isEmpty() { return title == null && aside == null && lines.isEmpty() && notes.isEmpty() && groups.isEmpty(); }

    /** Starts a row of hints. Hints in one row stay together and wrap only when the row is too wide. */
    HudPanel row() { groups.add(new ArrayList<>()); return this; }

    /** Starts a row whose hints line up in columns with the grid rows next to it, when they fit. */
    HudPanel gridRow() { gridRows.add(groups.size()); return row(); }

    /**
     * Sets the lowest y the card should reach. Hint rows are left out from the last one up until it fits, so add the
     * most needed rows first. Put critical notes first in case the notes alone overflow.
     */
    HudPanel maxBottom(int bottom) { maxBottom = bottom; return this; }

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
            if (!text.isEmpty()) out.add(new Token(text, MUTED, false, false));
            if (next < translated.length()) {
                int index = translated.startsWith(FIRST, next) ? 0 : 1;
                if (index < args.length) out.add(args[index]);
                next++;
            }
            at = next;
        }
        return add(out);
    }

    /** Adds a legend entry: a square in the handle's colour, then its name. */
    HudPanel swatch(int colour, String label) {
        return add(List.of(new Token("", colour, false, true), new Token(label, MUTED, false, false)));
    }

    private HudPanel add(List<Token> hint) {
        if (groups.isEmpty()) row();
        groups.getLast().add(hint);
        return this;
    }

    static Token key(String name) { return new Token(name, TEXT, true, false); }

    static Token value(String text, int colour) { return new Token(text, colour, false, false); }

    private int tokenWidth(Token t) { return t.swatch ? 6 : t.key ? font.width(t.text) + 6 : font.width(t.text); }

    private int hintWidth(List<Token> hint) {
        int w = 0;
        for (int k = 0; k < hint.size(); k++) w += (k > 0 ? 3 : 0) + tokenWidth(hint.get(k));
        return w;
    }

    /** Lays out the groups: runs of grid rows share column stops if they fit in {@code room}, and other rows wrap. */
    private List<Row> layout(int room) {
        List<Row> out = new ArrayList<>();
        for (int g = 0; g < groups.size(); ) {
            int end = g;
            while (end < groups.size() && gridRows.contains(end)) end++;
            if (end > g) {
                int columns = 0;
                for (int k = g; k < end; k++) columns = Math.max(columns, groups.get(k).size());
                int[] widths = new int[columns];
                for (int k = g; k < end; k++)
                    for (int c = 0; c < groups.get(k).size(); c++) widths[c] = Math.max(widths[c], hintWidth(groups.get(k).get(c)));
                int[] stops = new int[columns];
                for (int c = 1; c < columns; c++) stops[c] = stops[c - 1] + widths[c - 1] + GAP;
                if (stops[columns - 1] + widths[columns - 1] <= room) {
                    for (int k = g; k < end; k++) out.add(new Row(groups.get(k), stops));
                    g = end;
                    continue;
                }
                end = g + 1;
            } else end = g + 1;
            for (int k = g; k < end; k++) flow(groups.get(k), room, out);
            g = end;
        }
        return out;
    }

    private void flow(List<List<Token>> group, int room, List<Row> out) {
        List<List<Token>> line = new ArrayList<>();
        int w = 0;
        for (List<Token> hint : group) {
            int hw = hintWidth(hint);
            if (!line.isEmpty() && w + GAP + hw > room) { out.add(new Row(line, null)); line = new ArrayList<>(); w = 0; }
            if (hw > room) {
                wrapHint(hint, room, out);
                continue;
            }
            w += (line.isEmpty() ? 0 : GAP) + hw;
            line.add(hint);
        }
        if (!line.isEmpty()) out.add(new Row(line, null));
    }

    private void wrapHint(List<Token> hint, int room, List<Row> out) {
        List<Token> part = new ArrayList<>();
        for (Token token : hint) {
            int width = tokenWidth(token);
            if (!part.isEmpty() && hintWidth(part) + 3 + width > room) {
                out.add(new Row(List.of(part), null));
                part = new ArrayList<>();
            }
            if (width <= room) part.add(token);
            else {
                for (String line : wrap(token.text, room - (token.key ? 6 : 0)))
                    out.add(new Row(List.of(List.of(new Token(line, token.colour, token.key, false))), null));
            }
        }
        if (!part.isEmpty()) out.add(new Row(List.of(part), null));
    }

    private int rowWidth(Row row) {
        if (row.stops != null) return row.stops[row.hints.size() - 1] + hintWidth(row.hints.getLast());
        int w = 0;
        for (int k = 0; k < row.hints.size(); k++) w += (k > 0 ? GAP : 0) + hintWidth(row.hints.get(k));
        return w;
    }

    private List<Line> wrapLines(List<Line> from, int room) {
        List<Line> out = new ArrayList<>();
        for (Line line : from)
            font.getSplitter().splitLines(line.text, room, Style.EMPTY, false,
                    (_, start, end) -> out.add(new Line(line.text.substring(start, end), line.colour)));
        return out;
    }

    /** Draws the card with its top left at (x, y), at most {@code maxWidth} wide, and returns its bottom edge. */
    int render(GuiGraphicsExtractor dc, int x, int y, int maxWidth) {
        if (isEmpty()) return y;
        int room = maxWidth - 2 * PAD;
        List<FormattedCharSequence> wrappedTitle = title == null ? List.of() : split(title, room);
        List<Line> above = wrapLines(lines, room), below = wrapLines(notes, room);
        int titleW = wrappedTitle.size() == 1 ? font.width(wrappedTitle.getFirst()) + 12 : Integer.MAX_VALUE / 2;
        boolean besideTitle = aside != null && titleW + font.width(asideIdle) <= room;
        String shown = besideTitle && titleW + font.width(aside) > room ? asideShort : aside;
        List<FormattedCharSequence> asideBelow = shown != null && !besideTitle ? split(shown, room) : List.of();
        if (asideBelow.size() > 1 && !shown.equals(asideIdle) && asideBelow.size() > split(asideIdle, room).size())
            asideBelow = split(asideShort, room);

        int titleH = (wrappedTitle.size() + asideBelow.size()) * ROW;
        List<Row> rows = layout(room);
        while (!groups.isEmpty() && y + height(titleH, above.size(), rows.size(), below.size()) > maxBottom) {
            groups.removeLast();
            rows = layout(room);
        }

        if (y + height(titleH, above.size(), rows.size(), below.size()) > maxBottom) {
            while (!below.isEmpty() && y + height(titleH, above.size(), 0, below.size()) > maxBottom) below.removeLast();
            if (!below.isEmpty()) {
                Line last = below.removeLast();
                below.add(new Line(font.plainSubstrByWidth(last.text, room - font.width("…")).stripTrailing() + "…", last.colour));
            }
        }

        int inner = 0;
        for (FormattedCharSequence s : wrappedTitle) inner = Math.max(inner, font.width(s) + (besideTitle ? 12 + font.width(shown) : 0));
        for (FormattedCharSequence s : asideBelow) inner = Math.max(inner, font.width(s));
        for (Line line : above) inner = Math.max(inner, font.width(line.text));
        for (Line line : below) inner = Math.max(inner, font.width(line.text));
        for (Row row : rows) inner = Math.max(inner, rowWidth(row));
        inner = fill ? room : Math.min(inner, room);
        int w = inner + 2 * PAD;
        int h = height(titleH, above.size(), rows.size(), below.size());

        dc.fill(x, y, x + w, y + h, BACK);
        dc.outline(x, y, w, h, EDGE);
        int cy = y + 3;
        if (titleH > 0) {
            dc.fill(x + 1, y + 1, x + w - 1, y + titleH + 3, BAND);
            dc.fill(x + 1, y + titleH + 3, x + w - 1, y + titleH + 4, RULE);
            if (besideTitle) dc.text(font, shown, x + w - PAD - font.width(shown), cy + 1, MUTED);
            for (FormattedCharSequence s : wrappedTitle) { dc.text(font, s, x + PAD, cy + 1, TEXT); cy += ROW; }
            for (FormattedCharSequence s : asideBelow) { dc.text(font, s, x + PAD, cy + 1, MUTED); cy += ROW; }
            cy += 4;
        }
        if (!above.isEmpty() || !rows.isEmpty() || !below.isEmpty()) cy += 3;
        for (Line line : above) { dc.text(font, line.text, x + PAD, cy + 1, line.colour); cy += ROW; }
        for (Row row : rows) {
            int cx = x + PAD;
            for (int c = 0; c < row.hints.size(); c++) {
                if (row.stops != null) cx = x + PAD + row.stops[c];
                for (Token t : row.hints.get(c)) {
                    int tw = tokenWidth(t);
                    if (t.swatch) {
                        dc.fill(cx, cy + 1, cx + 6, cy + 8, 0xFF000000);
                        dc.fill(cx + 1, cy + 2, cx + 5, cy + 7, t.colour);
                    } else if (t.key) {
                        dc.fill(cx, cy - 1, cx + tw, cy + 11, CAP_SHADOW);
                        dc.fill(cx, cy - 1, cx + tw, cy + 10, CAP_EDGE);
                        dc.fill(cx + 1, cy, cx + tw - 1, cy + 9, CAP);
                        dc.text(font, t.text, cx + 3, cy + 1, t.colour, false);
                    } else dc.text(font, t.text, cx, cy + 1, t.colour);
                    cx += tw + 3;
                }
                cx += GAP - 3;
            }
            cy += ROW;
        }
        if (!below.isEmpty() && (!rows.isEmpty() || !above.isEmpty())) {
            dc.fill(x + PAD, cy + 1, x + w - PAD, cy + 2, RULE);
            cy += 5;
        }
        for (Line line : below) { dc.text(font, line.text, x + PAD, cy + 1, line.colour); cy += ROW; }
        return y + h;
    }

    /** Breaks plain text at spaces into pieces at most {@code room} wide; or between characters where a word is wider than that. */
    private List<String> wrap(String text, int room) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (!line.isEmpty() && font.width(line + " " + word) > room) { out.add(line.toString()); line.setLength(0); }
            if (!line.isEmpty()) line.append(' ');
            line.append(word);
            while (font.width(line.toString()) > room) {
                // Scripts without spaces, such as Japanese, break between characters instead.
                String head = font.plainSubstrByWidth(line.toString(), room);
                if (head.isEmpty()) break;
                out.add(head);
                line.delete(0, head.length());
            }
        }
        if (!line.isEmpty()) out.add(line.toString());
        return out;
    }

    private static int height(int titleH, int above, int rows, int below) {
        int body = above * ROW + rows * ROW + (below == 0 ? 0 : (rows == 0 && above == 0 ? 0 : 5) + below * ROW);
        return (titleH > 0 ? titleH + 4 : 0) + (body > 0 ? body + 3 : 0) + 3;
    }

    private List<FormattedCharSequence> split(String s, int room) { return font.split(Component.literal(s), room); }

    static void labelAbove(GuiGraphicsExtractor dc, Font font, String text, int cx, int bottom, int colour) {
        label(dc, font, text, cx, bottom, colour, true);
    }

    /**
     * Draws wrapped text centred at {@code cx} on a dark band between the hold bar and {@code bottom}, against
     * {@code bottom} when {@code above} and against the bar otherwise. Draws nothing if the band doesn't fit.
     */
    static void label(GuiGraphicsExtractor dc, Font font, String text, int cx, int bottom, int colour, boolean above) {
        List<FormattedCharSequence> lines = font.split(Component.literal(text), Math.max(40, dc.guiWidth() - 16));
        int h = lines.size() * 10 + 4, min = StepHold.barBottom(dc) + 2;
        if (bottom - h < min) return;
        int top = above ? bottom - h : min;
        int w = 0;
        for (FormattedCharSequence line : lines) w = Math.max(w, font.width(line));
        int x = cx - w / 2;
        dc.fill(x - 4, top, x + w + 4, top + h, BACK);
        dc.outline(x - 4, top, w + 8, h, EDGE);
        for (int k = 0; k < lines.size(); k++) dc.text(font, lines.get(k), cx - font.width(lines.get(k)) / 2, top + 3 + k * 10, colour);
    }
}
