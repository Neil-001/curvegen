package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

public class NameDialogScreen extends Screen {
    public record Check(boolean allowed, String confirmLabel, String note) {}

    private final Screen parent;
    private final String initial;
    private final Function<String, Check> check;
    private final BiConsumer<String, Boolean> onConfirm;
    private final String optionLabel, optionTip;
    private boolean option = true, requireChange, unchanged;
    private EditBox field;
    private AccentButton confirm;
    private Check state;

    static final int W = 284, PAD = 10, HEADER = 22;
    static final int FRAME = 0xFF5A6472, BODY = 0xFF1F252C, BAND = 0xFF2A323B;
    static final int NOTE = 0xFF9AA5B3, WARN = 0xFFE0C07A, ERROR = 0xFFFF8098;
    private static final int OPTION_H = 26, OPTION_W = 72;

    public NameDialogScreen(Screen parent, String title, String initial, Function<String, Check> check, Consumer<String> onConfirm) {
        this(parent, title, initial, check, null, null, (name, _) -> onConfirm.accept(name));
    }

    public NameDialogScreen(Screen parent, String title, String initial, Function<String, Check> check,
                            String optionLabel, String optionTip, BiConsumer<String, Boolean> onConfirm) {
        super(Component.literal(title));
        this.parent = parent; this.initial = initial; this.check = check; this.onConfirm = onConfirm;
        this.optionLabel = optionLabel; this.optionTip = optionTip;
    }

    /** Greys out the confirm button while the name still matches the initial one, as for a rename. */
    public NameDialogScreen requireChange() {
        requireChange = true;
        return this;
    }

    private int h() { return HEADER + 74 + (optionLabel != null ? OPTION_H : 0); }
    private int x0() { return (width - W) / 2; }
    private int y0() { return (height - h()) / 2; }
    private int fieldY() { return y0() + HEADER + 8; }

    /** Keeps the explicit initial focus; vanilla would otherwise tab past it after keyboard input. */
    @Override
    protected void setInitialFocus() { }

    @Override
    protected void init() {
        // The parent stays focused under the modal and would draw its focused widget's tooltip.
        if (parent != null) parent.clearFocus();
        int x = x0() + PAD, y = fieldY();
        String text = field != null ? field.getValue() : initial;
        field = new EditBox(font, x, y, W - 2 * PAD, 20, title);
        field.setMaxLength(80);
        field.setValue(text);
        field.setCursorPosition(0);
        field.setHighlightPos(text.length());
        field.setResponder(_ -> refresh());
        addRenderableWidget(field);
        setInitialFocus(field);
        if (optionLabel != null) {
            String optTip = optionTip;
            CycleButton<Boolean> opt = CycleButton.onOffBuilder(option).displayOnlyValue()
                    .withTooltip(_ -> optTip == null ? null : Tooltip.create(Component.literal(optTip)))
                    .create(x0() + W - PAD - OPTION_W, y + 36, OPTION_W, 20, Component.literal(optionLabel), (_, v) -> option = v);
            addRenderableWidget(opt);
        }
        int by = y0() + h() - 20 - PAD, bw = (W - 2 * PAD - 6) / 2;
        confirm = new AccentButton(x, by, bw, Component.translatable("curvegen.screen.save"), AccentButton.PRIMARY, this::submit);
        addRenderableWidget(confirm);
        addRenderableWidget(Button.builder(Component.translatable("curvegen.screen.cancel"), _ -> onClose()).bounds(x + bw + 6, by, bw, 20).build());
        refresh();
    }

    private void refresh() {
        String name = field.getValue().trim();
        state = check.apply(name);
        unchanged = requireChange && name.equals(initial.trim());
        if (unchanged) state = new Check(false, state.confirmLabel(), tr("curvegen.screen.type_a_different_name_to_rename"));
        confirm.active = state.allowed();
        confirm.setMessage(Component.literal(state.confirmLabel()));
        // The note line can clip in longer languages, so the button always carries the full note.
        confirm.setTooltip(state.note() == null ? null : Tooltip.create(Component.literal(state.note())));
    }

    private void submit() {
        if (!state.allowed()) return;
        minecraft.gui.setScreen(parent);
        onConfirm.accept(field.getValue().trim(), option);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // Enter on a button or the option should press it, not submit the dialog.
        if (event.isConfirmation() && (getFocused() == null || getFocused() == field)) {
            // A field reached by arrow keys isn't editing yet, and Enter starts editing it first.
            if (getFocused() == field && field.keyPressed(event)) return true;
            submit();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        frame(ctx, parent, font, width, height, x0(), y0(), W, h(), title, BAND);
        // An unchanged rename keeps the usual hint; the greyed button's tooltip says why it is off.
        boolean hint = state == null || state.note() == null || unchanged;
        String note = hint ? tr("curvegen.screen.enter_confirms_esc_cancels") : state.note();
        int color = hint ? NOTE : state.allowed() ? WARN : ERROR;
        ctx.text(font, font.plainSubstrByWidth(note, W - 2 * PAD), x0() + PAD, fieldY() + 24, color, false);
        if (optionLabel != null)
            ctx.text(font, font.plainSubstrByWidth(optionLabel, W - 3 * PAD - OPTION_W), x0() + PAD, fieldY() + 42, 0xFFC8CED6, false);
        for (var d : children()) if (d instanceof Renderable r) r.extractRenderState(ctx);
    }

    /** Draws the parent screen dimmed behind a modal panel with a title band, and starts the modal's stratum. */
    static void frame(GuiGraphicsExtractor ctx, Screen parent, Font font, int width, int height, int x, int y, int w, int h, Component title, int band) {
        if (parent != null) {
            ctx.extractWithoutMouse(() -> {
                parent.extractBackground(ctx);
                parent.extractRenderState(ctx);
            });
            ctx.nextStratum();
        }
        ctx.fill(0, 0, width, height, 0xA0000000);
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, FRAME);
        ctx.fill(x, y, x + w, y + h, BODY);
        ctx.fill(x, y, x + w, y + HEADER, band);
        ctx.fill(x, y + HEADER, x + w, y + HEADER + 1, FRAME);
        ctx.text(font, font.plainSubstrByWidth(title.getString(), w - 2 * PAD), x + PAD, y + (HEADER - 8) / 2 + 1, 0xFFFFFFFF, false);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx) { }

    @Override
    public void onClose() { minecraft.gui.setScreen(parent); }
}
