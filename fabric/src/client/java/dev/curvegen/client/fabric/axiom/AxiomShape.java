package dev.curvegen.client.fabric.axiom;

import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.PaintBlocks;
import dev.curvegen.client.chroma.Chroma;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.Pieces.Family;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Orient;
import dev.curvegen.core.paint.Catalog;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.world.level.block.Block;

final class AxiomShape {
    private final ShapeSettings settings = CurveGenClient.SETTINGS.copy();
    private ShapeSettings fitted;
    private final Map<Family, Block> choices = new EnumMap<>(BlockChoices.CHOICE);
    private final int matcher = Chroma.matcherVersion();
    private final EditShape shape;
    private final Orient orient;
    private final CompletableFuture<Object> solve;
    private volatile boolean cancelled;
    private EditShape.Content content;

    AxiomShape(Orient orient, Executor executor) {
        this(orient, executor, null);
    }

    AxiomShape(Orient orient, Executor executor, ShapeSettings fitted) {
        this.fitted = fitted;
        ShapeSettings copy = (fitted == null ? settings : fitted).copy();
        copy.fullConnects = BlockChoices.fullConnects(copy);
        shape = EditShape.of(copy);
        this.orient = orient;
        Catalog catalog = copy.paint.on() ? PaintBlocks.catalog(copy) : null;
        solve = CompletableFuture.supplyAsync(
                () -> {
                    if (cancelled) return null;
                    Object result = shape.solve(copy, orient, () -> cancelled);
                    return result == null || cancelled ? null : shape.paint(result, copy.paint, catalog);
                },
                executor);
    }

    boolean fitting() {
        return fitted != null;
    }

    void acceptFit() {
        if (fitted == null) return;
        settings.set(fitted);
        CurveGenClient.SETTINGS.set(fitted);
        fitted = null;
    }

    boolean current(Orient expected) {
        ShapeSettings live = CurveGenClient.SETTINGS;
        if (!fitting()) settings.overwrite = live.overwrite;
        return !cancelled
                && orient.equals(expected)
                && settings.same(live)
                && choices.equals(BlockChoices.CHOICE)
                && (!live.paint.on() || matcher == Chroma.matcherVersion());
    }

    void cancel() {
        cancelled = true;
    }

    boolean ready() {
        return solve.isDone();
    }

    EditShape.Content content() {
        if (content == null) content = shape.build(solve.join(), orient);
        return content;
    }
}
