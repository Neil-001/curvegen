package dev.curvegen.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.input.KeyEvent;

final class HeldKeys {
    private final Set<Integer> down = new HashSet<>();

    HeldKeys() {
        for (int key : new int[] {InputConstants.KEY_RETURN, InputConstants.KEY_SPACE, InputConstants.KEY_NUMPADENTER})
            if (InputConstants.isKeyDown(key)) down.add(key);
    }

    boolean repeat(KeyEvent event) {
        return !down.add(event.input());
    }

    void release(KeyEvent event) {
        down.remove(event.input());
    }
}
