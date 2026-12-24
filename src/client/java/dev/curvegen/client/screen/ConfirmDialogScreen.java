package dev.curvegen.client.screen;

import static dev.curvegen.client.screen.NameDialogScreen.HEADER;
import static dev.curvegen.client.screen.NameDialogScreen.PAD;
import static dev.curvegen.client.screen.NameDialogScreen.W;

import java.time.Duration;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

public class ConfirmDialogScreen extends Screen {
    @FunctionalInterface
    interface Row {
        void draw(GuiGraphicsExtractor ctx, int x, int y, int width, int mx, int my);
    }

    private static final int DANGER_BAND = 0xFF4A2A30, LINE = 10;
    private final SelectionKeys keys = new SelectionKeys();
    private final Screen parent;
    private final Component message, confirmLabel, identity;
    private final Runnable onConfirm;
    private final Row row;
    private final long openedAt = Util.getMillis();
    private final Tooltip waitTip = Tooltip.create(Component.translatable("curvegen.screen.delete_wait"));
    private List<FormattedCharSequence> lines;
    private int w;
    private AccentButton confirm, cancel;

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
        keys.track(minecraft.getWindow());
        NameDialogScreen.prepareParent(parent, width, height);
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
        if (!confirm.active || !armed() || minecraft.gui.screen() != this) return;
        minecraft.gui.setScreen(parent);
        onConfirm.run();
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        keys.release(event);
        return super.keyReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (keys.repeat(event)) return true;
        return super.keyPressed(event);
    }

    @Override
    public Component getNarrationMessage() {
        return identity == null
                ? CommonComponents.joinForNarration(title, message)
                : CommonComponents.joinForNarration(title, identity, message);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        updateArming();
        int x = (width - w) / 2, y = (height - h()) / 2;
        NameDialogScreen.frame(ctx, parent, font, width, height, mx, my, delta, x, y, w, h(), title, DANGER_BAND);
        int top = y + HEADER + PAD;
        if (row != null) row.draw(ctx, x + PAD, top, w - 2 * PAD, mx, my);
        for (int i = 0; i < lines.size(); i++)
            ctx.text(font, lines.get(i), x + PAD, top + rowHeight() + i * LINE, 0xFFE4E9EF, false);
        super.extractRenderState(ctx, mx, my, delta);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mx, int my, float delta) {}

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return parent != null && parent.isPauseScreen();
    }
}
