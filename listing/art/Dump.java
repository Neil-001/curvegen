import dev.curvegen.core.Pieces;
import dev.curvegen.core.Pieces3;
import dev.curvegen.core.Shape3;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.Solver;
import dev.curvegen.core.Solver3;
import dev.curvegen.core.Stencil;
import java.io.EOFException;
import java.io.IOException;
import java.util.Arrays;
import java.util.StringJoiner;

public class Dump {
    public static void main(String[] args) throws IOException {
        StringJoiner pieces = new StringJoiner(",", "[", "]");
        for (int p = 0; p < Pieces.COUNT; p++) {
            pieces.add(
                    Pieces.RECTS[p] == null
                            ? "null"
                            : "[\"" + colour(p) + "\"," + Arrays.deepToString(Pieces.RECTS[p]) + "]");
        }
        System.out.println(pieces);

        ShapeSettings icon = new ShapeSettings();
        icon.gen = ShapeSettings.Gen.BEZIER;
        icon.bW = icon.bH = 16;
        icon.bLW = 1.4;
        icon.shelf = false;
        icon.pts.clear();
        for (double[] point :
                new double[][] {{7, 10}, {3, 9.5}, {3.5, 18.5}, {15.5, 17.5}, {15.5, 6.5}, {9.5, 3.5}, {4, 2}})
            icon.pts.add(point);
        Solver.Result logo = Solver.run(icon);
        System.out.println(Arrays.toString(logo.grid()));
        System.out.println(Arrays.toString(logo.target().overlay.getFirst()));

        ShapeSettings wave = solidPieces();
        wave.gen = ShapeSettings.Gen.EQUATION;
        wave.src = "y = 1.72sin(x)";
        wave.qW = 76;
        wave.qH = 6;
        wave.qLock = false;
        wave.qLW = 1.56;
        System.out.println(Arrays.toString(Solver.run(wave).grid()));
        System.out.println(torus());

        ShapeSettings solid = solidPieces();
        int size = 19;
        for (int detailed; (detailed = System.in.read()) != -1; ) {
            byte[] mask = System.in.readNBytes(size * size * 256);
            if (mask.length != size * size * 256) throw new EOFException("Incomplete animation stencil");
            Solver.Result frame = Solver.solve(Stencil.of(mask, size, size), detailed == 1 ? icon : solid);
            System.out.println(Arrays.toString(frame.grid()));
        }
    }

    private static ShapeSettings solidPieces() {
        ShapeSettings s = new ShapeSettings();
        s.trap = s.shelf = s.pane = s.wall = s.fence = false;
        return s;
    }

    private static String colour(int p) {
        return switch (p) {
            case Pieces.SLAB_B -> "ffb332";
            case Pieces.SLAB_T -> "f8872f";
            case Pieces.ST_UR -> "48bd76";
            case Pieces.ST_UL -> "94e267";
            case Pieces.ST_DR -> "4297df";
            case Pieces.ST_DL -> "89d3ff";
            case Pieces.TD_B -> "c86af1";
            case Pieces.TD_T -> "f782ca";
            case Pieces.TD_L -> "ff5776";
            case Pieces.TD_R -> "ffa469";
            default ->
                switch (Pieces.FAMILY[p]) {
                    case PANE -> "45d7cf";
                    case WALL -> "9899d5";
                    case FENCE -> "f9db68";
                    default -> "acbdd3";
                };
        };
    }

    private static String torus() {
        ShapeSettings s = solidPieces();
        s.gen = ShapeSettings.Gen.TORUS;
        s.tRing = s.tW = s.tD = 19;
        s.tTube = s.tH = 5;
        Solver3.Result r = Solver3.solve(Shape3.of(s), s, () -> false);
        StringJoiner blocks = new StringJoiner(",", "[", "]");
        for (int y = 0, i = 0; y < r.ny(); y++)
            for (int z = 0; z < r.nz(); z++)
                for (int x = 0; x < r.nx(); x++, i++) {
                    int piece = r.grid()[i];
                    if (piece != Pieces3.AIR)
                        blocks.add("[" + (x - 9) + "," + (y - 2) + "," + (z - 9) + ","
                                + Arrays.deepToString(Pieces3.BOXES[piece]) + "]");
                }
        return blocks.toString();
    }
}
