package dev.curvegen.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;

final class SelectionRepeats {
    private final Set<Integer> down = new HashSet<>();

    SelectionRepeats() {
        Window window = Minecraft.getInstance().getWindow();
        for (int key : new int[] {GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_KP_ENTER})
            if (InputConstants.isKeyDown(window, key)) down.add(key);
    }

    boolean repeat(KeyEvent event) {
        return event.isSelection() && !down.add(event.key());
    }

    void released(KeyEvent event) {
        down.remove(event.key());
    }
}
