package dev.curvegen.client.fabric.axiom;

import static org.junit.jupiter.api.Assertions.*;

import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Orient;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AxiomPlanTest {
    @BeforeAll
    static void loadBlocks() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void filterBothCarveAndPlacementAtWorldCoordinates() {
        BlockPos at = new BlockPos(-9, 75, 32);
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState stair = Blocks.OAK_STAIRS.defaultBlockState();
        EditShape.Content content = new EditShape.Content(
                List.of(
                        new EditShape.Placed(-1, 0, 0, stair), new EditShape.Placed(1, 0, 0, stair),
                        new EditShape.Placed(2, 0, 0, stair), new EditShape.Placed(3, 0, 0, stair)),
                List.of(),
                List.of(BlockPos.ZERO, BlockPos.ZERO.above(), BlockPos.ZERO.below()),
                false,
                null);
        Map<BlockPos, BlockState> world = Map.of(at, stone, at.above(), stone, at.east(), stone, at.east(3), stair);
        AxiomPlan plan = AxiomPlan.make(
                content,
                at,
                false,
                true,
                p -> world.getOrDefault(p, air),
                p -> !p.equals(at.above()) && !p.equals(at.east(2)));
        assertEquals(1, plan.cleared());
        assertEquals(2, plan.masked());
        assertEquals(
                List.of(new AxiomPlan.Change(at, stone, air), new AxiomPlan.Change(at.west(), air, stair)),
                plan.changes());
        AxiomPlan replace = AxiomPlan.make(content, at, true, false, p -> world.getOrDefault(p, air), _ -> true);
        assertEquals(0, replace.cleared());
        assertEquals(3, replace.changes().size());
        assertTrue(replace.changes().contains(new AxiomPlan.Change(at.east(), stone, stair)));
    }

    @Test
    void changedBlockOrMaskInvalidatesThePreviewEvenIfTheCountIsTheSame() {
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState dirt = Blocks.DIRT.defaultBlockState();
        EditShape.Content content = new EditShape.Content(
                List.of(new EditShape.Placed(0, 0, 0, stone), new EditShape.Placed(1, 0, 0, stone)),
                List.of(),
                List.of(),
                false,
                null);
        AxiomPlan preview = AxiomPlan.make(content, BlockPos.ZERO, true, false, _ -> dirt, p -> p.getX() == 0);
        assertEquals(preview, AxiomPlan.make(content, BlockPos.ZERO, true, false, _ -> dirt, p -> p.getX() == 0));
        assertNotEquals(
                preview,
                AxiomPlan.make(
                        content, BlockPos.ZERO, true, false, _ -> Blocks.AIR.defaultBlockState(), p -> p.getX() == 0));
        assertNotEquals(preview, AxiomPlan.make(content, BlockPos.ZERO, true, false, _ -> dirt, p -> p.getX() == 1));
    }

    @Test
    void solvedShapesKeepTheirOrientationAndRejectStaleSettings() {
        ShapeSettings live = CurveGenClient.SETTINGS;
        ShapeSettings before = live.copy();
        try {
            for (ShapeSettings.Gen gen : List.of(ShapeSettings.Gen.ELLIPSE, ShapeSettings.Gen.ELLIPSOID)) {
                live.gen = gen;
                Orient orient = Orient.facing(Orient.EAST);
                AxiomShape shape = new AxiomShape(orient, Runnable::run);
                assertTrue(shape.ready());
                assertTrue(shape.current(orient));
                assertFalse(shape.content().blocks().isEmpty());
                BlockPos origin = AxiomPose.spawn(BlockPos.ZERO, EditShape.of(live), orient)
                        .origin();
                assertEquals(0, origin.getY());
                assertEquals(gen == ShapeSettings.Gen.ELLIPSE ? -live.eW / 2 : -live.e3W / 2, origin.getZ());
                assertFalse(shape.current(orient.turn()));
                live.overwrite = !live.overwrite;
                assertTrue(shape.current(orient));
                live.carve = !live.carve;
                assertFalse(shape.current(orient));
            }
        } finally {
            live.set(before);
        }
    }

    @Test
    void pendingFitOnlyPublishesSettingsAfterPreviewValidation() {
        ShapeSettings live = CurveGenClient.SETTINGS;
        ShapeSettings before = live.copy();
        try {
            Orient orient = Orient.facing(Orient.NORTH);
            live.gen = ShapeSettings.Gen.ELLIPSE;
            live.eW = 12;
            ShapeSettings fitted = live.copy();
            fitted.eW = 6;
            ArrayDeque<Runnable> jobs = new ArrayDeque<>();
            AxiomShape old = new AxiomShape(orient, jobs::add, fitted);
            live.eW = 15;
            jobs.remove().run();
            assertFalse(old.current(orient));
            assertEquals(15, live.eW);

            AxiomShape fresh = new AxiomShape(orient, Runnable::run, fitted);
            assertTrue(fresh.fitting());
            assertTrue(fresh.current(orient));
            assertFalse(fresh.content().blocks().isEmpty());
            assertEquals(15, live.eW);
            fresh.acceptFit();
            assertEquals(6, live.eW);
            assertTrue(fresh.current(orient));
            assertFalse(fresh.fitting());
        } finally {
            live.set(before);
        }
    }

    @Test
    void cancelledSolveCannotBeReusedWhenTheMenuReturnsWithIdenticalSettings() {
        Orient orient = Orient.facing(Orient.NORTH);
        ArrayDeque<Runnable> jobs = new ArrayDeque<>();
        AxiomShape old = new AxiomShape(orient, jobs::add);
        assertFalse(old.ready());
        old.cancel();
        AxiomShape fresh = new AxiomShape(orient, jobs::add);
        jobs.remove().run();
        assertFalse(old.current(orient));
        assertFalse(fresh.ready());
        jobs.remove().run();
        assertTrue(fresh.current(orient));
        assertFalse(fresh.content().blocks().isEmpty());
    }
}
