package dev.curvegen.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.input.KeyEvent;

final class SelectionKeys {
    private static final int[] KEYS = {
        InputConstants.KEY_RETURN, InputConstants.KEY_SPACE, InputConstants.KEY_NUMPADENTER
    };
    private final Set<Integer> down = new HashSet<>();

    void track(Window window) {
        for (int key : KEYS) if (InputConstants.isKeyDown(window, key)) down.add(key);
    }

    boolean repeat(KeyEvent event) {
        return event.isSelection() && !down.add(event.key());
    }

    void release(KeyEvent event) {
        down.remove(event.key());
    }
}
