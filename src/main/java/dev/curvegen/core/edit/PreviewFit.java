package dev.curvegen.core.edit;

import java.util.Arrays;

public final class PreviewFit {
    private boolean pending = true, follow;
    private int[] fitted;
    private Object zoomed;

    public void request() { pending = true; }

    public void moved() { follow = false; }

    public boolean refit(int[] dims, boolean valid) {
        if (!pending && (!valid || Arrays.equals(dims, fitted))) return false;
        pending = false; fitted = dims; follow = true; zoomed = null;
        return true;
    }

    public boolean zoom(Object solve) {
        if (!follow || solve == null || solve == zoomed) return false;
        zoomed = solve;
        return true;
    }
}
