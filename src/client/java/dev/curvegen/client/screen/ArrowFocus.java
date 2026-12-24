package dev.curvegen.client.screen;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.KeyEvent;

final class ArrowFocus {
    private EditBox reached;

    boolean startsEditing(GuiEventListener focused) {
        if (focused == null || focused != reached) return false;
        reached = null;
        return true;
    }

    void moved(KeyEvent event, boolean handled, GuiEventListener before, GuiEventListener after) {
        boolean arrow = event.isUp() || event.isDown() || event.isLeft() || event.isRight();
        if (arrow && after != before && after instanceof EditBox box) reached = box;
        else if (after != reached || handled) reached = null;
    }

    void clear() {
        reached = null;
    }
}
