package dev.curvegen.client.edit;

import dev.curvegen.PlacedCushion;
import dev.curvegen.client.CushionOptions;
import dev.curvegen.client.PaintBlocks;
import dev.curvegen.core.Message;
import dev.curvegen.core.Pieces3;
import dev.curvegen.core.Shape3;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.ShapeSettings.Gen;
import dev.curvegen.core.Solver3;
import dev.curvegen.core.edit.Edit3D;
import dev.curvegen.core.edit.Option;
import dev.curvegen.core.edit.Orient;
import dev.curvegen.core.edit.Turned;
import dev.curvegen.core.paint.Catalog;
import dev.curvegen.core.paint.Paint;
import dev.curvegen.core.paint.Painted;
import dev.curvegen.core.paint.Solve3Painter;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;

final class Shape3D implements EditShape {
    private final ShapeSettings s;

    Shape3D(ShapeSettings s) {
        this.s = s;
    }

    private record Solved(
            Solver3.Result result,
            BitSet carve,
            boolean topColours,
            Shape3 own,
            Gen gen,
            int[] size,
            boolean fullConnects,
            Solve3Painter painter,
            Solve3Painter.Done painted) {}

    @Override
    public int[] size() {
        return Edit3D.size(s);
    }

    @Override
    public void resize(int[] want, boolean[] dragged) {
        Edit3D.resize(s, want, dragged);
    }

    @Override
    public int[] bump(int axis, int side, int amount) {
        return Edit3D.bumpPoints(s, axis, side, amount);
    }

    @Override
    public List<double[]> points() {
        return Edit3D.points(s);
    }

    @Override
    public int pointColumns() {
        return Edit3D.columns(s);
    }

    @Override
    public int[] movePoint(int index, double[] to) {
        return Edit3D.movePoint(s, index, to);
    }

    @Override
    public boolean removePoint(int index) {
        return removePoint(index, false);
    }

    @Override
    public int insertPoint(double[] at) {
        return insertPoint(at, false);
    }

    @Override
    public int duplicatePoint(int index) {
        return duplicatePoint(index, false);
    }

    @Override
    public boolean removePoint(int index, boolean alt) {
        return Edit3D.removePoint(s, index, alt);
    }

    @Override
    public int insertPoint(double[] at, boolean alt) {
        return Edit3D.insertPoint(s, at, alt);
    }

    @Override
    public int duplicatePoint(int index, boolean alt) {
        return Edit3D.duplicatePoint(s, index, alt);
    }

    @Override
    public int[] settle() {
        return Edit3D.fit(s);
    }

    @Override
    public double[] lookAt(double[] origin, double[] dir) {
        return Edit3D.lookAt(s, origin, dir);
    }

    @Override
    public List<Option> options() {
        return Edit3D.options(s);
    }

    @Override
    public boolean solveUsesCarve() {
        return true;
    }

    @Override
    public String describe() {
        return EditShape.title(s, size());
    }

    @Override
    public double[] curve(Object solved) {
        double[] direct = Edit3D.curve(s);
        if (direct != null) return direct;
        if (s.gen == Gen.BEZIER3 || s.gen == Gen.SURFACE) return null;
        if (s.gen == Gen.EQUATION3) {
            if (!(solved instanceof Solved v) || v.gen != Gen.EQUATION3 || v.own.error() != null) return null;
            int[] size = size();
            return segments(v.own.wireframe(), 0, new double[] {
                (double) size[0] / v.size[0], (double) size[1] / v.size[1], (double) size[2] / v.size[2]
            });
        }
        Shape3 shape = Shape3.of(s);
        if (shape.error() != null) return null;
        return segments(shape.wireframe(), shape.pad(), new double[] {1, 1, 1});
    }

    private static double[] segments(List<double[]> lines, int pad, double[] scale) {
        int n = 0;
        for (double[] line : lines) n += Math.max(0, line.length / 3 - 1);
        double[] out = new double[n * 6];
        int o = 0;
        for (double[] line : lines)
            for (int p = 0; p + 5 < line.length; p += 3)
                for (int k = 0; k < 6; k++) out[o++] = (line[p + k] - pad) * scale[k % 3];
        return out;
    }

    @Override
    public Object solve(ShapeSettings copy, Orient orient, BooleanSupplier cancelled) {
        Shape3 own = Shape3.of(copy), shape = Turned.of(own, orient);
        Solver3.Result r = Solver3.solve(shape, copy, cancelled);
        if (r == null) return null;
        BitSet carve = copy.carve ? Solver3.carve(shape, cancelled) : null;
        if (cancelled.getAsBoolean()) return null;
        if (own.error() == null) own.wireframe();
        return new Solved(
                r,
                carve,
                copy.topColours,
                own,
                copy.gen,
                Edit3D.size(copy),
                copy.fullConnects,
                new Solve3Painter(r, own, orient),
                null);
    }

    @Override
    public Object paint(Object solved, Paint paint, Catalog catalog) {
        Solved v = (Solved) solved;
        Solve3Painter.Done done = v.painter.paint(paint, v.fullConnects, catalog);
        return new Solved(v.result, v.carve, v.topColours, v.own, v.gen, v.size, v.fullConnects, v.painter, done);
    }

    @Override
    public Content build(Object solved, Orient o) {
        Solved v = (Solved) solved;
        Solver3.Result r = v.result;
        Message error = r.shape().error();
        if (error != null) return new Content(List.of(), List.of(), List.of(), v.topColours, error);
        Painted painted = v.painted == null ? null : v.painted.painted();
        PaintBlocks.States3 states = new PaintBlocks.States3(
                painted == null ? null : PaintBlocks.resolve(painted, PaintBlocks.viewer3(v.painted)));
        Solver3.Result settled = v.painted == null ? r : v.painted.result();
        short[] built = settled.grid();
        int k = 0;
        int pad = r.shape().pad(), nx = r.nx(), ny = r.ny(), nz = r.nz();
        List<Placed> blocks = new ArrayList<>();
        List<BlockPos> carve = new ArrayList<>();
        for (int y = 0, c = 0; y < ny; y++)
            for (int z = 0; z < nz; z++)
                for (int x = 0; x < nx; x++, c++) {
                    int p = built[c];
                    if (p != Pieces3.AIR)
                        blocks.add(new Placed(
                                x - pad, y - pad, z - pad, states.get(p, painted == null ? -1 : painted.at(k++))));
                    else if (v.carve != null && v.carve.get(c) && r.grid()[c] == Pieces3.AIR)
                        carve.add(new BlockPos(x - pad, y - pad, z - pad));
                }
        BlockPos padding = new BlockPos(-pad, -pad, -pad);
        List<PlacedCushion> cushions =
                PaintBlocks.cushions3D(settled, painted, states, CushionOptions.color(s)).stream()
                        .map(c -> c.offset(padding))
                        .toList();
        return new Content(blocks, cushions, carve, v.topColours, null);
    }
}
