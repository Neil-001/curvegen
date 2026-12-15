package dev.curvegen.client.screen;

import static dev.curvegen.client.screen.NameDialogScreen.HEADER;
import static dev.curvegen.client.screen.NameDialogScreen.PAD;
import static dev.curvegen.client.screen.NameDialogScreen.W;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

/** A modal over its parent that asks before a destructive action. Cancel has the initial focus. */
public class ConfirmDialogScreen extends Screen {
    private static final int DANGER_BAND = 0xFF4A2A30, LINE = 10;

    private final Screen parent;
    private final Component message, confirmLabel;
    private final Runnable onConfirm;
    private List<FormattedCharSequence> lines = List.of();
    private int w;
    private final long openedAt = Util.getMillis();
    private AccentButton confirm;

    /** The confirm button can open under the click that opened the dialog, so it stays inactive briefly and a double-click can neither press nor focus it. */
    private boolean armed() { return Util.getMillis() - openedAt >= 500; }

    public ConfirmDialogScreen(Screen parent, Component title, Component message, Component confirmLabel, Runnable onConfirm) {
        super(title);
        this.parent = parent; this.message = message; this.confirmLabel = confirmLabel; this.onConfirm = onConfirm;
    }

    private int h() { return HEADER + 10 + lines.size() * LINE + 10 + 20 + PAD; }
    private int x0() { return (width - w) / 2; }
    private int y0() { return (height - h()) / 2; }

    /** Keeps the explicit initial focus; vanilla would otherwise tab past it after keyboard input. */
    @Override
    protected void setInitialFocus() { }

    @Override
    protected void init() {
        // The parent stays focused under the modal and would draw its focused widget's tooltip.
        if (parent != null) parent.clearFocus();
        // Widen up to 320 so a short message stays on one line rather than breaking inside a name.
        w = Math.max(W, Math.min(Math.min(320, width - 12), font.width(message) + 2 * PAD));
        lines = font.split(message, w - 2 * PAD);
        int x = x0() + PAD, by = y0() + h() - 20 - PAD, bw = (w - 2 * PAD - 6) / 2;
        confirm = addRenderableWidget(new AccentButton(x, by, bw, confirmLabel, AccentButton.DANGER, () -> {
            minecraft.gui.setScreen(parent);
            onConfirm.run();
        }));
        confirm.active = armed();
        Button cancel = Button.builder(CommonComponents.GUI_CANCEL, _ -> onClose()).bounds(x + bw + 6, by, bw, 20).build();
        addRenderableWidget(cancel);
        setInitialFocus(cancel);
    }

    @Override
    public Component getNarrationMessage() { return CommonComponents.joinForNarration(title, message); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        confirm.active = armed();
        int x = x0(), y = y0();
        NameDialogScreen.frame(ctx, parent, font, width, height, x, y, w, h(), title, DANGER_BAND);
        for (int i = 0; i < lines.size(); i++)
            ctx.text(font, lines.get(i), x + PAD, y + HEADER + 10 + i * LINE, 0xFFE4E9EF, false);
        for (var d : children()) if (d instanceof Renderable r) r.extractRenderState(ctx);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx) { }

    @Override
    public void onClose() { minecraft.gui.setScreen(parent); }
}
