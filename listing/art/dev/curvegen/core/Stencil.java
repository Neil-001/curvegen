package dev.curvegen.core;

public final class Stencil {
    private Stencil() {}

    public static Target of(byte[] in, int nx, int ny) {
        Target t = new Target(nx, ny);
        int w = nx * 16;
        for (int idx = 0; idx < nx * ny; idx++)
            t.mixed(idx, (x, y) -> in[(ny * 16 - 1 - (int) (y * 16)) * w + (int) (x * 16)] != 0);
        return t;
    }
}
