package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import com.mojang.blaze3d.platform.InputConstants;
import dev.curvegen.client.Lang;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.CommonInputs;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class NameDialogScreen extends Screen {
    public record Check(boolean allowed, String confirmLabel, String note) {}

    private final Screen parent;
    private final String initial;
    private final Function<String, Check> check;
    private final BiConsumer<String, Boolean> onConfirm;
    private final String optionLabel, optionTip;
    private boolean option = true, requireChange;
    private EditBox field;
    private AccentButton confirm;
    private Check state;
    private final Held held = new Held();

    static final int W = 284, PAD = 10, HEADER = 22;
    static final int FRAME = 0xFF5A6472, BODY = 0xFF1F252C, BAND = 0xFF2A323B;
    static final int NOTE = 0xFF9AA5B3, WARN = 0xFFE0C07A, ERROR = 0xFFFF8098;
    private static final int OPTION_H = 26, OPTION_W = 72;

    public NameDialogScreen(
            Screen parent, String title, String initial, Function<String, Check> check, Consumer<String> onConfirm) {
        this(parent, title, initial, check, null, null, (name, option) -> onConfirm.accept(name));
    }

    public NameDialogScreen(
            Screen parent,
            String title,
            String initial,
            Function<String, Check> check,
            String optionLabel,
            String optionTip,
            BiConsumer<String, Boolean> onConfirm) {
        super(Component.literal(title));
        this.parent = parent;
        this.initial = initial;
        this.check = check;
        this.onConfirm = onConfirm;
        this.optionLabel = optionLabel;
        this.optionTip = optionTip;
    }

    public NameDialogScreen requireChange() {
        requireChange = true;
        return this;
    }

    private int h() {
        return HEADER + 84 + (optionLabel != null ? OPTION_H : 0);
    }

    private int w() {
        return Math.min(width - 12, W);
    }

    private int x0() {
        return (width - w()) / 2;
    }

    private int y0() {
        return (height - h()) / 2;
    }

    private int fieldY() {
        return y0() + HEADER + 8;
    }

    @Override
    protected void setInitialFocus() {
        setInitialFocus(field);
    }

    @Override
    protected void init() {
        prepareParent(parent, width, height);
        held.open();
        int x = x0() + PAD, y = fieldY();
        String text = field != null ? field.getValue() : initial;
        field = new EditBox(font, x, y, w() - 2 * PAD, 20, title);
        field.setMaxLength(80);
        field.setValue(text);
        field.setCursorPosition(0);
        field.setHighlightPos(field.getValue().length());
        field.setResponder(typed -> refresh());
        addRenderableWidget(field);
        if (optionLabel != null) {
            Tooltip tip = optionTip == null ? null : Tooltip.create(Component.literal(optionTip));
            CycleButton<Boolean> opt = CycleButton.<Boolean>builder(Lang::optionStatus)
                    .withValues(List.of(true, false))
                    .withInitialValue(option)
                    .displayOnlyValue()
                    .withTooltip(value -> tip)
                    .create(
                            x0() + w() - PAD - OPTION_W,
                            y + 46,
                            OPTION_W,
                            20,
                            Component.literal(optionLabel),
                            (button, v) -> option = v);
            addRenderableWidget(opt);
        }
        int by = y0() + h() - 20 - PAD, bw = (w() - 2 * PAD - 6) / 2;
        confirm = new AccentButton(
                x, by, bw, Component.translatable("curvegen.screen.save"), AccentButton.PRIMARY, this::submit);
        addRenderableWidget(confirm);
        addRenderableWidget(new AccentButton(
                x + bw + 6,
                by,
                bw,
                Component.translatable("curvegen.screen.cancel"),
                AccentButton.SECONDARY,
                this::onClose));
        refresh();
    }

    private void refresh() {
        String name = field.getValue().trim();
        state = check.apply(name);
        if (requireChange && name.equals(initial.trim()))
            state = new Check(false, state.confirmLabel(), tr("curvegen.screen.type_a_different_name_to_rename"));
        confirm.active = state.allowed();
        confirm.setMessage(Component.literal(state.confirmLabel()));
        confirm.setTooltip(state.note() == null ? null : Tooltip.create(Component.literal(state.note())));
    }

    private void submit() {
        if (!state.allowed()) return;
        minecraft.setScreen(parent);
        onConfirm.accept(field.getValue().trim(), option);
    }

    @Override
    public boolean keyPressed(int key, int scancode, int modifiers) {
        if (held.repeat(key)) return true;
        if (confirmation(key) && (getFocused() == null || getFocused() == field)) {
            if (getFocused() == field && field.keyPressed(key, scancode, modifiers)) return true;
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
        frame(ctx, mx, my, delta, parent, font, width, height, x0(), y0(), w(), h(), title, BAND);
        int x = x0() + PAD, y = fieldY() + 24, room = w() - 2 * PAD;
        if (state.note() != null) {
            TwoLines note = TwoLines.of(font, state.note(), room);
            for (String line : note.lines()) {
                ctx.drawString(font, line, x, y, state.allowed() ? WARN : ERROR, false);
                y += 10;
            }
            if (note.cut() && mx >= x && mx < x + room && my >= y - 20 && my < y)
                setTooltipForNextRenderPass(Component.literal(state.note()));
        }
        if (y < fieldY() + 44)
            ctx.drawString(
                    font,
                    tr(
                            state.allowed()
                                    ? "curvegen.screen.enter_confirms_esc_cancels"
                                    : "curvegen.screen.escape_to_cancel"),
                    x,
                    y,
                    NOTE,
                    false);
        if (optionLabel != null) {
            int labelW = room - PAD - OPTION_W;
            String label = TwoLines.clip(font, optionLabel, labelW);
            ctx.drawString(font, label, x, fieldY() + 52, 0xFFC8CED6, false);
            if (!label.equals(optionLabel) && mx >= x && mx < x + labelW && my >= fieldY() + 46 && my < fieldY() + 66)
                setTooltipForNextRenderPass(Component.literal(optionLabel));
        }
        super.render(ctx, mx, my, delta);
        ctx.pose().popPose();
    }

    static boolean confirmation(int key) {
        return key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER;
    }

    static final class Held {
        private final Set<Integer> keys = new HashSet<>();

        void open() {
            long window = Minecraft.getInstance().getWindow().getWindow();
            for (int key :
                    new int[] {InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE})
                if (InputConstants.isKeyDown(window, key)) keys.add(key);
        }

        boolean repeat(int key) {
            return CommonInputs.selected(key) && !keys.add(key);
        }

        void release(int key) {
            keys.remove(key);
        }
    }

    static void prepareParent(Screen parent, int width, int height) {
        if (parent == null) return;
        if (parent.width != width || parent.height != height) parent.resize(Minecraft.getInstance(), width, height);
        parent.clearFocus();
    }

    static void frame(
            GuiGraphics ctx,
            int mx,
            int my,
            float delta,
            Screen parent,
            Font font,
            int width,
            int height,
            int x,
            int y,
            int w,
            int h,
            Component title,
            int band) {
        frame(ctx, mx, my, delta, parent, font, width, height, x, y, w, h, title, band, true);
    }

    static void frame(
            GuiGraphics ctx,
            int mx,
            int my,
            float delta,
            Screen parent,
            Font font,
            int width,
            int height,
            int x,
            int y,
            int w,
            int h,
            Component title,
            int band,
            boolean dim) {
        if (parent != null) {
            if (parent.getFocused() != null) parent.clearFocus();
            parent.render(ctx, -1, -1, delta);
        }
        ctx.pose().pushPose();
        ctx.pose().translate(0, 0, 400);
        if (dim) ctx.fill(0, 0, width, height, 0xA0000000);
        panel(ctx, x, y, w, h);
        ctx.fill(x, y, x + w, y + HEADER, band);
        ctx.fill(x, y + HEADER, x + w, y + HEADER + 1, FRAME);
        String text = title.getString(), shown = TwoLines.clip(font, text, w - 2 * PAD);
        ctx.drawString(font, shown, x + PAD, y + (HEADER - 8) / 2 + 1, 0xFFFFFFFF, false);
        Screen screen = Minecraft.getInstance().screen;
        if (!shown.equals(text) && screen != null && mx >= x && mx < x + w && my >= y && my < y + HEADER)
            screen.setTooltipForNextRenderPass(title);
    }

    static void panel(GuiGraphics ctx, int x, int y, int w, int h) {
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, FRAME);
        ctx.fill(x, y, x + w, y + h, BODY);
    }

    @Override
    public void renderBackground(GuiGraphics ctx, int mx, int my, float delta) {}

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
