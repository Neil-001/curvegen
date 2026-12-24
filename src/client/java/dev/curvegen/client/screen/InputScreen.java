package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;
import static dev.curvegen.client.screen.NameDialogScreen.ERROR;
import static dev.curvegen.client.screen.NameDialogScreen.HEADER;
import static dev.curvegen.client.screen.NameDialogScreen.NOTE;
import static dev.curvegen.client.screen.NameDialogScreen.PAD;

import com.mojang.blaze3d.platform.InputConstants;
import dev.curvegen.core.edit.Option;
import dev.curvegen.core.edit.Stepper;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.UnaryOperator;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.joml.Vector2i;

public class InputScreen extends ControlScreen {
    private static final int STEP_W = 20, LINE = 10;
    private static final int HEIGHT = HEADER + 8 + 20 + 4 + 3 * LINE + 6 + 20 + PAD;

    private final String initial, hint;
    private final UnaryOperator<String> check;
    private final Consumer<String> onConfirm;
    private final Range range;
    private EditBox field;
    private Button minus, plus;
    private Tooltip decrease, increase, atMin, atMax;
    private AccentButton apply;
    private String problem;
    private TwoLines notes;
    private KeyMapping held;

    private record Range(boolean whole, double min, double max, Option.Number option) {
        boolean circular() {
            return option != null && option.round();
        }

        double stepped(double value, int dir) {
            return option == null ? Stepper.step(value, dir * (whole ? 1 : 0.1), min, max) : option.stepped(value, dir);
        }
    }

    private InputScreen(
            String title,
            String initial,
            String hint,
            Range range,
            UnaryOperator<String> check,
            Consumer<String> onConfirm) {
        super(Component.literal(title));
        this.initial = initial;
        this.hint = hint;
        this.range = range;
        this.check = check;
        this.onConfirm = onConfirm;
    }

    public static InputScreen number(
            String title, String initial, boolean whole, double min, double max, DoubleConsumer onConfirm) {
        return number(title, initial, new Range(whole, min, max, null), onConfirm);
    }

    public static InputScreen number(String title, Option.Number option, DoubleConsumer onConfirm) {
        return number(
                title,
                fmt(option.get().getAsDouble()),
                new Range(option.whole(), option.min(), option.max(), option),
                onConfirm);
    }

    private static InputScreen number(String title, String initial, Range range, DoubleConsumer onConfirm) {
        String hint = tr(
                range.whole ? "curvegen.screen.a_whole_number_from_s_to_s" : "curvegen.screen.a_number_from_s_to_s",
                fmt(range.min),
                fmt(range.max));
        return new InputScreen(title, initial, hint, range, v -> problem(v, range), v -> onConfirm.accept(parse(v)));
    }

    private static double parse(String text) {
        try {
            return Double.parseDouble(text.trim().replace(',', '.'));
        } catch (NumberFormatException _) {
            return Double.NaN;
        }
    }

    private static String problem(String text, Range range) {
        double v = parse(text);
        if (!Double.isFinite(v)) return tr("curvegen.screen.enter_a_number");
        if (v > range.max) return tr("curvegen.screen.s_is_more_than_s", text.trim(), fmt(range.max));
        if (v < range.min) return tr("curvegen.screen.s_is_less_than_s", text.trim(), fmt(range.min));
        if (range.whole && v != Math.rint(v)) return tr("curvegen.screen.use_a_whole_number");
        return null;
    }

    public InputScreen ignoring(KeyMapping key) {
        InputConstants.Key k = InputConstants.getKey(key.saveString());
        held = k.getType() == InputConstants.Type.MOUSE
                        || k.getType() == InputConstants.Type.KEYSYM
                                && !InputConstants.isKeyDown(
                                        Minecraft.getInstance().getWindow(), k.getValue())
                ? null
                : key;
        return this;
    }

    public static InputScreen text(
            String title, String initial, UnaryOperator<String> check, Consumer<String> onConfirm) {
        return text(title, initial, null, check, onConfirm);
    }

    public static InputScreen text(
            String title, String initial, String hint, UnaryOperator<String> check, Consumer<String> onConfirm) {
        return new InputScreen(title, initial, hint, null, check, onConfirm);
    }

    public static String fmt(double v) {
        if (v == Math.rint(v)) return String.valueOf((long) v);
        return String.format(java.util.Locale.ROOT, "%.4f", v)
                .replaceAll("0+$", "")
                .replaceAll("\\.$", "");
    }

    private int w() {
        return Math.min(width - 12, range == null ? 300 : NameDialogScreen.W);
    }

    private int x0() {
        return (width - w()) / 2;
    }

    private int y0() {
        return (height - HEIGHT) / 2;
    }

    @Override
    protected void init() {
        String text = field != null ? field.getValue() : initial;
        int x = x0() + PAD, room = w() - 2 * PAD, step = range == null ? 0 : STEP_W + 2;
        Tooltip help = hint == null ? null : Tooltip.create(Component.literal(hint));
        field = new EditBox(font, x + step, y0() + HEADER + 8, room - 2 * step, 20, title) {
            @Override
            protected void extractTooltipForNextRenderPass(GuiGraphicsExtractor ctx, int mouseX, int mouseY) {
                if (help != null
                        && (minecraft.getLastInputType().isMouse()
                                ? isHovered()
                                : minecraft.getLastInputType().isKeyboard() && isFocused())) {
                    ctx.setTooltipForNextFrame(
                            font,
                            help.toCharSequence(minecraft),
                            (width, _, _, _, w, h) -> new Vector2i((width - w) / 2, Math.max(6, y0() - h - 10)),
                            mouseX,
                            mouseY,
                            false);
                }
            }
        };
        field.setMaxLength(256);
        field.setValue(text);
        field.setCursorPosition(0);
        field.setHighlightPos(field.getValue().length());
        field.setTooltip(help);
        field.setResponder(this::refresh);
        addRenderableWidget(field);
        if (range != null) {
            decrease = Tooltip.create(Component.translatable("curvegen.screen.decrease"));
            increase = Tooltip.create(Component.translatable("curvegen.screen.increase"));
            atMin = limitTip(false, range.min);
            atMax = limitTip(true, range.max);
            minus = addRenderableWidget(Button.builder(Component.literal("-"), _ -> nudge(-1))
                    .bounds(x, field.getY(), STEP_W, 20)
                    .build());
            plus = addRenderableWidget(Button.builder(Component.literal("+"), _ -> nudge(1))
                    .bounds(field.getRight() + 2, field.getY(), STEP_W, 20)
                    .build());
        }
        int by = y0() + HEIGHT - PAD - 20, bw = (room - 6) / 2;
        apply = addRenderableWidget(new AccentButton(
                x, by, bw, Component.translatable("curvegen.screen.apply"), AccentButton.PRIMARY, this::submit));
        addRenderableWidget(new AccentButton(
                x + bw + 6,
                by,
                bw,
                Component.translatable("curvegen.screen.cancel"),
                AccentButton.SECONDARY,
                this::onClose));
        refresh(field.getValue());
    }

    private void refresh(String text) {
        problem = check.apply(text);
        field.setTextColor(problem != null ? ERROR : 0xFFE0E0E0);
        apply.active = problem == null;
        apply.setTooltip(problem == null ? null : Tooltip.create(Component.literal(problem)));
        String note = problem == null ? hint : problem;
        notes = note == null ? null : TwoLines.of(font, note, w() - 2 * PAD);
        if (range != null) {
            double v = current();
            plus.active = range.circular() || v < range.max - 1e-9;
            minus.active = range.circular() || v > range.min + 1e-9;
            plus.setTooltip(plus.active ? increase : atMax);
            minus.setTooltip(minus.active ? decrease : atMin);
        }
    }

    @Override
    protected void setInitialFocus() {
        setInitialFocus(field);
    }

    private void nudge(int dir) {
        double v = range.stepped(current(), dir);
        field.setValue(fmt(range.whole ? Math.round(v) : v));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (range != null
                && v != 0
                && mx >= minus.getX()
                && mx < plus.getRight()
                && my >= field.getY()
                && my < field.getBottom()) {
            nudge(v > 0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        boolean used = super.mouseClicked(event, doubled);
        if (range != null && (getFocused() == minus || getFocused() == plus)) setFocused(field);
        return used;
    }

    private double current() {
        double v = parse(field.getValue());
        return Math.clamp(Double.isFinite(v) ? v : 0, range.min, range.max);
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
        boolean onField = getFocused() == null || getFocused() == field;
        if (onField && event.isConfirmation()) {
            submit();
            return true;
        }
        if (onField && range != null && (event.isUp() || event.isDown())) {
            nudge(event.isUp() ? 1 : -1);
            return true;
        }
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
        if (key.getType() == InputConstants.Type.MOUSE
                || key.getType() == InputConstants.Type.KEYSYM
                        && !InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), key.getValue())) held = null;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (held != null || range != null && "0123456789.,-".indexOf(event.codepoint()) < 0) return true;
        return super.charTyped(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        NameDialogScreen.frame(
                ctx,
                null,
                font,
                width,
                height,
                mx,
                my,
                delta,
                x0(),
                y0(),
                w(),
                HEIGHT,
                title,
                NameDialogScreen.BAND,
                false);
        super.extractRenderState(ctx, mx, my, delta);
        if (problem != null)
            ctx.outline(field.getX() - 1, field.getY() - 1, field.getWidth() + 2, field.getHeight() + 2, ERROR);
        int x = x0() + PAD, y = field.getBottom() + 4;
        if (notes != null) {
            for (String line : notes.lines()) {
                ctx.text(font, line, x, y, problem == null ? NOTE : ERROR, false);
                y += LINE;
            }
            if (notes.cut() && mx >= x && mx < x + w() - 2 * PAD && my >= field.getBottom() && my < y)
                ctx.setTooltipForNextFrame(
                        font.split(Component.literal(problem == null ? hint : problem), 240), mx, my);
        }
        ctx.text(
                font,
                tr(problem == null ? "curvegen.screen.enter_confirms_esc_cancels" : "curvegen.screen.escape_to_cancel"),
                x,
                y,
                NOTE,
                false);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mx, int my, float delta) {}

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
