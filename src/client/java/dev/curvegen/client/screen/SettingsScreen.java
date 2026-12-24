package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.Lang;
import dev.curvegen.client.ModSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public class SettingsScreen extends ControlScreen {
    private static final int M = 6, GAP = 8, ROW = 22, HEAD = 16, INSET = 5, GROUP_GAP = 6, FOOTER = 36;
    private static final int CARD = 0xF015181D, EDGE = 0xFF3A424D, HEADING = 0xFFFFFFFF, LABEL = 0xFFC8CED6;
    private static String defaults;

    private final Screen parent;

    private record Label(int x, int y, int w, String text, String tip) {}

    private record Card(int x, int y, int h, String heading) {}

    private final List<Label> labels = new ArrayList<>();
    private final List<Card> cards = new ArrayList<>();

    private record NumberField(EditBox field, double min, double max, boolean integer) {
        boolean unapplied() {
            double d = parseNumber(field.getValue());
            return !Double.isFinite(d) || d < min || d > max || integer && d != Math.rint(d);
        }
    }

    private final List<NumberField> numbers = new ArrayList<>();
    private int colW, controlW, rowX, rowY, top;
    private Button reset;

    public SettingsScreen(Screen parent) {
        super(Component.translatable("curvegen.screen.curve_generator_settings"));
        this.parent = parent;
    }

    private static int cardH(int rows) {
        return HEAD + rows * ROW + INSET - 2;
    }

    @Override
    protected void init() {
        if (defaults == null) {
            String current = ModSettings.write();
            ModSettings.reset();
            defaults = ModSettings.write();
            ModSettings.read(current);
        }
        labels.clear();
        numbers.clear();
        cards.clear();
        colW = Math.min(220, (width - 2 * M - GAP) / 2);
        Function<Boolean, Component> opens =
                v -> Component.translatable(v ? "curvegen.screen.as_a_toggle" : "curvegen.screen.while_held");
        Function<Boolean, Component> ring =
                v -> Component.translatable(v ? "curvegen.screen.round" : "curvegen.screen.stretched");
        Component edit = Component.translatable("curvegen.screen.edit_order");
        controlW = Math.max(72, font.width(edit) + 8);
        for (boolean v : List.of(false, true)) {
            controlW = Math.max(controlW, font.width(Lang.optionStatus(v)) + 8);
            controlW = Math.max(controlW, font.width(opens.apply(v)) + 8);
            controlW = Math.max(controlW, font.width(ring.apply(v)) + 8);
        }
        int left = (width - 2 * colW - GAP) / 2, right = left + colW + GAP;
        int colH = Math.max(cardH(4) + cardH(2), cardH(3) + cardH(3)) + GROUP_GAP;
        top = Math.max(24, 24 + (height - 30 - FOOTER - colH) / 2);

        card(left, top, 4, tr("curvegen.screen.settings_hologram"));
        number(
                tr("curvegen.screen.handle_size_blocks"),
                tr("curvegen.screen.size_of_the_handles_you_drag_in_the_world"),
                () -> ModSettings.handleSize,
                v -> ModSettings.handleSize = v,
                0.05,
                ModSettings.HANDLE_MIN,
                ModSettings.HANDLE_MAX,
                1,
                false);
        number(
                tr("curvegen.screen.pick_radius_blocks"),
                tr("curvegen.screen.how_close_to_a_handle_you_must_look_to"),
                () -> ModSettings.pickRadius,
                v -> ModSettings.pickRadius = v,
                0.05,
                ModSettings.PICK_MIN,
                ModSettings.PICK_MAX,
                1,
                false);
        number(
                tr("curvegen.screen.hologram_opacity"),
                tr("curvegen.screen.lower_values_make_the_hologram_more_see_through"),
                () -> ModSettings.hologramOpacity,
                v -> ModSettings.hologramOpacity = v,
                5,
                10,
                100,
                100,
                true);
        number(
                tr("curvegen.screen.hologram_block_limit"),
                tr("curvegen.screen.shapes_with_more_blocks_than_this_show_only_their"),
                () -> ModSettings.hologramBlockLimit,
                v -> ModSettings.hologramBlockLimit = (int) v,
                5000,
                0,
                ModSettings.BLOCK_LIMIT_MAX,
                1,
                true);

        card(left, top + cardH(4) + GROUP_GAP, 2, tr("curvegen.screen.settings_on_screen_info"));
        toggle(
                tr("curvegen.screen.key_hints"),
                tr("curvegen.screen.lists_a_shape_s_keys_on_screen_while_you"),
                ModSettings.showKeyHints,
                v -> ModSettings.showKeyHints = v);
        toggle(
                tr("curvegen.screen.shape_info"),
                tr("curvegen.screen.shows_a_shape_s_kind_size_and_block_counts"),
                ModSettings.showShapeInfo,
                v -> ModSettings.showShapeInfo = v);

        card(right, top, 3, tr("curvegen.screen.settings_editing"));
        number(
                tr("curvegen.screen.hold_time_seconds"),
                tr("curvegen.screen.how_long_to_hold_a_move_key_before_the"),
                () -> ModSettings.holdSeconds,
                v -> ModSettings.holdSeconds = v,
                0.5,
                ModSettings.HOLD_MIN,
                ModSettings.HOLD_MAX,
                1,
                false);
        number(
                tr("curvegen.screen.bar_delay_seconds"),
                tr("curvegen.screen.how_long_to_hold_a_move_key_before_its"),
                () -> ModSettings.barDelaySeconds,
                v -> ModSettings.barDelaySeconds = v,
                0.1,
                0,
                ModSettings.BAR_DELAY_MAX,
                1,
                false);
        toggle(
                tr("curvegen.screen.invert_drag_scroll"),
                tr("curvegen.screen.reverses_which_way_scrolling_moves_a_handle_while_you"),
                ModSettings.invertDragScroll,
                v -> ModSettings.invertDragScroll = v);

        card(right, top + cardH(3) + GROUP_GAP, 3, tr("curvegen.screen.radial_menu"));
        choice(
                tr("curvegen.screen.menu_opens"),
                tr("curvegen.screen.hold_the_menu_stays_open_while_you_hold_its"),
                List.of(false, true),
                ModSettings.radialToggle,
                opens,
                v -> ModSettings.radialToggle = v);
        choice(
                tr("curvegen.screen.ring_shape"),
                tr("curvegen.screen.stretched_the_ring_in_the_middle_of_the_radial"),
                List.of(false, true),
                ModSettings.radialRound,
                ring,
                v -> ModSettings.radialRound = v);
        String orderTip = tr(
                ModSettings.radialOrder.isEmpty()
                        ? "curvegen.screen.the_wedges_are_in_their_default_order"
                        : "curvegen.screen.the_wedges_are_in_a_custom_order");
        Button order = Button.builder(edit, _ -> minecraft.gui.setScreen(new WedgeOrderScreen(this)))
                .bounds(controlX(), rowY, controlW, 20)
                .build();
        row(tr("curvegen.screen.wedge_order"), orderTip, order);

        int by = top + colH + FOOTER - 20, pad = 16, end = right + colW;
        int keysW = tw(tr("curvegen.screen.key_bindings")) + pad,
                resetW = tw(tr("curvegen.screen.reset_to_defaults")) + pad,
                doneW = tw(tr("curvegen.screen.done")) + pad + 8;
        Button keys = Button.builder(Component.translatable("curvegen.screen.key_bindings"), _ -> openKeys())
                .bounds(left, by, keysW, 20)
                .build();
        keys.setTooltip(Tooltip.create(
                Component.translatable("curvegen.screen.opens_minecraft_s_controls_at_curve_generator")));
        addRenderableWidget(keys);
        reset = Button.builder(Component.translatable("curvegen.screen.reset_to_defaults"), _ -> {
                    ModSettings.reset();
                    rebuildWidgets();
                })
                .bounds(end - doneW - 4 - resetW, by, resetW, 20)
                .build();
        addRenderableWidget(reset);
        addRenderableWidget(Button.builder(Component.translatable("curvegen.screen.done"), _ -> onClose())
                .bounds(end - doneW, by, doneW, 20)
                .build());
    }

    private void card(int x, int y, int rows, String heading) {
        cards.add(new Card(x, y, cardH(rows), heading));
        rowX = x;
        rowY = y + HEAD;
    }

    private int controlX() {
        return rowX + colW - INSET - controlW;
    }

    private void row(String label, String tip, AbstractWidget control) {
        control.setTooltip(Tooltip.create(Component.literal(tip)));
        addRenderableWidget(control);
        label(label, tip);
    }

    private void label(String label, String tip) {
        labels.add(new Label(rowX + INSET, rowY, colW - 3 * INSET - controlW, label, tip));
        rowY += ROW;
    }

    private void number(
            String label,
            String tip,
            DoubleSupplier get,
            DoubleConsumer set,
            double step,
            double min,
            double max,
            double scale,
            boolean integer) {
        DoubleSupplier shown = () -> get.getAsDouble() * scale;
        String value = integer ? String.valueOf(Math.round(shown.getAsDouble())) : coord(shown.getAsDouble());
        EditBox field = spin(
                controlX(),
                rowY,
                controlW,
                20,
                value,
                v -> {
                    double d = parseNumber(v);
                    if (Double.isFinite(d))
                        set.accept(Math.max(min, Math.min(max, integer ? Math.rint(d) : d)) / scale);
                },
                shown,
                step,
                min,
                max,
                () -> true,
                integer);
        fieldTip(field, Tooltip.create(Component.literal(tip)));
        numbers.add(new NumberField(field, min, max, integer));
        label(label, tip);
    }

    private void toggle(String label, String tip, boolean initial, Consumer<Boolean> onChange) {
        choice(label, tip, List.of(true, false), initial, Lang::optionStatus, onChange);
    }

    private <T> void choice(
            String label, String tip, List<T> values, T initial, Function<T, Component> names, Consumer<T> onChange) {
        CycleButton<T> b = CycleButton.builder(names, initial)
                .withValues(values)
                .displayOnlyValue()
                .withTooltip(_ -> Tooltip.create(Component.literal(tip)))
                .create(controlX(), rowY, controlW, 20, Component.literal(label), (_, v) -> onChange.accept(v));
        reverse.put(b, () -> {
            T prev = values.get((values.indexOf(b.getValue()) - 1 + values.size()) % values.size());
            b.setValue(prev);
            onChange.accept(prev);
        });
        row(label, tip, b);
    }

    private void openKeys() {
        KeyBindsScreen keys = new KeyBindsScreen(this, minecraft.options);
        minecraft.gui.setScreen(keys);
        String heading = CurveGenClient.CATEGORY.label().getString();
        for (GuiEventListener child : keys.children()) {
            if (!(child instanceof KeyBindsList list)) continue;
            int y = 0;
            for (KeyBindsList.Entry e : list.children()) {
                if (e instanceof KeyBindsList.CategoryEntry
                        && e.children().stream()
                                .anyMatch(w -> w instanceof AbstractWidget name
                                        && name.getMessage().getString().equals(heading))) {
                    list.setScrollAmount(y);
                    list.setScrollAmount(list.scrollAmount() + e.getY() - list.getY());
                    return;
                }
                y += e.getHeight();
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        boolean changed =
                !ModSettings.write().equals(defaults) || numbers.stream().anyMatch(NumberField::unapplied);
        reset.active = changed;
        reset.setTooltip(Tooltip.create(Component.translatable(
                changed
                        ? "curvegen.screen.restores_every_setting_on_this_screen"
                        : "curvegen.screen.every_setting_is_already_at_its_default")));
        for (Card c : cards) {
            ctx.fill(c.x, c.y, c.x + colW, c.y + c.h, CARD);
            ctx.outline(c.x, c.y, colW, c.h, EDGE);
            ctx.fill(c.x + 1, c.y + HEAD - 3, c.x + colW - 1, c.y + HEAD - 2, EDGE);
            ctx.text(font, c.heading, c.x + INSET, c.y + 3, HEADING, false);
        }
        super.extractRenderState(ctx, mx, my, delta);
        ctx.centeredText(font, title, width / 2, Math.max(9, top - 18), 0xFFFFFFFF);
        for (Label l : labels) {
            String text = TwoLines.clip(font, l.text, l.w);
            ctx.text(font, text, l.x, l.y + 6, LABEL, false);
            if (mx >= l.x && mx < l.x + l.w && my >= l.y && my < l.y + 20) {
                List<FormattedCharSequence> tip = new ArrayList<>();
                if (!text.equals(l.text)) tip.addAll(font.split(Component.literal(l.text), 200));
                tip.addAll(font.split(Component.literal(l.tip), 200));
                ctx.setTooltipForNextFrame(font, tip, mx, my);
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
