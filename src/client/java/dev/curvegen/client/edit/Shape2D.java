package dev.curvegen.client.edit;

import dev.curvegen.PlacedCushion;
import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.CushionOptions;
import dev.curvegen.client.PaintBlocks;
import dev.curvegen.core.Cushions2D.Cushion;
import dev.curvegen.core.Pieces;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.Solver;
import dev.curvegen.core.edit.Edit2D;
import dev.curvegen.core.edit.Option;
import dev.curvegen.core.edit.Orient;
import dev.curvegen.core.paint.Catalog;
import dev.curvegen.core.paint.Paint;
import dev.curvegen.core.paint.Painted;
import dev.curvegen.core.paint.Painter2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.state.BlockState;

final class Shape2D implements EditShape {
    private final ShapeSettings s;

    Shape2D(ShapeSettings s) {
        this.s = s;
    }

    private record Solved(Solver.Result result, int[] size, int depth, boolean fullConnects, Painted painted) {
        int margin() {
            return (result.nx() - size[0]) / 2;
        }
    }

    @Override
    public int[] size() {
        return Edit2D.size(s);
    }

    @Override
    public void resize(int[] want, boolean[] dragged) {
        Edit2D.resize(s, want, dragged);
    }

    @Override
    public int[] bump(int axis, int side, int amount) {
        return Edit2D.bumpPoints(s, axis, side, amount);
    }

    @Override
    public List<double[]> points() {
        return Edit2D.points(s);
    }

    @Override
    public int pointPlane() {
        return 2;
    }

    @Override
    public int[] movePoint(int index, double[] to) {
        return Edit2D.movePoint(s, index, to);
    }

    @Override
    public boolean removePoint(int index) {
        return Edit2D.removePoint(s, index);
    }

    @Override
    public int insertPoint(double[] at) {
        return Edit2D.insertPoint(s, at);
    }

    @Override
    public int duplicatePoint(int index) {
        return Edit2D.duplicatePoint(s, index);
    }

    @Override
    public boolean solveUsesOrient() {
        return false;
    }

    @Override
    public List<Option> options() {
        return Edit2D.options(s);
    }

    @Override
    public Orient orient(Orient o) {
        int[] across = {o.x(), o.y(), o.z()}, away = {o.z(), o.y(), o.x()};
        int right = -1, forward = -1;
        for (int d : across) if (right < 0 && Orient.worldAxis(d) != 1) right = d;
        for (int d : away)
            if (forward < 0 && Orient.worldAxis(d) != 1 && Orient.worldAxis(d) != Orient.worldAxis(right)) forward = d;
        return s.floor ? new Orient(right, forward, Orient.UP) : new Orient(right, Orient.UP, forward);
    }

    @Override
    public Orient tip(Orient current, int forward) {
        s.floor = !s.floor;
        return orient(current);
    }

    @Override
    public double[] curve(Object solved) {
        double[] direct = Edit2D.curve(s);
        if (direct != null || !(solved instanceof Solved v) || v.result.target().error != null) return direct;
        return Edit2D.overlay(v.result.target().overlay, v.margin(), v.size, size());
    }

    @Override
    public Object solve(ShapeSettings copy, Orient orient, BooleanSupplier cancelled) {
        Solver.Result r = Solver.run(copy);
        return new Solved(r, Edit2D.size(copy), Math.max(1, copy.depth), copy.fullConnects, null);
    }

    @Override
    public Object paint(Object solved, Paint paint, Catalog catalog) {
        Solved v = (Solved) solved;
        Painted p = Painter2D.paint(v.result, v.depth, paint, v.fullConnects, catalog);
        return new Solved(v.result, v.size, v.depth, v.fullConnects, p);
    }

    @Override
    public Content build(Object solved, Orient o) {
        Solved v = (Solved) solved;
        Solver.Result r = v.result;
        if (r.target().error != null) return new Content(List.of(), List.of(), List.of(), r.floor(), r.target().error);
        boolean floor = r.floor();
        Orient at = floor == (Orient.worldAxis(o.z()) == 1)
                ? o
                : floor ? new Orient(o.x(), o.z(), Orient.UP) : new Orient(o.x(), Orient.UP, o.y());
        Direction right = Direction.from3DDataValue(at.x()),
                forward = Direction.from3DDataValue(floor ? at.y() : at.z());
        int m = v.margin(), depth = v.depth;
        int[] size = {v.size[0], r.ny() - 2 * m, depth};
        List<Placed> blocks = new ArrayList<>();
        List<BlockPos> carve = new ArrayList<>();
        boolean[] cv = r.target().carve;
        Painted painted = v.painted;
        PaintBlocks.Resolved paint = painted == null
                ? null
                : PaintBlocks.resolve(painted, PaintBlocks.viewer(right, floor ? forward : Direction.UP));
        for (int j = 0; j < r.ny(); j++)
            for (int i = 0; i < r.nx(); i++) {
                int p = r.at(i, j);
                if (p == Pieces.EMPTY && (cv == null || !cv[j * r.nx() + i])) continue;
                for (int k = 0; k < depth; k++) {
                    int[] w = at.cell(i - m, j - m, k, size);
                    if (p == Pieces.EMPTY) {
                        carve.add(new BlockPos(w[0], w[1], w[2]));
                        continue;
                    }
                    BlockState state = PaintBlocks.state2D(r, i, j, k, depth, right, forward, painted, paint);
                    if (state != null) blocks.add(new Placed(w[0], w[1], w[2], state));
                }
            }
        DyeColor chosen = CushionOptions.color(s);
        List<PlacedCushion> cushions = new ArrayList<>();
        for (int k = 0; k < depth; k++)
            for (Cushion c : PaintBlocks.cushions2D(r, k, painted)) {
                int[] w = at.cell(c.i() - m, c.y() / 16 - m, k, size);
                Direction side = c.side() == 0 ? null : c.side() > 0 ? right : right.getOpposite();
                DyeColor color = PaintBlocks.cushionColor(r, c, k, painted, paint, BlockChoices.CHOICE, chosen);
                cushions.add(new PlacedCushion(new BlockPos(w[0], w[1], w[2]), c.y() % 16, side, color));
            }
        return new Content(blocks, cushions, carve, floor, null);
    }

    @Override
    public String describe() {
        return EditShape.title(s, size());
    }
}
