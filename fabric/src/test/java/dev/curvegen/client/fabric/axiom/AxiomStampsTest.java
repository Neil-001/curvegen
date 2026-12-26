package dev.curvegen.client.fabric.axiom;

import static org.junit.jupiter.api.Assertions.*;

import dev.curvegen.client.edit.EditShape;
import dev.curvegen.client.fabric.axiom.AxiomPlan.Change;
import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AxiomStampsTest {
    private final BlockState stone = Blocks.STONE.defaultBlockState();
    private final BlockState air = Blocks.AIR.defaultBlockState();
    private final BlockState dirt = Blocks.DIRT.defaultBlockState();
    private final BlockPos origin = new BlockPos(-14, 80, 33);
    private final AxiomStamps stamps = new AxiomStamps();
    private boolean permitted = true;

    @BeforeAll
    static void loadBlocks() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private AxiomPlan place(BlockPos pos, BlockState state) {
        return AxiomPlan.make(
                new EditShape.Content(List.of(new EditShape.Placed(0, 0, 0, state)), List.of(), List.of(), false, null),
                pos,
                true,
                false,
                _ -> air,
                _ -> true);
    }

    @Test
    void coincidentPreviewCountsOnceAndUndoRestoresThePreviousChange() {
        var first = place(origin, stone);
        stamps.add(first, null);
        stamps.add(place(origin, stone), null);
        assertEquals(1, stamps.count());
        assertEquals(first.changes(), stamps.preview(first).changes());
        var second = place(origin, dirt);
        stamps.add(second, null);
        var moving = place(origin.east(), stone);
        assertEquals(
                List.of(new Change(origin, air, dirt), new Change(origin.east(), air, stone)),
                stamps.preview(moving).changes());
        stamps.removeLast();
        assertEquals(first.changes(), stamps.preview(null).changes());
        stamps.clear();
        assertEquals(0, stamps.count());
        assertEquals(moving.changes(), stamps.preview(moving).changes());
        assertTrue(stamps.valid(null, _ -> fail(), _ -> fail()));
    }

    @Test
    void latestRealChangeWinsForCarveAndSolidsWithoutCountingMaskedBlocksTwice() {
        var content = new EditShape.Content(
                List.of(new EditShape.Placed(0, 0, 0, stone), new EditShape.Placed(1, 0, 0, stone)),
                List.of(),
                List.of(BlockPos.ZERO.east(2)),
                false,
                null);
        var first = AxiomPlan.make(content, origin, true, true, _ -> dirt, p -> !p.equals(origin.east()));
        var second = AxiomPlan.make(
                new EditShape.Content(
                        List.of(new EditShape.Placed(2, 0, 0, stone), new EditShape.Placed(1, 0, 0, stone)),
                        List.of(),
                        List.of(BlockPos.ZERO),
                        false,
                        null),
                origin,
                true,
                true,
                _ -> dirt,
                p -> !p.equals(origin.east()));
        stamps.add(first, null);
        var shown = stamps.preview(second);
        assertEquals(1, shown.cleared());
        assertEquals(1, shown.masked());
        assertEquals(2, shown.changes().size());
        assertTrue(shown.changes().contains(new Change(origin, dirt, air)));
        assertTrue(shown.changes().contains(new Change(origin.east(2), dirt, stone)));
        stamps.add(second, null);
        assertEquals(shown, stamps.preview(second));
        assertTrue(stamps.valid(null, _ -> dirt, p -> !p.equals(origin.east())));
        assertFalse(stamps.valid(null, _ -> dirt, _ -> true));
    }

    @Test
    void holesProtectedAndUnchangedBlocksDoNotEraseEarlierChanges() {
        var world = Map.of(origin, dirt, origin.east(), stone);
        var prior = AxiomPlan.make(
                new EditShape.Content(
                        List.of(
                                new EditShape.Placed(0, 0, 0, stone),
                                new EditShape.Placed(1, 0, 0, dirt),
                                new EditShape.Placed(2, 0, 0, stone)),
                        List.of(),
                        List.of(),
                        false,
                        null),
                origin,
                true,
                false,
                p -> world.getOrDefault(p, air),
                _ -> true);
        stamps.add(prior, null);
        var next = AxiomPlan.make(
                new EditShape.Content(
                        List.of(
                                new EditShape.Placed(0, 0, 0, stone), new EditShape.Placed(1, 0, 0, stone),
                                new EditShape.Placed(2, 0, 0, air), new EditShape.Placed(3, 0, 0, dirt)),
                        List.of(),
                        List.of(BlockPos.ZERO.east(2)),
                        false,
                        null),
                origin,
                false,
                true,
                p -> world.getOrDefault(p, air),
                _ -> true);
        var shown = stamps.preview(next);
        assertTrue(shown.changes().containsAll(prior.changes()));
        assertEquals(4, shown.changes().size());
        assertEquals(0, shown.cleared());
        stamps.clear();
        stamps.add(next, null);
        assertFalse(stamps.valid(null, p -> p.equals(origin) ? stone : world.getOrDefault(p, air), _ -> true));
    }

    @Test
    void anyStaleSnapshotRefusesTheBatchIncludingCoveredAndUnloadedPositions() {
        var fit = AxiomSelection.of(origin, origin, 1);
        stamps.add(place(origin, stone), fit);
        stamps.add(place(origin.east(), dirt), null);
        assertTrue(stamps.valid(fit, _ -> air, _ -> true));
        assertFalse(stamps.valid(fit, p -> p.equals(origin) ? stone : air, _ -> true));
        assertFalse(stamps.valid(fit, _ -> air, p -> !p.equals(origin)));
        assertFalse(stamps.valid(null, _ -> air, _ -> true));
        assertThrows(
                IndexOutOfBoundsException.class,
                () -> stamps.valid(
                        fit,
                        p -> {
                            if (p.equals(origin)) throw new IndexOutOfBoundsException();
                            return air;
                        },
                        _ -> true));
        stamps.add(place(origin, dirt), null);
        assertFalse(stamps.valid(null, _ -> air, _ -> true));
    }

    @Test
    void onlyStampingRequiresTheExactStateOfProtectedBlocksThatStayProtected() {
        var content = new EditShape.Content(
                List.of(new EditShape.Placed(0, 0, 0, stone), new EditShape.Placed(1, 0, 0, stone)),
                List.of(),
                List.of(),
                false,
                null);
        var before = AxiomPlan.make(content, origin, false, false, p -> p.equals(origin) ? dirt : air, _ -> true);
        var after = AxiomPlan.make(content, origin, false, false, p -> p.equals(origin) ? stone : air, _ -> true);
        var freed = AxiomPlan.make(content, origin, false, false, _ -> air, _ -> true);
        assertTrue(before.matches(after, false));
        assertFalse(before.matches(after, true));
        assertFalse(before.matches(freed, false));
    }

    @Test
    void stagingIsBoundedAndRemovingAStampReleasesCapacity() {
        for (int i = 0; i < 256; i++) stamps.add(place(origin.east(i), stone), null);
        var next = place(origin, stone);
        assertNotNull(stamps.blocked(next));
        stamps.removeLast();
        assertNull(stamps.blocked(next));
        stamps.clear();
        var oversized = AxiomPlan.make(
                new EditShape.Content(
                        List.of(new EditShape.Placed(0, 0, 0, stone)),
                        List.of(),
                        java.util.Collections.nCopies(AxiomPlan.MAX_SNAPSHOT, BlockPos.ZERO.above()),
                        false,
                        null),
                origin,
                true,
                true,
                _ -> air,
                _ -> true);
        assertEquals(1, oversized.changes().size());
        assertTrue(oversized.skipped().isEmpty());
        assertNotNull(stamps.blocked(oversized));
    }

    @Test
    void placementAccessChecksLivePermissions() throws ReflectiveOperationException {
        var check = MethodHandles.lookup()
                .findGetter(AxiomStampsTest.class, "permitted", boolean.class)
                .bindTo(this);
        var access = new AxiomAccess(List.of(MethodHandles.constant(boolean.class, true), check));
        assertTrue(access.allowed());
        permitted = false;
        assertFalse(access.allowed());
    }
}
