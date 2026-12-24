package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import dev.curvegen.client.ModSettings;
import dev.curvegen.core.edit.Radial;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public class WedgeOrderScreen extends ControlScreen {
    private static final int M = 6, GAP = 8, HEAD = 16, INSET = 4, ARROW_W = 20;
    private static final int CARD = 0xF015181D, EDGE = 0xFF3A424D, STRIPE = 0x14FFFFFF, HOVER = 0x28FFFFFF;
    private int row, rowH, colW, cardTop;
    private List<FormattedCharSequence> subtitle = List.of();

    private final Screen parent;
    private List<String> start, edit;

    private record Label(int x, int y, String text, int color) {}

    private record Card(int x, int y, int h) {}

    private record Row(int x0, int y0, int x1, int y1, int index, int col) {
        boolean contains(int mx, int my) {
            return mx >= x0 && mx < x1 && my >= y0 && my < y1;
        }
    }

    private final List<Label> labels = new ArrayList<>();
    private final List<Card> cards = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final List<Button> ups = new ArrayList<>(), downs = new ArrayList<>();

    public WedgeOrderScreen(Screen parent) {
        super(Component.translatable("curvegen.screen.radial_menu_wedge_order"));
        this.parent = parent;
        start = Radial.order(Radial.START, ModSettings.radialOrder);
        edit = Radial.order(Radial.EDIT, ModSettings.radialOrder);
    }

    @Override
    protected void init() {
        labels.clear();
        cards.clear();
        rows.clear();
        ups.clear();
        downs.clear();
        subtitle = font.split(
                Component.translatable("curvegen.screen.the_first_wedge_is_at_the_top_and_the"), width - 2 * M);
        cardTop = 28 + 10 * subtitle.size();
        row = Math.min(20, (height - 34 - cardTop - HEAD - INSET) / Math.max(start.size(), edit.size()));
        rowH = Math.min(18, row - 2);
        colW = Math.min(200, (width - 2 * M - GAP) / 2);
        int left = (width - 2 * colW - GAP) / 2, right = left + colW + GAP;
        column(left, 0, tr("curvegen.screen.before_a_shape_is_out"), start);
        column(right, 1, tr("curvegen.screen.while_a_shape_is_out"), edit);

        int by = height - 26,
                pad = 16,
                resetW = tw(tr("curvegen.screen.default_order")) + pad,
                doneW = tw(tr("curvegen.screen.done")) + pad + 8,
                end = right + colW;
        boolean custom = !ModSettings.radialOrder.isEmpty();
        Button reset = Button.builder(Component.translatable("curvegen.screen.default_order"), _ -> {
                    start = new ArrayList<>(Radial.START);
                    edit = new ArrayList<>(Radial.EDIT);
                    store();
                })
                .bounds(end - doneW - 4 - resetW, by, resetW, 20)
                .build();
        reset.active = custom;
        reset.setTooltip(
                custom
                        ? null
                        : Tooltip.create(Component.translatable(
                                "curvegen.screen.the_wedges_are_already_in_their_default_order")));
        addRenderableWidget(reset);
        addRenderableWidget(Button.builder(Component.translatable("curvegen.screen.done"), _ -> onClose())
                .bounds(end - doneW, by, doneW, 20)
                .build());
    }

    private void column(int x, int col, String heading, List<String> ids) {
        int top = cardTop + HEAD;
        cards.add(new Card(x, cardTop, HEAD + ids.size() * row + INSET));
        labels.add(new Label(x + 6, cardTop + 4, heading, 0xFFFFFFFF));
        for (int k = 0; k < ids.size(); k++) {
            int y = top + k * row, at = k, by = y + (row - rowH) / 2;
            rows.add(new Row(x + 1, y, x + colW - 1, y + row, k, col));
            String name = tr(Radial.name(ids.get(k)));
            labels.add(new Label(x + 6, y + (row - 8) / 2 + 1, String.valueOf(k + 1), 0xFF7F8A98));
            labels.add(new Label(x + 22, y + (row - 8) / 2 + 1, name, 0xFFE4E9EF));
            Button up = arrow(
                    x + colW - INSET - 2 * ARROW_W - 2,
                    by,
                    "curvegen.screen.move_s_earlier",
                    name,
                    () -> move(ids, at, -1));
            Button down =
                    arrow(x + colW - INSET - ARROW_W, by, "curvegen.screen.move_s_later", name, () -> move(ids, at, 1));
            ups.add(up);
            downs.add(down);
            up.active = k > 0;
            down.active = k < ids.size() - 1;
            up.setTooltip(Tooltip.create(Component.translatable(
                    up.active
                            ? "curvegen.screen.move_this_wedge_earlier"
                            : "curvegen.screen.this_wedge_is_already_first")));
            down.setTooltip(Tooltip.create(Component.translatable(
                    down.active
                            ? "curvegen.screen.move_this_wedge_later"
                            : "curvegen.screen.this_wedge_is_already_last")));
        }
    }

    private Button arrow(int x, int y, String narration, String name, Runnable action) {
        return addRenderableWidget(Button.builder(Component.empty(), _ -> action.run())
                .bounds(x, y, ARROW_W, rowH)
                .createNarration(_ -> Component.translatable(narration, name))
                .build());
    }

    private void move(List<String> ids, int row, int by) {
        Collections.swap(ids, row, row + by);
        store();
    }

    private void store() {
        ModSettings.radialOrder = Radial.merge(start, edit);
        rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        for (Card c : cards) {
            ctx.fill(c.x, c.y, c.x + colW, c.y + c.h, CARD);
            ctx.outline(c.x, c.y, colW, c.h, EDGE);
            ctx.fill(c.x + 1, c.y + HEAD - 2, c.x + colW - 1, c.y + HEAD - 1, EDGE);
        }
        Row hovered = null;
        for (Row r : rows) {
            boolean over = r.contains(mx, my);
            if (over) hovered = r;
            if (over || r.index % 2 == 1) ctx.fill(r.x0, r.y0, r.x1, r.y1, over ? HOVER : STRIPE);
        }
        rings(ctx, hovered);
        super.extractRenderState(ctx, mx, my, delta);
        for (Button b : ups) triangle(ctx, b, true);
        for (Button b : downs) triangle(ctx, b, false);
        ctx.centeredText(font, title, width / 2, 9, 0xFFFFFFFF);
        for (int i = 0; i < subtitle.size(); i++)
            ctx.centeredText(font, subtitle.get(i), width / 2, 21 + 10 * i, 0xFFC8CED6);
        for (Label l : labels) ctx.text(font, l.text, l.x, l.y, l.color, false);
    }

    private void rings(GuiGraphicsExtractor ctx, Row hovered) {
        int top = 0, bottom = height - 36;
        for (Card c : cards) top = Math.max(top, c.y + c.h + 8);
        int r = Math.min(44, (bottom - top - 2 * 14) / 2);
        if (r < 22) return;
        int cy = (top + bottom) / 2;
        for (int col = 0; col < cards.size(); col++) {
            Card c = cards.get(col);
            ring(
                    ctx,
                    col == 0 ? start : edit,
                    hovered != null && hovered.col == col ? hovered.index : -1,
                    c.x + colW / 2,
                    cy,
                    r,
                    c.x);
        }
    }

    private void ring(GuiGraphicsExtractor ctx, List<String> ids, int lit, int cx, int cy, int r, int left) {
        int n = ids.size(), inner = r * 2 / 5;
        double slice = 2 * Math.PI / n;
        for (int dy = -r; dy < r; dy++) {
            int runStart = 0, runColor = 0;
            for (int dx = -r; dx <= r; dx++) {
                int color = 0;
                double px = dx + 0.5, py = dy + 0.5, d = Math.hypot(px, py);
                if (dx < r && d <= r && d >= inner) {
                    double a = (Math.atan2(px, -py) + slice / 2 + 2 * Math.PI) % (2 * Math.PI);
                    int i = (int) (a / slice) % n;
                    double edge = Math.min(a - i * slice, (i + 1) * slice - a) * d;
                    color = edge < 0.8 ? 0xFF15181D : i == lit ? 0xFF3F6FB8 : i % 2 == 0 ? 0xFF39424E : 0xFF2C333C;
                }
                if (color != runColor) {
                    if (runColor != 0) ctx.fill(cx + runStart, cy + dy, cx + dx, cy + dy + 1, runColor);
                    runStart = dx;
                    runColor = color;
                }
            }
        }
        int mid = (r + inner) / 2;
        for (int i = 0; i < n; i++) {
            double a = i * slice, sin = Math.sin(a), cos = Math.cos(a);
            int color = i == lit ? 0xFFFFFFFF : 0xFFC8CED6;
            String num = String.valueOf(i + 1);
            ctx.text(
                    font,
                    num,
                    cx + (int) Math.round(sin * mid) - font.width(num) / 2 + 1,
                    cy - (int) Math.round(cos * mid) - 3,
                    color,
                    false);
            int lx = cx + (int) Math.round(sin * (r + 4)), ly = cy - (int) Math.round(cos * (r + 4)) - 4;
            String name = tr(Radial.name(ids.get(i)));
            if (Math.abs(sin) < 0.3) {
                name = TwoLines.clip(font, name, colW);
                ctx.text(font, name, lx - font.width(name) / 2, cos > 0 ? ly - 6 : ly + 6, color, false);
            } else if (sin > 0) {
                ctx.text(font, TwoLines.clip(font, name, left + colW - lx), lx, ly, color, false);
            } else {
                name = TwoLines.clip(font, name, lx - left);
                ctx.text(font, name, lx - font.width(name), ly, color, false);
            }
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractBackground(ctx, mouseX, mouseY, delta);
        ctx.fill(0, 0, width, height, 0x80101317);
    }

    @Override
    public void removed() {
        ModSettings.save();
        super.removed();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
