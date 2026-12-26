package dev.curvegen.client.fabric.axiom;

import static org.junit.jupiter.api.Assertions.*;

import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.MixSources;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Orient;
import dev.curvegen.core.paint.Paint;
import dev.curvegen.core.paint.Pattern;
import dev.curvegen.core.paint.Patterns;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AxiomPaintTest {
    private final ShapeSettings live = CurveGenClient.SETTINGS;
    private final ShapeSettings before = live.copy();
    private final Orient orient = Orient.facing(Orient.EAST);

    @BeforeAll
    static void loadBlocks() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void restore() {
        live.set(before);
    }

    @Test
    void savedPatternsKeepTheirOrderAndIncludeMissingBundledAndEmbeddedSourcesOnce() {
        var previous = MixSources.patterns;
        try {
            Pattern saved = Pattern.of("saved", new Pattern.Cell[][] {{Pattern.Cell.colour(123)}});
            Pattern embedded = Pattern.of("embedded", new Pattern.Cell[][] {{Pattern.Cell.colour(456)}});
            MixSources.patterns = () -> List.of(saved, Patterns.LATTICE);
            List<Pattern> sources = AxiomPaint.patterns(embedded);
            assertEquals(List.of(saved, Patterns.LATTICE), sources.subList(0, 2));
            assertTrue(sources.containsAll(Patterns.BUNDLED));
            assertTrue(sources.contains(embedded));
            assertEquals(Patterns.BUNDLED.size() + 2, sources.size());
        } finally {
            MixSources.patterns = previous;
        }
    }

    private AxiomShape repaint(AxiomShape old, boolean reuse) {
        AxiomShape next = old.repaint(orient, Runnable::run);
        assertNotNull(next);
        assertEquals(reuse, old.sharesGeometry(next));
        old.cancel();
        assertTrue(next.current(orient));
        assertEquals(new AxiomShape(orient, Runnable::run).content(), next.content());
        return next;
    }

    @Test
    void openingHolesAndTurningPaintOffPreservePoseAndMatchFreshSolves() {
        for (var gen : List.of(ShapeSettings.Gen.ELLIPSE, ShapeSettings.Gen.ELLIPSOID)) {
            live.set(new ShapeSettings());
            live.gen = gen;
            live.eMode = ShapeSettings.EllipseMode.FILLED;
            live.eW = live.e3W = 12;
            live.eH = live.e3H = 9;
            live.e3D = 7;
            live.carve = true;
            AxiomPose pose = AxiomPose.spawn(new BlockPos(-8, 73, 12), EditShape.of(live), orient)
                    .moved(2, 4, -3);
            AxiomShape plain = new AxiomShape(orient, Runnable::run);
            EditShape.Content original = plain.content();
            live.paint.source = Paint.Source.PATTERN;
            live.paint.pattern = Patterns.LATTICE;
            live.paint.empty = Paint.Empty.OPEN;
            AxiomShape holes = repaint(plain, true);
            assertEquals(pose, pose.refit(EditShape.of(live)));
            Set<BlockPos> remaining = holes.content().blocks().stream()
                    .map(b -> pose.origin().offset(b.dx(), b.dy(), b.dz()))
                    .collect(Collectors.toSet());
            assertFalse(remaining.isEmpty());
            assertTrue(remaining.size() < original.blocks().size());
            var plan = AxiomPlan.make(
                    holes.content(), pose.origin(), true, true, _ -> Blocks.DIRT.defaultBlockState(), _ -> true);
            for (var block : original.blocks()) {
                BlockPos pos = pose.origin().offset(block.dx(), block.dy(), block.dz());
                if (!remaining.contains(pos))
                    assertTrue(plan.changes().stream().noneMatch(c -> c.pos().equals(pos)));
            }
            live.paint.source = Paint.Source.MIX;
            AxiomShape mix = repaint(holes, true);
            live.paint.source = Paint.Source.OFF;
            AxiomShape off = repaint(mix, true);
            assertEquals(original, off.content());
            live.paint.source = Paint.Source.PATTERN;
            assertEquals(holes.content(), repaint(off, true).content());
        }
    }

    @Test
    void connectivityIsDerivedEvenWhenTheLiveFlagIsStale() {
        live.set(new ShapeSettings());
        AxiomShape plain = new AxiomShape(orient, Runnable::run);
        live.paint.source = Paint.Source.PATTERN;
        live.paint.pattern = Pattern.of("leaves", new Pattern.Cell[][] {{Pattern.Cell.block("minecraft:oak_leaves")}});
        assertFalse(BlockChoices.fullConnects(live));
        AxiomShape leaves = repaint(plain, false);
        live.fullConnects = false;
        live.paint.turn = 90;
        AxiomShape turned = repaint(leaves, true);
        live.paint.source = Paint.Source.OFF;
        repaint(turned, false);
    }

    @Test
    void rapidRepaintsDiscardSupersededWorkAndRejectOtherChanges() {
        live.set(new ShapeSettings());
        AxiomShape initial = new AxiomShape(orient, Runnable::run);
        ArrayDeque<Runnable> jobs = new ArrayDeque<>();
        live.paint.source = Paint.Source.PATTERN;
        AxiomShape first = initial.repaint(orient, jobs::add);
        initial.cancel();
        live.paint.turn = 90;
        assertFalse(first.current(orient));
        assertNull(first.repaint(orient.turn(), jobs::add));
        live.eH++;
        assertNull(first.repaint(orient, jobs::add));
        live.eH--;
        AxiomShape last = first.repaint(orient, jobs::add);
        first.cancel();
        assertTrue(initial.sharesGeometry(last));
        assertNull(first.repaint(orient, jobs::add));
        jobs.remove().run();
        assertFalse(last.ready());
        jobs.remove().run();
        assertTrue(last.current(orient));
        assertEquals(new AxiomShape(orient, Runnable::run).content(), last.content());
        AxiomShape fit = new AxiomShape(orient, Runnable::run, live.copy());
        live.paint.source = Paint.Source.OFF;
        assertNull(fit.repaint(orient, jobs::add));
    }
}
