package dev.curvegen.core.edit;

import dev.curvegen.core.Message;
import dev.curvegen.core.Shape3;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class Turned implements Shape3 {
    private static final Orient UNTURNED = new Orient(Orient.EAST, Orient.UP, Orient.SOUTH);

    private final Shape3 in;
    private final int[] axis = new int[3], n;
    private final boolean[] back = new boolean[3];
    private final int[] own = new int[3];

    private final boolean keepRun;

    private final int[] sample = new int[125];

    public static Shape3 of(Shape3 shape, Orient o) {
        return o.equals(UNTURNED) ? shape : new Turned(shape, o);
    }

    private Turned(Shape3 in, Orient o) {
        this.in = in;
        n = new int[] {in.nx(), in.ny(), in.nz()};
        for (int a = 0; a < 3; a++) {
            axis[a] = Orient.worldAxis(o.dir(a));
            back[a] = Orient.sign(o.dir(a)) < 0;
            own[axis[a]] = a;
        }
        keepRun = o.x() == Orient.EAST || in.uniformRunsInAllDirections();
        for (int q = 0; q < 125; q++) {
            int[] world = {q % 5, q / 25, q / 5 % 5}, mine = new int[3];
            for (int a = 0; a < 3; a++) mine[a] = back[a] ? 4 - world[axis[a]] : world[axis[a]];
            sample[q] = (mine[1] * 5 + mine[2]) * 5 + mine[0];
        }
    }

    @Override
    public int nx() {
        return n[own[0]];
    }

    @Override
    public int ny() {
        return n[own[1]];
    }

    @Override
    public int nz() {
        return n[own[2]];
    }

    private double coord(int a, double x, double y, double z) {
        double v = axis[a] == 0 ? x : axis[a] == 1 ? y : z;
        return back[a] ? n[a] - v : v;
    }

    @Override
    public double field(double x, double y, double z) {
        return in.field(coord(0, x, y, z), coord(1, x, y, z), coord(2, x, y, z));
    }

    @Override
    public int uniform(int i, int j, int k) {
        int run = in.uniform((int) coord(0, i + .5, j + .5, k + .5), (int) coord(1, i + .5, j + .5, k + .5), (int)
                coord(2, i + .5, j + .5, k + .5));
        return keepRun ? run : Integer.signum(run);
    }

    @Override
    public boolean uniformRunsInAllDirections() {
        return in.uniformRunsInAllDirections();
    }

    @Override
    public void lattice(int i, int j, int k, double[] lattice) {
        double[] mine = new double[125];
        in.lattice(
                (int) coord(0, i + .5, j + .5, k + .5),
                (int) coord(1, i + .5, j + .5, k + .5),
                (int) coord(2, i + .5, j + .5, k + .5),
                mine);
        for (int q = 0; q < 125; q++) lattice[q] = mine[sample[q]];
    }

    @Override
    public boolean follows(double[] lattice) {
        double[] mine = new double[125];
        for (int q = 0; q < 125; q++) mine[sample[q]] = lattice[q];
        return in.follows(mine);
    }

    @Override
    public double inset() {
        return in.inset();
    }

    @Override
    public double lo() {
        return in.lo();
    }

    @Override
    public double hi() {
        return in.hi();
    }

    @Override
    public boolean smooth() {
        return in.smooth();
    }

    @Override
    public boolean hollow() {
        return in.hollow();
    }

    @Override
    public double @Nullable [] carve() {
        return in.carve();
    }

    @Override
    public boolean cuts() {
        return in.cuts();
    }

    @Override
    public boolean cut(double x, double y, double z) {
        return in.cut(coord(0, x, y, z), coord(1, x, y, z), coord(2, x, y, z));
    }

    @Override
    public int pad() {
        return in.pad();
    }

    @Override
    public @Nullable Message error() {
        return in.error();
    }

    private boolean sym(int worldAxis) {
        return own[worldAxis] == 0 ? in.symX() : own[worldAxis] == 1 ? in.symY() : in.symZ();
    }

    @Override
    public boolean symX() {
        return sym(0);
    }

    @Override
    public boolean symY() {
        return sym(1);
    }

    @Override
    public boolean symZ() {
        return sym(2);
    }

    @Override
    public List<double[]> wireframe() {
        List<double[]> out = new ArrayList<>();
        for (double[] line : in.wireframe()) {
            double[] w = new double[line.length];
            for (int p = 0; p + 2 < line.length; p += 3)
                for (int a = 0; a < 3; a++) w[p + axis[a]] = back[a] ? n[a] - line[p + a] : line[p + a];
            out.add(w);
        }
        return out;
    }
}
