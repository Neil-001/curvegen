package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import com.mojang.blaze3d.platform.InputConstants;
import dev.curvegen.core.edit.Stepper;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.UnaryOperator;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public class InputScreen extends ControlScreen {
    private final String initial;
    private final int wantW;
    private final boolean number;
    private final UnaryOperator<String> check;
    private final Consumer<String> onConfirm;
    /** The allowed values of a number box, shown under its field; null for a text box. */
    private final Range range;
    private EditBox field;
    private Button minus, plus;
    private Tooltip decrease, increase, atMin, atMax;
    private Button apply, cancel;
    private String problem;
    private KeyMapping held;

    private record Range(boolean whole, double min, double max, String text) {}

    private static final int HINT_COLOUR = 0xFF9AA5B3, ERROR = 0xFFFF8098, SELECTION = 0xFF41618C, STEP_W = 20, LINE = 12, TOP = 46;
    private static final String HINT = "curvegen.screen.enter_to_apply_escape_to_cancel";

    private InputScreen(String title, String initial, int wantW, Range range, UnaryOperator<String> check, Consumer<String> onConfirm) {
        super(Component.literal(title));
        this.initial = initial; this.wantW = wantW; this.number = range != null; this.range = range; this.check = check; this.onConfirm = onConfirm;
    }

    public static InputScreen number(String title, String initial, boolean whole, double min, double max, DoubleConsumer onConfirm) {
        String text = tr(whole ? "curvegen.screen.a_whole_number_from_s_to_s" : "curvegen.screen.a_number_from_s_to_s", fmt(min), fmt(max));
        return new InputScreen(title, initial, 150, new Range(whole, min, max, text), v -> problem(v, whole, min, max),
                v -> onConfirm.accept(parse(v, whole, min, max)));
    }

    private static String problem(String text, boolean whole, double min, double max) {
        double v;
        try {
            v = Double.parseDouble(text.trim().replace(',', '.'));
        } catch (NumberFormatException _) {
            return tr("curvegen.screen.enter_a_number");
        }
        if (!Double.isFinite(v)) return tr("curvegen.screen.enter_a_number");
        // The message repeats what was typed, which formatting the parsed value could round or saturate.
        if (v > max) return tr("curvegen.screen.s_is_more_than_s", text.trim(), fmt(max));
        if (v < min) return tr("curvegen.screen.s_is_less_than_s", text.trim(), fmt(min));
        if (whole && v != Math.rint(v)) return tr("curvegen.screen.use_a_whole_number");
        return null;
    }

    public InputScreen ignoring(KeyMapping key) {
        held = key;
        return this;
    }

    public static InputScreen text(String title, String initial, UnaryOperator<String> check, Consumer<String> onConfirm) {
        return new InputScreen(title, initial, 300, null, check, onConfirm);
    }

    private static Double parse(String text, boolean whole, double min, double max) {
        try {
            double v = Double.parseDouble(text.trim().replace(',', '.'));
            return Double.isFinite(v) && v >= min && v <= max && (!whole || v == Math.rint(v)) ? v : null;
        } catch (NumberFormatException _) {
            return null;
        }
    }

    public static String fmt(double v) {
        if (v == Math.rint(v)) return String.valueOf((long) v);
        return String.format(java.util.Locale.ROOT, "%.4f", v).replaceAll("0+$", "");
    }

    /**
     * The note lines under the field: a problem in place of a number's range, so the buttons stay put while typing,
     * then the key hint unless it sits beside the buttons.
     */
    private java.util.List<String> notes(int width) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        if (problem != null) lines.addAll(TwoLines.of(font, problem, width).lines());
        else if (number) lines.add(range.text);
        if (!hintBesideButtons()) lines.add(hint());
        return lines;
    }
    /** Enter does nothing while the value has a problem, so the hint then offers only Escape. */
    private String hint() { return tr(problem == null ? HINT : "curvegen.screen.escape_to_cancel"); }
    /** A text box's key hint shares the button row when it fits; a number box stays narrow, so its hint has a line. */
    private boolean hintBesideButtons() {
        return !number && font.width(hint()) + 8 + buttonsW() <= w() - 16;
    }
    private int buttonsW() { return tw(tr("curvegen.screen.apply")) + tw(tr("curvegen.screen.cancel")) + 2 * 20 + 4; }
    private int buttonsY() { return y0() + TOP + LINE * notes(w() - 16).size() + 2; }
    private int h() { return buttonsY() + 28 - y0(); }
    private int w() {
        int text = Math.max(font.width(title), font.width(tr(HINT)));
        // Room for a typed value a digit longer than the limit, so a typical error keeps a margin.
        if (number) text = Math.max(text, Math.max(font.width(range.text), Math.max(font.width(tr("curvegen.screen.s_is_more_than_s", fmt(range.max) + "0", fmt(range.max))), font.width(tr("curvegen.screen.s_is_less_than_s", fmt(range.min) + "0", fmt(range.min))))));
        int buttons = buttonsW();
        return Math.min(width - 12, Math.max(wantW, Math.max(text, buttons) + 16));
    }
    private int x0() { return (width - w()) / 2; }
    /** The panel grows downwards with its notes, so the field stays put. */
    private int y0() { return (height - 112) / 2; }

    @Override
    protected void init() {
        String text = field != null ? field.getValue() : initial;
        int step = number ? STEP_W + 2 : 0;
        field = new EditBox(font, x0() + 8 + step, y0() + 20, w() - 16 - 2 * step, 20, title);
        field.setMaxLength(256);
        field.setValue(text);
        field.setCursorPosition(0);
        field.setHighlightPos(text.length());
        field.setInvertHighlightedTextColor(false);
        field.setResponder(v -> {
            problem = check.apply(v);
            field.setTextColor(problem != null ? ERROR : 0xFFE0E0E0);
        });
        addRenderableWidget(field);
        if (number) {
            decrease = Tooltip.create(Component.translatable("curvegen.screen.decrease"));
            increase = Tooltip.create(Component.translatable("curvegen.screen.increase"));
            atMin = Tooltip.create(Component.translatable("curvegen.screen.already_at_the_minimum_s", fmt(range.min)));
            atMax = Tooltip.create(Component.translatable("curvegen.screen.already_at_the_maximum_s", fmt(range.max)));
            minus = addRenderableWidget(Button.builder(Component.literal("-"), _ -> nudge(-1))
                    .bounds(x0() + 8, field.getY(), STEP_W, 20).tooltip(decrease).build());
            plus = addRenderableWidget(Button.builder(Component.literal("+"), _ -> nudge(1))
                    .bounds(field.getRight() + 2, field.getY(), STEP_W, 20).tooltip(increase).build());
        }
        int right = x0() + w() - 8, cancelW = tw(tr("curvegen.screen.cancel")) + 20, applyW = tw(tr("curvegen.screen.apply")) + 20;
        cancel = addRenderableWidget(Button.builder(Component.translatable("curvegen.screen.cancel"), _ -> onClose())
                .bounds(right - cancelW, 0, cancelW, 20).build());
        apply = addRenderableWidget(Button.builder(Component.translatable("curvegen.screen.apply"), _ -> submit())
                .bounds(right - cancelW - 4 - applyW, 0, applyW, 20).build());
        problem = check.apply(text);
        field.setTextColor(problem != null ? ERROR : 0xFFE0E0E0);
    }

    /** Vanilla's keyboard opening would move the focus to the first widget, so the field keeps it here. */
    @Override
    protected void setInitialFocus() { setInitialFocus(field); }

    private void nudge(int dir) {
        write(field, Stepper.step(current(), dir * (range.whole ? 1 : 0.1), range.min, range.max), range.whole);
    }

    /** The wheel steps the value anywhere along the row of the field and its step buttons. */
    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (number && v != 0 && mx >= minus.getX() && mx < plus.getRight() && my >= field.getY() && my < field.getBottom()) {
            nudge(v > 0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        boolean used = super.mouseClicked(event, doubled);
        // Clicking a step button would focus it, but typing should still reach the field.
        if (number && (getFocused() == minus || getFocused() == plus)) setFocused(field);
        return used;
    }

    /** The typed value for the step buttons to start from, kept within the range when it is out of range or unreadable. */
    private double current() {
        try {
            double v = Double.parseDouble(field.getValue().trim().replace(',', '.'));
            if (Double.isFinite(v)) return Math.max(range.min, Math.min(range.max, v));
        } catch (NumberFormatException _) { }
        return Math.max(range.min, Math.min(range.max, 0));
    }

    private void submit() {
        if (problem != null) return;
        String value = field.getValue();
        minecraft.gui.setScreen(null);
        onConfirm.accept(value);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (held != null && held.matches(event)) return true;
        // Enter and the arrows belong to the field; a button reached with Tab handles its own keys.
        boolean onField = getFocused() == null || getFocused() == field;
        if (onField && event.isConfirmation()) { submit(); return true; }
        if (onField && number && (event.isUp() || event.isDown())) { nudge(event.isUp() ? 1 : -1); return true; }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (held != null && held.matches(event)) held = null;
        return super.keyReleased(event);
    }

    @Override
    public void tick() {
        if (held == null) return;
        InputConstants.Key key = InputConstants.getKey(held.saveString());
        if (key.getType() != InputConstants.Type.KEYBOARD || !InputConstants.isKeyDown(key.getValue())) held = null;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (held != null || number && "0123456789.,-".indexOf(event.codepoint()) < 0) return true;
        return super.charTyped(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        int x = x0(), y = y0(), w = w(), by = buttonsY();
        apply.setY(by);
        cancel.setY(by);
        apply.active = problem == null;
        apply.setTooltip(problem == null ? null : Tooltip.create(Component.literal(problem)));
        if (number) {
            double v = current();
            plus.active = v < range.max - 1e-9;
            minus.active = v > range.min + 1e-9;
            plus.setTooltip(plus.active ? increase : atMax);
            minus.setTooltip(minus.active ? decrease : atMin);
        }
        BlockPickerScreen.panel(ctx, x, y, w, h());
        ctx.text(font, font.plainSubstrByWidth(title.getString(), w - 16), x + 8, y + 7, 0xFFFFFFFF);
        super.extractRenderState(ctx);
        selection(ctx);
        BlockPickerScreen.primary(ctx, apply);
        if (problem != null) ctx.outline(field.getX() - 1, field.getY() - 1, field.getWidth() + 2, field.getHeight() + 2, ERROR);
        if (hintBesideButtons()) ctx.text(font, hint(), x + 8, by + 6, HINT_COLOUR, false);
        java.util.List<String> notes = notes(w - 16);
        for (int i = 0; i < notes.size(); i++) {
            String line = notes.get(i);
            boolean error = problem != null && i < TwoLines.of(font, problem, w - 16).lines().size();
            ctx.text(font, font.plainSubstrByWidth(line, w - 16), x + 8, y + TOP + i * LINE, error ? ERROR : HINT_COLOUR, false);
        }
        if (problem != null && TwoLines.of(font, problem, w - 16).cut()) {
            int mx = ctx.mouseX(), my = ctx.mouseY();
            if (mx >= x && mx < x + w && my >= y + TOP - 2 && my < by)
                ctx.setTooltipForNextFrame(font, Component.literal(problem), mx, my);
        }
    }

    /**
     * Repaints the box's whole-value selection, which opens selected, in the panel's palette instead of the
     * stock saturated blue. Partial selections and scrolled text keep the stock look.
     */
    private void selection(GuiGraphicsExtractor ctx) {
        String value = field.getValue();
        if (!field.isFocused() || value.isEmpty() || !field.getHighlighted().equals(value) || font.width(value) > field.getInnerWidth()) return;
        // getScreenX leaves out the 4-pixel text inset of a bordered box.
        int x0 = field.getScreenX(0) + 4, x1 = field.getScreenX(value.length()) + 4, ty = field.getY() + (field.getHeight() - 8) / 2;
        ctx.fill(x0 - 1, ty - 2, x1 + 1, ty + 10, SELECTION);
        ctx.text(font, value, x0, ty, problem != null ? ERROR : 0xFFFFFFFF);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx) { }

    @Override
    public boolean isPauseScreen() { return false; }
}
