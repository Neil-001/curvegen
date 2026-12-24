package dev.curvegen.core;

import org.jspecify.annotations.Nullable;

public final class LastPlacement<T> {
    private @Nullable T placed, undone;

    public void placed(T placement) {
        placed = placement;
        undone = null;
    }

    public @Nullable T undo() {
        T p = placed;
        if (p != null) {
            undone = p;
            placed = null;
        }
        return p;
    }

    public @Nullable T redo() {
        T p = undone;
        undone = null;
        return p;
    }
}
