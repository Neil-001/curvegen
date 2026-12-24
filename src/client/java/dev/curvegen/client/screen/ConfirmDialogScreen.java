package dev.curvegen.client.screen;

import static dev.curvegen.client.screen.NameDialogScreen.HEADER;
import static dev.curvegen.client.screen.NameDialogScreen.PAD;
import static dev.curvegen.client.screen.NameDialogScreen.W;

import java.time.Duration;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public class ConfirmDialogScreen extends Screen {
    @FunctionalInterface
    interface Row {
        void draw(GuiGraphics ctx, int mx, int my, int x, int y, int width);
    }

    private static final int DANGER_BAND = 0xFF4A2A30, LINE = 10;
    private final Screen parent;
    private final Component message, confirmLabel, identity;
    private final Runnable onConfirm;
    private final Row row;
    private final long openedAt = Util.getMillis();
    private final Tooltip waitTip = Tooltip.create(Component.translatable("curvegen.screen.delete_wait"));
    private List<FormattedCharSequence> lines;
    private int w;
    private AccentButton confirm, cancel;
    private final NameDialogScreen.Held held = new NameDialogScreen.Held();

    public ConfirmDialogScreen(
            Screen parent, Component title, Component message, Component confirmLabel, Runnable onConfirm) {
        this(parent, title, message, confirmLabel, onConfirm, null, null);
    }

    ConfirmDialogScreen(
            Screen parent,
            Component title,
            Component message,
            Component confirmLabel,
            Runnable onConfirm,
            Component identity,
            Row row) {
        super(title);
        this.parent = parent;
        this.message = message;
        this.confirmLabel = confirmLabel;
        this.onConfirm = onConfirm;
        this.identity = identity;
        this.row = row;
    }

    private int rowHeight() {
        return row == null ? 0 : 18 + 8;
    }

    private int h() {
        return HEADER + PAD + rowHeight() + lines.size() * LINE + 10 + 20 + PAD;
    }

    @Override
    protected void setInitialFocus() {
        setInitialFocus(cancel);
    }

    @Override
    protected void init() {
        NameDialogScreen.prepareParent(parent, width, height);
        held.open();
        w = Math.min(width - 12, Math.clamp(font.width(message) + 2 * PAD, W, 320));
        lines = font.split(message, w - 2 * PAD);
        int x = (width - w) / 2 + PAD, by = (height - h()) / 2 + h() - 20 - PAD, bw = (w - 2 * PAD - 6) / 2;
        confirm = addRenderableWidget(new AccentButton(x, by, bw, confirmLabel, AccentButton.DANGER, this::submit));
        confirm.setTooltipDelay(Duration.ZERO);
        updateArming();
        cancel = addRenderableWidget(new AccentButton(
                x + bw + 6,
                by,
                bw,
                Component.translatable("curvegen.screen.cancel"),
                AccentButton.SECONDARY,
                this::onClose));
    }

    private boolean armed() {
        return Util.getMillis() - openedAt >= 500;
    }

    private void updateArming() {
        boolean ready = armed();
        if (ready == confirm.active) return;
        confirm.active = ready;
        confirm.setTooltip(ready ? null : waitTip);
    }

    private void submit() {
        if (!confirm.active || !armed() || minecraft.screen != this) return;
        minecraft.setScreen(parent);
        onConfirm.run();
    }

    @Override
    public boolean keyPressed(int key, int scancode, int modifiers) {
        if (held.repeat(key)) return true;
        return super.keyPressed(key, scancode, modifiers);
    }

    @Override
    public boolean keyReleased(int key, int scancode, int modifiers) {
        held.release(key);
        return super.keyReleased(key, scancode, modifiers);
    }

    @Override
    public Component getNarrationMessage() {
        return identity == null
                ? CommonComponents.joinForNarration(title, message)
                : CommonComponents.joinForNarration(title, identity, message);
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        updateArming();
        int x = (width - w) / 2, y = (height - h()) / 2;
        NameDialogScreen.frame(ctx, mx, my, delta, parent, font, width, height, x, y, w, h(), title, DANGER_BAND);
        int top = y + HEADER + PAD;
        if (row != null) row.draw(ctx, mx, my, x + PAD, top, w - 2 * PAD);
        for (int i = 0; i < lines.size(); i++)
            ctx.drawString(font, lines.get(i), x + PAD, top + rowHeight() + i * LINE, 0xFFE4E9EF, false);
        super.render(ctx, mx, my, delta);
        ctx.pose().popPose();
    }

    @Override
    public void renderBackground(GuiGraphics ctx, int mx, int my, float delta) {}

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return parent != null && parent.isPauseScreen();
    }
}
