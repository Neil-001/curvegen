package dev.curvegen.core.edit;

import java.util.Arrays;
import org.jspecify.annotations.Nullable;

public final class PreviewFit {
    private boolean pending = true, follow;
    private int @Nullable [] fitted, view;
    private @Nullable Object zoomed;

    public void request() {
        pending = true;
    }

    public void moved() {
        follow = false;
    }

    public boolean refit(int[] size, int[] room, boolean valid) {
        boolean resized = !Arrays.equals(room, view), reshaped = valid && !Arrays.equals(size, fitted);
        if (!pending && !resized && !reshaped) return false;
        pending = false;
        view = room;
        follow = true;
        zoomed = null;
        if (valid) fitted = size;
        return true;
    }

    public boolean zoom(Object solve) {
        if (!follow || solve == zoomed) return false;
        zoomed = solve;
        return true;
    }
}
