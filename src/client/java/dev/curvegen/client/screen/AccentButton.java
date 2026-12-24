package dev.curvegen.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

final class AccentButton extends AbstractButton {
    static final int[] PRIMARY = {0xFF2F5E9E, 0xFF3F72BE, 0xFF22446F, 0xFF0E1A2B};
    static final int[] SECONDARY = {0xFF3A424D, 0xFF505C6B, 0xFF293039, 0xFF14171B};
    static final int[] DANGER = {0xFF942E38, 0xFFB23A45, 0xFF6E1F27, 0xFF2A0F13};
    static final int[] PLACE = {0xFF28643F, 0xFF347E50, 0xFF1C482D, 0xFF102619};
    private final int[] colors;
    private final Runnable action;

    AccentButton(int x, int y, int w, Component label, int[] colors, Runnable action) {
        super(x, y, w, 20, label);
        this.colors = colors;
        this.action = action;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        action.run();
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        int x = getX(), y = getY();
        boolean lit = active
                && (isHovered() && Minecraft.getInstance().getLastInputType().isMouse() || isFocused());
        ctx.fill(x, y, x + width, y + height, lit ? 0xFFFFFFFF : active ? colors[3] : 0xFF14171B);
        ctx.fill(x + 1, y + 1, x + width - 1, y + height - 1, !active ? 0xFF2A2F36 : lit ? colors[1] : colors[0]);
        if (active) ctx.fill(x + 1, y + height - 2, x + width - 1, y + height - 1, colors[2]);
        ctx.centeredText(
                Minecraft.getInstance().font,
                getMessage(),
                x + width / 2,
                y + (height - 8) / 2,
                active ? 0xFFFFFFFF : 0xFF7F8790);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput builder) {
        defaultButtonNarrationText(builder);
    }
}
