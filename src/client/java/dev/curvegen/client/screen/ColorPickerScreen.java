package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.ColorIndex;
import dev.curvegen.core.Pieces.Family;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

public class ColorPickerScreen extends ControlScreen {
    private enum Drag {
        NONE,
        SATURATION_VALUE,
        HUE
    }

    private final Screen parent;
    private final IntConsumer onApply;
    private float hue, sat, val;
    private Drag dragging = Drag.NONE;
    private EditBox hex;
    private boolean updatingHex, badHex;
    private AccentButton use;
    private final Tooltip badHexTip = Tooltip.create(Component.translatable("curvegen.screen.use_6_hex_digits"));
    private final Map<Family, Block> preview = new EnumMap<>(Family.class);
    private int sq = 120;

    private static final int HUE_W = 12,
            GAP = 16,
            CHIP = 26,
            CHIP_H = 14,
            MARGIN = 6,
            PAD = 8,
            HEADER = 22,
            FOOTER = 30;
    private static final int POOR = 0xFFFF8098;
    private static final double[] GRADE_MAX = {3, 12, 25, Double.MAX_VALUE};
    private static final String[] GRADE_KEY = {
        "curvegen.screen.exact_match",
        "curvegen.screen.close_match",
        "curvegen.screen.fair_match",
        "curvegen.screen.poor_match"
    };
    private static final int[] GRADE_COLOUR = {0xFF5FE07A, 0xFF9BE072, 0xFFFFB84D, POOR};

    public ColorPickerScreen(Screen parent, int rgb, IntConsumer onApply) {
        super(Component.translatable("curvegen.screen.match_blocks_to_a_colour"));
        this.parent = parent;
        this.onApply = onApply;
        float[] hsv = rgbToHsv(rgb);
        hue = hsv[0];
        sat = hsv[1];
        val = hsv[2];
    }

    private int panelW() {
        return Math.min(width - 2 * MARGIN, 500);
    }

    private int panelX() {
        return (width - panelW()) / 2;
    }

    private int pitch() {
        return Math.max(16, Math.min(22, (height - 2 * MARGIN - HEADER - FOOTER) / BlockChoices.FAMILIES.length));
    }

    private int bodyH() {
        return Math.max(sq + 44, pitch() * BlockChoices.FAMILIES.length);
    }

    private int leftW() {
        return sq + 8 + HUE_W;
    }

    private int panelH() {
        return HEADER + bodyH() + FOOTER;
    }

    private int panelY() {
        return Math.max(MARGIN, (height - panelH()) / 2);
    }

    private int sqX() {
        return panelX() + PAD;
    }

    private int sqY() {
        return panelY() + HEADER;
    }

    private int hueX() {
        return sqX() + sq + 8;
    }

    private int listX() {
        return sqX() + leftW() + GAP;
    }

    @Override
    protected void init() {
        sq = Math.max(
                100,
                Math.min(
                        160,
                        Math.min(
                                pitch() * BlockChoices.FAMILIES.length - 64,
                                panelW() - 2 * PAD - GAP - 8 - HUE_W - 270)));
        int fieldX = sqX() + 26;
        hex = new EditBox(
                font,
                fieldX,
                sqY() + sq + 8,
                sqX() + leftW() - fieldX,
                20,
                Component.translatable("curvegen.screen.hex_colour"));
        hex.setTooltip(Tooltip.create(Component.translatable("curvegen.screen.hex_colour_tip")));
        hex.setMaxLength(7);
        hex.setResponder(v -> {
            if (updatingHex) return;
            String h = v.startsWith("#") ? v.substring(1) : v;
            badHex = h.length() != 6 || !h.chars().allMatch(c -> Character.digit(c, 16) >= 0);
            validateHex();
            if (badHex) return;
            float[] hsv = rgbToHsv(Integer.parseInt(h, 16));
            hue = hsv[0];
            sat = hsv[1];
            val = hsv[2];
            refreshPreview();
        });
        addRenderableWidget(hex);
        int right = panelX() + panelW() - PAD, by = panelY() + panelH() - FOOTER + 5;
        int cancelW = Math.max(60, tw(tr("curvegen.screen.cancel")) + 20);
        int useW = Math.max(60, tw(tr("curvegen.screen.use_these_blocks")) + 20);
        use = addRenderableWidget(new AccentButton(
                right - cancelW - 4 - useW,
                by,
                useW,
                Component.translatable("curvegen.screen.use_these_blocks"),
                AccentButton.PRIMARY,
                () -> {
                    onApply.accept(rgb());
                    onClose();
                }));
        addRenderableWidget(new AccentButton(
                right - cancelW,
                by,
                cancelW,
                Component.translatable("curvegen.screen.cancel"),
                AccentButton.SECONDARY,
                this::onClose));
        syncHex();
        refreshPreview();
    }

    private void validateHex() {
        hex.setTextColor(badHex ? POOR : 0xFFE0E0E0);
        use.active = !badHex;
        use.setTooltip(badHex ? badHexTip : null);
    }

    private int rgb() {
        return hsvToRgb(hue, sat, val);
    }

    private void syncHex() {
        updatingHex = true;
        hex.setValue(String.format(Locale.ROOT, "#%06X", rgb()));
        badHex = false;
        validateHex();
        updatingHex = false;
    }

    private void refreshPreview() {
        int c = rgb();
        for (Family f : BlockChoices.FAMILIES) preview.put(f, BlockChoices.closest(f, c));
    }

    @Override
    public void renderBackground(GuiGraphics ctx, int mx, int my, float delta) {
        super.renderBackground(ctx, mx, my, delta);
        NameDialogScreen.panel(ctx, panelX(), panelY(), panelW(), panelH());
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        int x0 = sqX(), y0 = sqY(), lx = listX(), right = panelX() + panelW() - PAD;
        String tip = null,
                titleText = title.getString(),
                titleShown = TwoLines.clip(font, titleText, leftW() + GAP / 2);
        ctx.drawString(font, titleShown, x0, panelY() + 8, BlockPickerScreen.TEXT);
        if (!titleShown.equals(titleText)
                && mx >= x0
                && mx < x0 + leftW() + GAP / 2
                && my >= panelY() + 6
                && my < panelY() + 18) tip = titleText;

        for (int i = 0; i < sq; i++) {
            int topC = 0xFF000000 | hsvToRgb(hue, i / (float) (sq - 1), 1f);
            ctx.fillGradient(x0 + i, y0, x0 + i + 1, y0 + sq, topC, 0xFF000000);
        }
        int hx = hueX();
        for (int j = 0; j < sq; j++)
            ctx.fill(hx, y0 + j, hx + HUE_W, y0 + j + 1, 0xFF000000 | hsvToRgb(j / (float) (sq - 1), 1f, 1f));
        ctx.renderOutline(x0 - 1, y0 - 1, sq + 2, sq + 2, BlockPickerScreen.BORDER);
        ctx.renderOutline(hx - 1, y0 - 1, HUE_W + 2, sq + 2, BlockPickerScreen.BORDER);
        int px = x0 + Math.round(sat * (sq - 1)), py = y0 + Math.round((1 - val) * (sq - 1));
        ctx.renderOutline(px - 4, py - 4, 9, 9, 0xFF000000);
        ctx.renderOutline(px - 3, py - 3, 7, 7, 0xFFFFFFFF);
        int hy = y0 + Math.round(hue * (sq - 1));
        ctx.renderOutline(hx - 1, hy - 2, HUE_W + 2, 5, 0xFF000000);
        ctx.fill(hx, hy - 1, hx + HUE_W, hy + 2, 0xFFFFFFFF);
        int sy = y0 + sq + 8;
        ctx.fill(x0 - 1, sy - 1, x0 + 21, sy + 21, BlockPickerScreen.BORDER);
        ctx.fill(x0, sy, x0 + 20, sy + 20, 0xFF000000 | rgb());
        String hint = tr(badHex ? "curvegen.screen.use_6_hex_digits" : "curvegen.screen.drag_or_type_a_colour"),
                hintShown = TwoLines.clip(font, hint, leftW());
        ctx.drawString(font, hintShown, x0, sy + 26, badHex ? POOR : BlockPickerScreen.DIM, false);
        if (!hintShown.equals(hint) && mx >= x0 && mx < x0 + leftW() && my >= sy + 24 && my < sy + 36) tip = hint;
        String noteText = tr("curvegen.screen.each_type_takes_its_closest_match");
        int ny = sy + 40, noteW = leftW(), full = font.width(noteText);
        TwoLines note = TwoLines.of(font, noteText, full <= noteW ? noteW : Math.min(noteW, full / 2 + 24));
        java.util.List<String> lines = note.lines();
        for (int i = 0; i < lines.size(); i++)
            ctx.drawString(font, lines.get(i), x0, ny + 10 * i, BlockPickerScreen.DIM, false);
        int fy = panelY() + panelH() - FOOTER + 5, legendW = use.getX() - 8 - x0 - 18;
        String legendText = tr("curvegen.screen.swatch_legend");
        TwoLines legend = sentences(legendText, legendW);
        int ly0 = fy + (legend.lines().size() == 1 ? 6 : 1);
        ctx.fill(x0 - 1, fy + 5, x0 + 13, fy + 15, BlockPickerScreen.BORDER);
        ctx.fill(x0, fy + 6, x0 + 6, fy + 14, 0xFF000000 | rgb());
        ctx.fill(x0 + 6, fy + 6, x0 + 12, fy + 14, BlockPickerScreen.TILE_HOVER);
        for (int i = 0; i < legend.lines().size(); i++)
            ctx.drawString(font, legend.lines().get(i), x0 + 18, ly0 + 10 * i, BlockPickerScreen.DIM, false);
        if (legend.cut() && mx >= x0 && mx < x0 + 18 + legendW && my >= fy && my < fy + 20) tip = legendText;

        int target = rgb(), pitch = pitch(), tile = Math.min(18, pitch - 2), ly = y0;
        int famW = 0, qualW = font.width(tr("curvegen.screen.s_percent", 100));
        for (Family f : BlockChoices.FAMILIES) famW = Math.max(famW, font.width(BlockChoices.familyName(f)));
        int chipX = right - qualW - 6 - CHIP,
                iconX = lx + famW + 10,
                nameX = iconX + tile + 6,
                nameW = chipX - 6 - nameX;
        String match = tr("curvegen.screen.match");
        int hy0 = panelY() + 8;
        String typeText = tr("curvegen.screen.type"), blocksText = tr("curvegen.screen.closest_blocks");
        int typeW = iconX - lx - 4, blocksW = right - font.width(match) - 8 - iconX;
        String typeShown = TwoLines.clip(font, typeText, typeW), blocksShown = TwoLines.clip(font, blocksText, blocksW);
        ctx.drawString(font, typeShown, lx, hy0, BlockPickerScreen.DIM, false);
        ctx.drawString(font, blocksShown, iconX, hy0, BlockPickerScreen.DIM, false);
        if (my >= hy0 - 2 && my < hy0 + 10) {
            if (!typeShown.equals(typeText) && mx >= lx && mx < lx + typeW) tip = typeText;
            else if (!blocksShown.equals(blocksText) && mx >= iconX && mx < iconX + blocksW) tip = blocksText;
        }
        ctx.drawString(font, match, right - font.width(match), hy0, BlockPickerScreen.DIM, false);
        String clipped = tip;
        for (Family f : BlockChoices.FAMILIES) {
            Block b = preview.get(f);
            if (b == null) continue;
            int ty = ly + (pitch - tile) / 2, textY = ly + (pitch - 8) / 2;
            ctx.drawString(font, BlockChoices.familyName(f), lx, textY, BlockPickerScreen.SECONDARY, false);
            ctx.fill(iconX, ty, iconX + tile, ty + tile, BlockPickerScreen.TILE);
            ctx.renderItem(new ItemStack(b), iconX + (tile - 16) / 2, ty + (tile - 16) / 2);
            String name = b.getName().getString(), shown = TwoLines.clip(font, name, nameW);
            ctx.drawString(font, shown, nameX, textY, BlockPickerScreen.TEXT, false);
            double d = ColorIndex.distance(ColorIndex.of(b), target);
            int chipH = Math.min(CHIP_H, pitch - 4), cy = ly + (pitch - chipH) / 2;
            ctx.fill(chipX - 1, cy - 1, chipX + CHIP + 1, cy + chipH + 1, BlockPickerScreen.BORDER);
            ctx.fill(chipX, cy, chipX + CHIP / 2, cy + chipH, 0xFF000000 | target);
            ctx.fill(chipX + CHIP / 2, cy, chipX + CHIP, cy + chipH, 0xFF000000 | ColorIndex.of(b));
            int g = 0;
            while (d > GRADE_MAX[g]) g++;
            String q = tr("curvegen.screen.s_percent", (int) Math.round(Math.max(0, 100 - d)));
            ctx.drawString(font, q, right - font.width(q), textY, gradeColour(g, d), false);
            if (mx >= right - qualW && mx < right && my >= ly && my < ly + pitch) clipped = tr(GRADE_KEY[g]);
            else if (mx >= chipX && mx < chipX + CHIP && my >= ly && my < ly + pitch)
                clipped = tr("curvegen.screen.target_and_block_colours");
            else if (!shown.equals(name) && mx >= nameX && mx < nameX + nameW && my >= ly && my < ly + pitch)
                clipped = name;
            ly += pitch;
        }
        if (note.cut() && mx >= x0 && mx < x0 + noteW && my >= ny - 2 && my < ny + 20)
            clipped = tr("curvegen.screen.each_type_takes_its_closest_match");
        if (clipped != null) ctx.setTooltipForNextFrame(font, Component.literal(clipped), mx, my);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        double mx = event.x(), my = event.y();
        if (super.mouseClicked(event, doubled)) return true;
        if (inRect(mx, my, sqX(), sqY(), sq, sq)) {
            dragging = Drag.SATURATION_VALUE;
            pick(mx, my);
            return true;
        }
        if (inRect(mx, my, hueX() - 3, sqY(), HUE_W + 6, sq)) {
            dragging = Drag.HUE;
            pick(mx, my);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        double mx = event.x(), my = event.y();
        if (dragging != Drag.NONE) {
            pick(mx, my);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != Drag.NONE) {
            dragging = Drag.NONE;
            refreshPreview();
        }
        return super.mouseReleased(event);
    }

    private void pick(double mx, double my) {
        if (dragging == Drag.SATURATION_VALUE) {
            sat = clamp01((float) (mx - sqX()) / (sq - 1));
            val = 1 - clamp01((float) (my - sqY()) / (sq - 1));
        } else if (dragging == Drag.HUE) {
            hue = Math.min(0.999f, clamp01((float) (my - sqY()) / (sq - 1)));
        }
        syncHex();
        refreshPreview();
    }

    private TwoLines sentences(String text, int width) {
        if (font.width(text) <= width) return new TwoLines(java.util.List.of(text), false);
        int at = text.indexOf(". ");
        int end = at >= 0 ? at + 1 : text.indexOf('。') + 1;
        if (end > 0 && end < text.length()) {
            String first = text.substring(0, end).strip(),
                    second = text.substring(end).strip();
            if (font.width(first) <= width && font.width(second) <= width)
                return new TwoLines(java.util.List.of(first, second), false);
        }
        return TwoLines.of(font, text, width);
    }

    private static int gradeColour(int g, double d) {
        if (g != 1) return GRADE_COLOUR[g];
        float t = (float) ((d - GRADE_MAX[0]) / (GRADE_MAX[1] - GRADE_MAX[0]));
        return 0xFF000000
                | Math.round(0x5F + t * (0xD8 - 0x5F)) << 16
                | 0xE0 << 8
                | Math.round(0x7A + t * (0x6A - 0x7A));
    }

    private static boolean inRect(double x, double y, int rx, int ry, int w, int h) {
        return x >= rx && x < rx + w && y >= ry && y < ry + h;
    }

    private static float clamp01(float v) {
        return Math.max(0, Math.min(1, v));
    }

    static int hsvToRgb(float h, float s, float v) {
        float r, g, b;
        int i = (int) Math.floor(h * 6);
        float f = h * 6 - i, p = v * (1 - s), q = v * (1 - f * s), t = v * (1 - (1 - f) * s);
        switch (((i % 6) + 6) % 6) {
            case 0 -> {
                r = v;
                g = t;
                b = p;
            }
            case 1 -> {
                r = q;
                g = v;
                b = p;
            }
            case 2 -> {
                r = p;
                g = v;
                b = t;
            }
            case 3 -> {
                r = p;
                g = q;
                b = v;
            }
            case 4 -> {
                r = t;
                g = p;
                b = v;
            }
            default -> {
                r = v;
                g = p;
                b = q;
            }
        }
        return (Math.round(r * 255) << 16) | (Math.round(g * 255) << 8) | Math.round(b * 255);
    }

    static float[] rgbToHsv(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min, h;
        if (d == 0) h = 0;
        else if (max == r) h = ((g - b) / d) % 6;
        else if (max == g) h = (b - r) / d + 2;
        else h = (r - g) / d + 4;
        h /= 6;
        if (h < 0) h += 1;
        return new float[] {h, max == 0 ? 0 : d / max, max};
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
