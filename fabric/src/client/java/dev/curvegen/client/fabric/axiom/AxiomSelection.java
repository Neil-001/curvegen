package dev.curvegen.client.fabric.axiom;

import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Box;
import dev.curvegen.core.edit.Edit2D;
import dev.curvegen.core.edit.Orient;
import java.lang.reflect.Method;
import java.util.Arrays;
import net.minecraft.core.BlockPos;

record AxiomSelection(Box box, long count, String problem) {
    private static final AxiomSelection UNAVAILABLE = new AxiomSelection(null, -1, "curvegen.axiom.selection_failed");
    private static final AxiomSelection EMPTY = new AxiomSelection(null, 0, "curvegen.axiom.select_first");
    private static final Reader READER = Reader.find();

    record Reader(Method buffer, Method empty, Method size, Method min, Method max) {
        static Reader find() {
            try {
                Class<?> selection = Class.forName("com.moulberry.axiom.clipboard.Selection");
                Class<?> type = Class.forName("com.moulberry.axiom.clipboard.SelectionBuffer");
                return new Reader(
                        selection.getMethod("getSelectionBuffer"),
                        type.getMethod("isEmpty"),
                        type.getMethod("size"),
                        type.getMethod("min"),
                        type.getMethod("max"));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError _) {
                return null;
            }
        }

        AxiomSelection read() {
            try {
                Object selected = buffer.invoke(null);
                if ((boolean) empty.invoke(selected)) return EMPTY;
                BlockPos lo = ((BlockPos) min.invoke(selected)).immutable();
                BlockPos hi = ((BlockPos) max.invoke(selected)).immutable();
                return of(lo, hi, (long) size.invoke(selected));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError _) {
                return UNAVAILABLE;
            }
        }
    }

    static AxiomSelection read() {
        return READER == null ? UNAVAILABLE : READER.read();
    }

    static AxiomSelection of(BlockPos min, BlockPos max, long count) {
        long x = (long) max.getX() - min.getX() + 1;
        long y = (long) max.getY() - min.getY() + 1;
        long z = (long) max.getZ() - min.getZ() + 1;
        if (x <= 0 || y <= 0 || z <= 0) return UNAVAILABLE;
        if (x > Edit2D.MAX_SIZE || y > Edit2D.MAX_SIZE || z > Edit2D.MAX_SIZE)
            return new AxiomSelection(null, count, "curvegen.axiom.fit_size");
        if (count <= 0 || count > x * y * z) return UNAVAILABLE;
        return new AxiomSelection(new Box(min.getX(), min.getY(), min.getZ(), (int) x, (int) y, (int) z), count, null);
    }

    record Fit(AxiomPose pose, ShapeSettings settings) {}

    Fit fit(ShapeSettings settings, Orient facing) {
        if (box == null) return null;
        ShapeSettings copy = settings.copy();
        EditShape shape = EditShape.of(copy);
        Orient orient = shape.orient(facing);
        int[] want = orient.ownSize(box.size());
        shape.resize(want, new boolean[] {true, true, true});
        if (!Arrays.equals(shape.size(), want)) return null;
        return new Fit(new AxiomPose(box, orient), copy);
    }
}
