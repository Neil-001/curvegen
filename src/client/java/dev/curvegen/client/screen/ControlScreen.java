package dev.curvegen.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.curvegen.client.Lang;
import dev.curvegen.core.edit.Stepper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

abstract class ControlScreen extends Screen {
    protected final Map<AbstractWidget, Runnable> reverse = new HashMap<>();

    protected ControlScreen(Component title) {
        super(title);
    }

    protected int tw(String s) {
        return font.width(s);
    }

    static String coord(double v) {
        String t = String.format(java.util.Locale.ROOT, "%.3f", v);
        return t.contains(".") ? t.replaceAll("0+$", "").replaceAll("\\.$", "") : t;
    }

    static double parseNumber(String text) {
        try {
            return Double.parseDouble(text.trim());
        } catch (NumberFormatException _) {
            return Double.NaN;
        }
    }

    protected AbstractSliderButton percentSlider(
            int x, int y, int w, int h, String key, int initial, IntConsumer change) {
        return addRenderableWidget(
                new AbstractSliderButton(x, y, w, h, Component.translatable(key, initial), initial / 100.0) {
                    private int current = initial;

                    @Override
                    protected void updateMessage() {
                        setMessage(Component.translatable(key, current));
                    }

                    @Override
                    protected void applyValue() {
                        int next = (int) Math.round(value * 100);
                        if (next != current) {
                            current = next;
                            change.accept(next);
                        }
                    }
                });
    }

    static final int ARROW_SLOT = 11;

    private record Spinner(
            EditBox field,
            Arrow up,
            Arrow down,
            DoubleSupplier value,
            double min,
            double max,
            BooleanSupplier enabled) {}

    private final List<Spinner> spinners = new ArrayList<>();

    private final Map<EditBox, Tooltip> fieldTips = new HashMap<>();

    private record Wheel(EditBox field, int x0, int x1, IntConsumer turn, BooleanSupplier enabled) {}

    private final List<Wheel> wheels = new ArrayList<>();
    private final Set<EditBox> focusOnly = new HashSet<>();

    private static final class Arrow extends AbstractButton {
        private final boolean up;
        private final Runnable action;
        private final Tooltip direction;
        private Tooltip limit, shown;

        Arrow(int x, int y, int w, int h, boolean up, Runnable action) {
            super(x, y, w, h, Component.translatable(up ? "curvegen.screen.increase" : "curvegen.screen.decrease"));
            this.up = up;
            this.action = action;
            direction = Tooltip.create(getMessage());
            showTip(direction);
        }

        private void showTip(Tooltip tip) {
            if (shown != tip) {
                shown = tip;
                setTooltip(tip);
            }
        }

        void refresh(boolean enabled, Tooltip reason, double value, double bound) {
            active = enabled && (up ? value < bound - 1e-9 : value > bound + 1e-9);
            if (enabled && !active && limit == null) limit = limitTip(up, bound);
            showTip(!enabled ? reason : active ? direction : limit);
        }

        @Override
        public void onPress(InputWithModifiers input) {
            action.run();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor ctx) {
            int x = getX(), y = getY();
            ctx.fill(x, y, x + width, y + height, !active ? 0xFF22262C : isHovered() ? 0xFF55606E : 0xFF3A424D);
            if (active && isFocused()) ctx.outline(x, y, width, height, 0xFFFFFFFF);
            triangle(ctx, this, up);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput builder) {
            defaultButtonNarrationText(builder);
        }
    }

    static void triangle(GuiGraphicsExtractor ctx, AbstractButton button, boolean up) {
        int cx = button.getX() + button.getWidth() / 2, top = button.getY() + (button.getHeight() - 4) / 2;
        int color = button.active ? 0xFFFFFFFF : 0xFF8A8F96;
        for (int i = 0; i < 4; i++) {
            int y = top + (up ? i : 3 - i);
            ctx.fill(cx - i - 1, y, cx + i, y + 1, color);
        }
    }

    protected AbstractButton arrow(int x, int y, int w, int h, boolean up, Runnable action) {
        return new Arrow(x, y, w, h, up, action);
    }

    protected EditBox spin(
            int x,
            int y,
            int w,
            int h,
            String value,
            Consumer<String> onChange,
            DoubleSupplier current,
            double step,
            double min,
            double max,
            BooleanSupplier enabled,
            boolean integer) {
        return spin(
                new EditBox(font, x, y, w - ARROW_SLOT, h, Component.empty()),
                value,
                onChange,
                current,
                step,
                min,
                max,
                enabled,
                integer);
    }

    protected EditBox spin(
            EditBox f,
            String value,
            Consumer<String> onChange,
            DoubleSupplier current,
            double step,
            double min,
            double max,
            BooleanSupplier enabled,
            boolean integer) {
        f.setMaxLength(64);
        f.setValue(value);
        f.setResponder(onChange);
        addRenderableWidget(f);
        arrows(
                f,
                f.getRight() + 1,
                f.getY(),
                f.getHeight(),
                current,
                step,
                min,
                max,
                enabled,
                v -> f.setValue(InputScreen.fmt(integer ? Math.round(v) : v)));
        return f;
    }

    protected void arrows(
            EditBox f,
            int ax,
            int y,
            int h,
            DoubleSupplier current,
            double step,
            double min,
            double max,
            BooleanSupplier enabled,
            boolean integer) {
        arrows(f, ax, y, h, current, step, min, max, enabled, v -> write(f, v, integer));
    }

    private void arrows(
            EditBox f,
            int ax,
            int y,
            int h,
            DoubleSupplier current,
            double step,
            double min,
            double max,
            BooleanSupplier enabled,
            DoubleConsumer write) {
        IntConsumer turn = dir -> write.accept(Stepper.step(current.getAsDouble(), dir * step, min, max));
        int top = h / 2;
        Arrow up = new Arrow(ax, y, ARROW_SLOT - 1, top, true, () -> turn.accept(1));
        Arrow down = new Arrow(ax, y + top, ARROW_SLOT - 1, h - top, false, () -> turn.accept(-1));
        addRenderableWidget(up);
        addRenderableWidget(down);
        Spinner sp = new Spinner(f, up, down, current, min, max, enabled);
        spinners.add(sp);
        refresh(sp);
        wheel(f, up.getRight(), turn, enabled);
    }

    protected void wheel(EditBox f, IntConsumer turn, BooleanSupplier enabled) {
        wheel(f, f.getRight(), turn, enabled);
    }

    protected final void wheel(EditBox field, int rightExclusive, IntConsumer turn, BooleanSupplier enabled) {
        wheels.add(new Wheel(field, field.getX(), rightExclusive, turn, enabled));
    }

    protected void wheelNeedsFocus(EditBox f) {
        focusOnly.add(f);
    }

    protected static void write(EditBox f, double v, boolean integer) {
        f.setValue(integer ? String.valueOf(Math.round(v)) : coord(v));
    }

    protected boolean wheelTurned(double mx, double my, double v) {
        if (v == 0) return false;
        for (Wheel w : wheels) {
            EditBox f = w.field;
            if (!f.isVisible() || mx < w.x0 || mx >= w.x1 || my < f.getY() || my >= f.getY() + f.getHeight()) continue;
            if (!w.enabled.getAsBoolean() || focusOnly.contains(f) && !f.isFocused()) return false;
            w.turn.accept(v > 0 ? 1 : -1);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        return wheelTurned(mx, my, v) || super.mouseScrolled(mx, my, h, v);
    }

    protected final void fieldTip(EditBox field, Tooltip tip) {
        field.setTooltip(tip);
        if (tip == null) fieldTips.remove(field);
        else fieldTips.put(field, tip);
    }

    static Tooltip limitTip(boolean upper, double bound) {
        String key = upper ? "curvegen.screen.already_at_the_maximum_s" : "curvegen.screen.already_at_the_minimum_s";
        return Tooltip.create(Lang.component(key, InputScreen.fmt(bound)));
    }

    private void refresh(Spinner sp) {
        boolean on = sp.enabled.getAsBoolean();
        double v = sp.value.getAsDouble();
        Tooltip reason = fieldTips.get(sp.field);
        sp.up.refresh(on, reason, v, sp.max);
        sp.down.refresh(on, reason, v, sp.min);
    }

    protected <T> CycleButton<T> cycler(
            List<T> values,
            T initial,
            Function<T, Component> names,
            int x,
            int y,
            int w,
            String label,
            Consumer<T> onChange) {
        return cycler(values, initial, names, x, y, w, label, null, onChange);
    }

    protected <T> CycleButton<T> cycler(
            List<T> values,
            T initial,
            Function<T, Component> names,
            int x,
            int y,
            int w,
            String label,
            Tooltip tip,
            Consumer<T> onChange) {
        CycleButton<T> b = CycleButton.builder(names, initial)
                .withValues(values)
                .withTooltip(_ -> tip)
                .create(x, y, w, 20, Component.literal(label), (_, v) -> onChange.accept(v));
        reverse.put(b, () -> {
            T prev = values.get((values.indexOf(b.getValue()) - 1 + values.size()) % values.size());
            b.setValue(prev);
            onChange.accept(prev);
        });
        return b;
    }

    protected CycleButton<Boolean> toggle(
            boolean initial, int x, int y, int w, String label, Consumer<Boolean> onChange) {
        return cycler(List.of(true, false), initial, Lang::optionStatus, x, y, w, label, onChange);
    }

    @Override
    protected void clearWidgets() {
        super.clearWidgets();
        reverse.clear();
        spinners.clear();
        fieldTips.clear();
        wheels.clear();
        focusOnly.clear();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        for (Spinner sp : spinners) refresh(sp);
        super.extractRenderState(ctx);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT)
            for (var e : reverse.entrySet()) {
                AbstractWidget w = e.getKey();
                if (w.active && w.isVisible() && w.isMouseOver(event.x(), event.y())) {
                    w.playDownSound(minecraft.getSoundManager());
                    e.getValue().run();
                    return true;
                }
            }
        boolean handled = super.mouseClicked(event, doubled);
        if (getFocused() != null && !children().contains(getFocused())) setFocused(null);
        return handled;
    }
}
