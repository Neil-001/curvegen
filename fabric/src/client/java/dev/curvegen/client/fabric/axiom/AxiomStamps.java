package dev.curvegen.client.fabric.axiom;

import dev.curvegen.client.fabric.axiom.AxiomPlan.Change;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

final class AxiomStamps {
    private static final int MAX_STAMPS = 256;

    private record Stamp(AxiomPlan plan, AxiomSelection selection) {}

    record Preview(List<Change> changes, int cleared, int masked) {}

    private final List<Stamp> stamps = new ArrayList<>();
    private int positions;

    int count() {
        return stamps.size();
    }

    String blocked(AxiomPlan plan) {
        if (!stamps.isEmpty() && stamps.getLast().plan.equals(plan)) return "curvegen.axiom.stamped";
        if (count() >= MAX_STAMPS || plan.size() > AxiomPlan.MAX_SNAPSHOT - positions)
            return "curvegen.axiom.stamp_limit";
        return null;
    }

    void add(AxiomPlan plan, AxiomSelection selection) {
        if (blocked(plan) != null) return;
        stamps.add(new Stamp(plan, selection));
        positions += plan.size();
    }

    void removeLast() {
        positions -= stamps.removeLast().plan.size();
    }

    void clear() {
        stamps.clear();
        positions = 0;
    }

    boolean valid(AxiomSelection selection, Function<BlockPos, BlockState> world, Predicate<BlockPos> allowed) {
        for (Stamp stamp : stamps) {
            if (stamp.selection != null && !stamp.selection.equals(selection) || !stamp.plan.valid(world, allowed))
                return false;
        }
        return true;
    }

    Preview preview(AxiomPlan active) {
        if (stamps.isEmpty()) return new Preview(active.changes(), active.cleared(), active.masked());
        var changes = new Long2ObjectLinkedOpenHashMap<Change>();
        var masked = new LongOpenHashSet();
        for (Stamp stamp : stamps) include(stamp.plan, changes, masked);
        if (active != null) include(active, changes, masked);
        int cleared = 0;
        for (Change change : changes.values()) {
            if (change.after().isAir()) cleared++;
            masked.remove(change.pos().asLong());
        }
        return new Preview(List.copyOf(changes.values()), cleared, masked.size());
    }

    private static void include(AxiomPlan plan, Long2ObjectLinkedOpenHashMap<Change> changes, LongOpenHashSet masked) {
        for (Change change : plan.changes()) changes.put(change.pos().asLong(), change);
        for (var skip : plan.skipped()) if (skip.masked()) masked.add(skip.pos().asLong());
    }
}
