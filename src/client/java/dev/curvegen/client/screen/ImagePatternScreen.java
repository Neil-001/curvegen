package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import dev.curvegen.client.ImageFile;
import dev.curvegen.client.PatternStore;
import dev.curvegen.core.paint.ImagePattern;
import dev.curvegen.core.paint.Pattern;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

class ImagePatternScreen extends ControlScreen {
    private static final int W = 324, PREVIEW = 120;
    private final PatternLibraryScreen parent;
    private final ImageFile image;
    private final String initialName;
    private final Consumer<Pattern> onSaved;
    private final int maxWidth;
    private int cells;
    private EditBox name, widthField;
    private AbstractButton save;
    private String note;
    private Pattern preview;
    private int previewCells;
    private boolean noteOk;
    private final NameDialogScreen.Held held = new NameDialogScreen.Held();

    ImagePatternScreen(PatternLibraryScreen parent, ImageFile image, String name, Consumer<Pattern> onSaved) {
        super(Component.translatable("curvegen.image.title"));
        this.parent = parent;
        this.image = image;
        this.initialName = name;
        this.onSaved = onSaved;
        maxWidth = ImagePattern.maxWidth(image.width, image.height);
        cells = Math.min(maxWidth, Math.min(image.width, 64));
    }

    private int w() {
        return Math.min(W, width - 12);
    }

    private int x0() {
        return (width - w()) / 2;
    }

    private int previewH() {
        return Math.max(1, PREVIEW * image.height / Math.max(image.width, image.height));
    }

    private int h() {
        return Math.max(180, 76 + previewH());
    }

    private int y0() {
        return (height - h()) / 2;
    }

    private int top() {
        return y0() + NameDialogScreen.HEADER + 8;
    }

    private int colX() {
        return x0() + 20 + PREVIEW;
    }

    private int colW() {
        return w() - 30 - PREVIEW;
    }

    @Override
    protected void init() {
        NameDialogScreen.prepareParent(parent, width, height);
        held.open();
        int x = colX(), y = top() + 10;
        String text = name != null ? name.getValue() : initialName;
        name = new EditBox(font, x, y, colW(), 20, Component.translatable("curvegen.screen.name"));
        name.setMaxLength(80);
        name.setValue(text);
        name.setCursorPosition(text.length());
        name.setHighlightPos(0);
        name.setResponder(unused -> refresh());
        addRenderableWidget(name);

        int fw = 56;
        widthField = spin(
                x + colW() - fw,
                y + 26,
                fw,
                20,
                String.valueOf(cells),
                v -> {
                    try {
                        cells = Integer.parseInt(v.trim());
                    } catch (NumberFormatException ignored) {
                        cells = -1;
                    }
                    refresh();
                },
                () -> cells,
                1,
                1,
                maxWidth,
                () -> true,
                true);
        fieldTip(widthField, Tooltip.create(Component.translatable("curvegen.image.width_tip", maxWidth, Pattern.MAX)));

        int pad = NameDialogScreen.PAD, by = y0() + h() - 20 - pad, bw = (w() - 2 * pad - 6) / 2, bx = x0() + pad;
        save = new AccentButton(
                bx, by, bw, Component.translatable("curvegen.screen.save"), AccentButton.PRIMARY, this::submit);
        addRenderableWidget(save);
        addRenderableWidget(new AccentButton(
                bx + bw + 6,
                by,
                bw,
                Component.translatable("curvegen.screen.cancel"),
                AccentButton.SECONDARY,
                this::onClose));
        refresh();
    }

    @Override
    protected void setInitialFocus() {
        setInitialFocus(name);
    }

    private boolean widthOk() {
        return cells >= 1 && cells <= maxWidth;
    }

    private void refresh() {
        String n = name.getValue().trim();
        boolean taken = !n.isEmpty() && PatternStore.find(n) != null;
        note = n.isEmpty()
                ? tr("curvegen.capture.type_a_name")
                : !widthOk()
                        ? tr("curvegen.image.width_range", maxWidth)
                        : taken ? tr("curvegen.capture.name_taken") : null;
        noteOk = taken && widthOk();
        if (widthOk() && cells != previewCells) {
            preview = image.pattern(initialName, cells);
            previewCells = cells;
        }
        save.active = !n.isEmpty() && widthOk();
        save.setTooltip(save.active ? null : Tooltip.create(Component.literal(note)));
        save.setMessage(Component.translatable(taken ? "curvegen.capture.replace" : "curvegen.screen.save"));
    }

    private static void drawFitted(GuiGraphics ctx, Pattern p, int x, int y, int w, int h) {
        double scale = Math.min((double) w / p.width, (double) h / p.height);
        int dw = Math.max(1, (int) Math.round(p.width * scale)), dh = Math.max(1, (int) Math.round(p.height * scale));
        int ox = x + (w - dw) / 2, oy = y + (h - dh) / 2;
        int[] colour = new int[p.paletteSize()];
        for (int k = 0; k < colour.length; k++) colour[k] = PatternLibraryScreen.colour(p.cell(k));
        for (int r = 0; r < p.height; r++)
            for (int c = 0; c < p.width; c++) {
                int argb = colour[p.at(c, p.height - 1 - r)];
                if (argb != 0)
                    ctx.fill(
                            ox + c * dw / p.width,
                            oy + r * dh / p.height,
                            ox + (c + 1) * dw / p.width,
                            oy + (r + 1) * dh / p.height,
                            argb);
            }
    }

    private void submit() {
        if (!save.active) return;
        Pattern p = image.pattern(name.getValue().trim(), cells);
        minecraft.setScreen(parent);
        onSaved.accept(p == null ? null : PatternStore.save(p).pattern);
    }

    @Override
    public boolean keyPressed(int key, int scancode, int modifiers) {
        if (held.repeat(key)) return true;
        if (MixChooserScreen.confirms(this, key)) {
            submit();
            return true;
        }
        return super.keyPressed(key, scancode, modifiers);
    }

    @Override
    public boolean keyReleased(int key, int scancode, int modifiers) {
        held.release(key);
        return super.keyReleased(key, scancode, modifiers);
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        int x = x0(), y = top(), cx = colX();
        NameDialogScreen.frame(
                ctx, mx, my, delta, parent, font, width, height, x, y0(), w(), h(), title, NameDialogScreen.BAND);
        int px = x + 10, py = y + 10;
        ctx.drawString(font, tr("curvegen.screen.preview"), px, y, PatternLibraryScreen.MUTED, false);
        int n = Math.max(image.width, image.height), dw = Math.max(1, PREVIEW * image.width / n), dh = previewH();
        int fx = px + (PREVIEW - dw) / 2, fy = py;
        ctx.fill(fx - 1, fy - 1, fx + dw + 1, fy + dh + 1, 0x40FFFFFF);
        ctx.fill(fx, fy, fx + dw, fy + dh, PreviewTexture.BG);
        if (widthOk() && preview != null) drawFitted(ctx, preview, fx, fy, dw, dh);
        ctx.drawString(font, tr("curvegen.screen.name"), cx, y, PatternLibraryScreen.MUTED, false);
        int fieldX = widthField.getX();
        String tip =
                line(ctx, tr("curvegen.image.width"), cx, y + 42, fieldX - cx - 6, PatternLibraryScreen.TEXT, mx, my);
        if (widthOk()) {
            String size = tr("curvegen.image.size", cells, ImagePattern.heightFor(image.width, image.height, cells));
            tip = first(tip, line(ctx, size, cx, y + 66, colW(), PatternLibraryScreen.MUTED, mx, my));
        }
        tip = first(
                tip,
                line(
                        ctx,
                        tr("curvegen.image.source", image.width, image.height),
                        cx,
                        y + 78,
                        colW(),
                        PatternLibraryScreen.MUTED,
                        mx,
                        my));
        String shown = note != null ? note : tr("curvegen.image.hint");
        TwoLines two = TwoLines.of(font, shown, colW());
        int colour = note == null ? PatternLibraryScreen.MUTED : noteOk ? 0xFFE0C07A : PatternLibraryScreen.ERROR;
        for (int k = 0; k < two.lines().size(); k++)
            ctx.drawString(font, two.lines().get(k), cx, y + 92 + 10 * k, colour, false);
        if (two.cut() && mx >= cx && mx < cx + colW() && my >= y + 91 && my < y + 112) tip = first(tip, shown);
        super.render(ctx, mx, my, delta);
        ctx.pose().popPose();
        if (tip != null) setTooltipForNextRenderPass(font.split(Component.literal(tip), 220));
    }

    private String line(GuiGraphics ctx, String text, int x, int y, int w, int colour, int mx, int my) {
        String shown = TwoLines.clip(font, text, w);
        ctx.drawString(font, shown, x, y, colour, false);
        return !shown.equals(text) && mx >= x && mx < x + w && my >= y - 1 && my < y + 9 ? text : null;
    }

    private static String first(String a, String b) {
        return a != null ? a : b;
    }

    @Override
    public void renderBackground(GuiGraphics ctx, int mx, int my, float delta) {}

    @Override
    public void removed() {
        image.close();
        super.removed();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return parent.isPauseScreen();
    }
}
