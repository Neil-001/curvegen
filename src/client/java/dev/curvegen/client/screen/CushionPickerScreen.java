package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.CushionOptions;
import dev.curvegen.core.ShapeSettings;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;

public class CushionPickerScreen extends Screen {
    private static final int PAD = NameDialogScreen.PAD,
            HEADER = NameDialogScreen.HEADER,
            COLS = 8,
            TILE = 22,
            CELL = TILE + 2,
            GRID = COLS * CELL - 2,
            W = GRID + 2 * PAD,
            H = HEADER + 4 * CELL + 2 * PAD + 14;

    private final Screen parent;
    private final Consumer<String> onPick;
    private final DyeColor current = CushionOptions.color(CurveGenClient.SETTINGS);
    private Choice selected;

    public CushionPickerScreen(Screen parent, Consumer<String> onPick) {
        super(Component.translatable("curvegen.cushions.choose"));
        this.parent = parent;
        this.onPick = onPick;
    }

    private int x0() {
        return (width - W) / 2;
    }

    private int y0() {
        return (height - H) / 2;
    }

    private int gridY() {
        return y0() + HEADER + PAD + CELL;
    }

    @Override
    protected void init() {
        NameDialogScreen.prepareParent(parent, width, height);
        int x = x0() + PAD;
        add(new Choice(x, gridY() - CELL, GRID, null));
        for (DyeColor color : DyeColor.VALUES)
            add(new Choice(x + color.ordinal() % COLS * CELL, gridY() + color.ordinal() / COLS * CELL, TILE, color));
        addRenderableWidget(new AccentButton(
                x,
                y0() + H - PAD - 20,
                GRID,
                Component.translatable("curvegen.screen.cancel"),
                AccentButton.SECONDARY,
                this::onClose));
    }

    private void add(Choice choice) {
        addRenderableWidget(choice);
        if (choice.color == current) selected = choice;
    }

    @Override
    protected void setInitialFocus() {
        setInitialFocus(selected);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        NameDialogScreen.frame(ctx, parent, font, width, height, x0(), y0(), W, H, title, NameDialogScreen.BAND);
        String text = tr("curvegen.screen.current_s", CushionOptions.colorName(current));
        ctx.text(
                font,
                TwoLines.clip(font, text, GRID),
                x0() + PAD,
                gridY() + 2 * CELL + 1,
                NameDialogScreen.NOTE,
                false);
        super.extractRenderState(ctx);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx) {
        if (parent == null) super.extractBackground(ctx);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    private final class Choice extends AbstractButton {
        private final DyeColor color;
        private final ItemStack icon;

        Choice(int x, int y, int w, DyeColor color) {
            super(x, y, w, TILE, CushionOptions.colorName(color));
            this.color = color;
            icon = CushionOptions.icon(color);
            setTooltip(Tooltip.create(
                    color == null ? Component.translatable("curvegen.cushions.match.tip") : getMessage()));
        }

        @Override
        public void onPress(InputWithModifiers input) {
            onClose();
            onPick.accept(color == null ? ShapeSettings.MATCH_BLOCKS : color.getSerializedName());
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor ctx) {
            int x = getX(), y = getY();
            boolean lit = isHovered() || isFocused();
            ctx.fill(x, y, x + width, y + height, lit ? BlockPickerScreen.TILE_HOVER : BlockPickerScreen.TILE);
            ctx.outline(x, y, width, height, lit ? BlockPickerScreen.TEXT : BlockPickerScreen.TILE_EDGE);
            if (color == current) ctx.outline(x - 1, y - 1, width + 2, height + 2, BlockPickerScreen.CURRENT);
            ctx.item(icon, x + 3, y + 3);
            if (color == null)
                ctx.text(
                        font,
                        TwoLines.clip(font, getMessage().getString(), width - 28),
                        x + 24,
                        y + 7,
                        BlockPickerScreen.TEXT,
                        false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput builder) {
            defaultButtonNarrationText(builder);
        }
    }
}
