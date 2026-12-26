package dev.curvegen.client.fabric.axiom;

import static org.junit.jupiter.api.Assertions.*;

import dev.curvegen.client.PresetStore.Preset;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.PresetData;
import dev.curvegen.core.Shape3;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.ShapeSettings.Gen;
import dev.curvegen.core.edit.Edit2D;
import dev.curvegen.core.edit.Option;
import dev.curvegen.core.edit.Orient;
import dev.curvegen.core.paint.Paint;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AxiomPanelTest {
    private final ShapeSettings settings = new ShapeSettings();
    private final AxiomPanel panel = new AxiomPanel(settings);

    @BeforeAll
    static void loadBlocks() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private Option.Number dimension(int axis) {
        EditShape shape = EditShape.of(settings);
        return panel.dimension(shape, shape.size(), axis);
    }

    @Test
    void sizesStayInShapeAxesAfterTippingAndSwitchingShapes() {
        settings.gen = Gen.ELLIPSOID;
        EditShape shape = EditShape.of(settings);
        AxiomPose pose = AxiomPose.spawn(BlockPos.ZERO, shape, Orient.facing(Orient.NORTH))
                .tip(shape, Orient.NORTH);
        dimension(1).set().accept(9);
        dimension(2).set().accept(5);
        AxiomPose resized = pose.refit(shape);
        assertArrayEquals(new int[] {21, 5, 9}, resized.box().size());
        assertEquals(pose.box().y(), resized.box().y());
        settings.gen = Gen.ELLIPSE;
        dimension(0).set().accept(15);
        assertEquals(15, settings.eW);
        assertEquals(9, settings.e3H);
        assertEquals(5, settings.e3D);
    }

    @Test
    void sameScaleOnlyLocksDerivedDimensions() {
        settings.gen = Gen.EQUATION;
        settings.xmin = "0";
        settings.xmax = "8";
        settings.ymin = "0";
        settings.ymax = "4";
        assertNotNull(dimension(1).off());
        assertNull(dimension(2).off());
        dimension(0).set().accept(16);
        assertEquals(8, dimension(1).get().getAsDouble());
        settings.gen = Gen.EQUATION3;
        assertNull(dimension(0).off());
        assertNotNull(dimension(1).off());
        assertNotNull(dimension(2).off());
        dimension(0).set().accept(20);
        assertEquals(10, dimension(1).get().getAsDouble());
        assertEquals(20, dimension(2).get().getAsDouble());
        settings.q3Lock = false;
        assertNull(dimension(1).off());
        assertNull(dimension(2).off());
    }

    @Test
    void untouchedDimensionsFollowTheShapeButCorrectionsUseTheCurrentSize() {
        AxiomFields.Draft width = new AxiomFields.Draft("25");
        assertFalse(width.update("25"));
        assertTrue(width.needsRefresh("31"));

        width.text.set("0");
        assertTrue(width.update("25"));
        assertFalse(width.needsRefresh("31"));
        assertTrue(width.update("31"));
        width.text.set("25");
        assertTrue(width.update("31"));
        assertFalse(width.needsRefresh("31"));

        width.text.set("31");
        assertFalse(width.update("31"));
        assertTrue(width.needsRefresh("35"));
    }

    @Test
    void fieldsRejectIncompleteNonFiniteAndOutOfRangeNumbers() {
        assertEquals(Edit2D.MAX_SIZE, dimension(1).max());
        assertEquals(Edit2D.MAX_DEPTH, dimension(2).max());
        settings.gen = Gen.ELLIPSOID;
        Option.Number width = dimension(0);
        assertEquals(Shape3.MAX_SIZE, width.max());
        for (String bad : new String[] {"", "-", "1e", "NaN", "Infinity", "0", "1.5", "257"})
            assertFalse(AxiomFields.valid(width, bad), bad);
        Option.Number thickness =
                (Option.Number) EditShape.of(settings).options().get(1);
        assertTrue(AxiomFields.valid(thickness, "0,0625"));
        assertFalse(AxiomFields.valid(thickness, "0.06249"));
    }

    @Test
    void presetsChangeShapeAndOnlyRestorePaintWithBlocks() {
        Preset preset = new Preset();
        preset.gen = Gen.EQUATION.name();
        preset.data = PresetData.examples().getFirst().data();
        settings.gen = Gen.ELLIPSOID;
        settings.src = "y=x";
        settings.depth = 3;
        settings.paint.source = Paint.Source.MIX;
        panel.load(preset, true);
        assertEquals(Gen.EQUATION, settings.gen);
        assertEquals("y = 2sin(x)", settings.src);
        assertEquals(3, settings.depth);
        assertEquals(Paint.Source.MIX, settings.paint.source);
        preset.blocks = Map.of();
        panel.load(preset, false);
        assertEquals(Paint.Source.MIX, settings.paint.source);
        panel.load(preset, true);
        assertEquals(Paint.Source.OFF, settings.paint.source);
    }
}
