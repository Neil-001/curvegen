package dev.curvegen.client.screen;

import static dev.curvegen.client.screen.NameDialogScreen.HEADER;
import static dev.curvegen.client.screen.NameDialogScreen.PAD;
import static dev.curvegen.client.screen.NameDialogScreen.W;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** A modal over its parent that asks before a destructive action. Cancel has the initial focus. */
public class ConfirmDialogScreen extends Screen {
    private static final int DANGER_BAND = 0xFF4A2A30, LINE = 10;

    private final Screen parent;
    private final Component message, confirmLabel;
    private final Runnable onConfirm;
    private List<FormattedCharSequence> lines = List.of();

    public ConfirmDialogScreen(Screen parent, Component title, Component message, Component confirmLabel, Runnable onConfirm) {
        super(title);
        this.parent = parent; this.message = message; this.confirmLabel = confirmLabel; this.onConfirm = onConfirm;
    }

    private int h() { return HEADER + 10 + lines.size() * LINE + 10 + 20 + PAD; }
    private int x0() { return (width - W) / 2; }
    private int y0() { return (height - h()) / 2; }

    @Override
    protected void init() {
        lines = font.split(message, W - 2 * PAD);
        int x = x0() + PAD, by = y0() + h() - 20 - PAD, bw = (W - 2 * PAD - 6) / 2;
        addRenderableWidget(new DangerButton(x, by, bw, confirmLabel, () -> {
            minecraft.gui.setScreen(parent);
            onConfirm.run();
        }));
        Button cancel = Button.builder(CommonComponents.GUI_CANCEL, _ -> onClose()).bounds(x + bw + 6, by, bw, 20).build();
        addRenderableWidget(cancel);
        setInitialFocus(cancel);
    }

    /** A red button for the destructive choice, with white text and a white outline when hovered or focused. */
    private static final class DangerButton extends AbstractButton {
        private final Runnable action;

        DangerButton(int x, int y, int w, Component label, Runnable action) {
            super(x, y, w, 20, label);
            this.action = action;
        }

        @Override public void onPress(InputWithModifiers input) { action.run(); }

        @Override
        protected void extractContents(GuiGraphicsExtractor ctx) {
            int x = getX(), y = getY();
            boolean lit = isHovered() || isFocused();
            ctx.fill(x, y, x + width, y + height, lit ? 0xFFFFFFFF : 0xFF2A0F13);
            ctx.fill(x + 1, y + 1, x + width - 1, y + height - 1, lit ? 0xFFB23A45 : 0xFF942E38);
            ctx.fill(x + 1, y + height - 2, x + width - 1, y + height - 1, 0xFF6E1F27);
            ctx.centeredText(Minecraft.getInstance().font, getMessage(), x + width / 2, y + (height - 8) / 2, 0xFFFFFFFF);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput builder) { defaultButtonNarrationText(builder); }
    }

    @Override
    public Component getNarrationMessage() { return CommonComponents.joinForNarration(title, message); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        int x = x0(), y = y0();
        NameDialogScreen.frame(ctx, parent, font, width, height, x, y, h(), title, DANGER_BAND);
        for (int i = 0; i < lines.size(); i++)
            ctx.text(font, lines.get(i), x + PAD, y + HEADER + 10 + i * LINE, 0xFFE4E9EF, false);
        for (var d : children()) if (d instanceof Renderable r) r.extractRenderState(ctx);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx) { }

    @Override
    public void onClose() { minecraft.gui.setScreen(parent); }
}
