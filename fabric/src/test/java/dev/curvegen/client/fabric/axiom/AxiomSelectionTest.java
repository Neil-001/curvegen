package dev.curvegen.client.fabric.axiom;

import static org.junit.jupiter.api.Assertions.*;

import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Box;
import dev.curvegen.core.edit.Orient;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class AxiomSelectionTest {
    private static final Orient NORTH = Orient.facing(Orient.NORTH);
    private static final BlockPos MIN = new BlockPos(-19, -12, -5);

    public static final class Buffer {
        private final BlockPos.MutableBlockPos corner = new BlockPos.MutableBlockPos();

        public static Buffer buffer() {
            return new Buffer();
        }

        public boolean isEmpty() {
            return false;
        }

        public long size() {
            return 2;
        }

        public BlockPos min() {
            return corner.set(MIN);
        }

        public BlockPos max() {
            return corner.set(MIN.offset(7, 2, 4));
        }

        public BlockPos broken() {
            return null;
        }
    }

    private static AxiomSelection read(String max) throws ReflectiveOperationException {
        var type = Buffer.class;
        return new AxiomSelection.Reader(
                        type.getMethod("buffer"),
                        type.getMethod("isEmpty"),
                        type.getMethod("size"),
                        type.getMethod("min"),
                        type.getMethod(max))
                .read();
    }

    @Test
    void sparseSelectionSnapshotsEachMutableCornerAndFitsRotatedVolume() throws ReflectiveOperationException {
        AxiomSelection selection = read("max");
        assertEquals(new Box(-19, -12, -5, 8, 3, 5), selection.box());
        ShapeSettings settings = new ShapeSettings();
        settings.gen = ShapeSettings.Gen.ELLIPSOID;
        Orient turned = NORTH.turn().tip(Orient.NORTH);
        AxiomSelection.Fit fit = selection.fit(settings, turned);
        assertEquals(new AxiomPose(selection.box(), turned), fit.pose());
        assertArrayEquals(new int[] {3, 5, 8}, EditShape.of(fit.settings()).size());
        assertEquals(21, settings.e3W);
    }

    @Test
    void absentOrBrokenAdapterAndInvalidExtremaCannotFit() throws ReflectiveOperationException {
        assertEquals("curvegen.axiom.selection_failed", AxiomSelection.read().problem());
        assertEquals("curvegen.axiom.selection_failed", read("broken").problem());
        assertNotNull(AxiomSelection.of(MIN, MIN.west(), 1).problem());
        assertNotNull(AxiomSelection.of(MIN, MIN, 2).problem());
        assertNotNull(AxiomSelection.of(MIN, MIN, 0).problem());
        assertNull(AxiomSelection.of(new BlockPos(Integer.MIN_VALUE, 0, 0), new BlockPos(Integer.MAX_VALUE, 0, 0), 2)
                .box());
    }

    @Test
    void singleCellAndFloorUseInclusiveDimensionsAndScalePrivatePoints() {
        ShapeSettings settings = new ShapeSettings();
        var cell = AxiomSelection.of(MIN, MIN, 1).fit(settings, NORTH);
        assertEquals(new Box(-19, -12, -5, 1, 1, 1), cell.pose().box());
        settings.gen = ShapeSettings.Gen.BEZIER;
        settings.floor = true;
        ShapeSettings before = settings.copy();
        var floor = AxiomSelection.of(MIN, MIN.offset(19, 2, 11), 720).fit(settings, NORTH);
        assertArrayEquals(new int[] {20, 12, 3}, EditShape.of(floor.settings()).size());
        assertArrayEquals(new double[] {1, 1}, floor.settings().pts.getFirst());
        assertTrue(before.same(settings));
    }

    @Test
    void oversizedOrLockedDimensionsNeverChangeSettings() {
        ShapeSettings settings = new ShapeSettings();
        for (var gen : new ShapeSettings.Gen[] {ShapeSettings.Gen.EQUATION, ShapeSettings.Gen.EQUATION3}) {
            settings.gen = gen;
            ShapeSettings before = settings.copy();
            assertNull(AxiomSelection.of(MIN, MIN.offset(9, 9, 9), 2).fit(settings, NORTH));
            assertTrue(before.same(settings));
        }
        settings.gen = ShapeSettings.Gen.ELLIPSOID;
        assertNull(AxiomSelection.of(MIN, MIN.offset(256, 1, 1), 2).fit(settings, NORTH));
        settings.gen = ShapeSettings.Gen.ELLIPSE;
        var longBox = AxiomSelection.of(MIN, MIN.offset(64, 1, 1), 2);
        assertNull(longBox.fit(settings, NORTH.turn()));
        assertNotNull(longBox.fit(settings, NORTH));
    }
}
