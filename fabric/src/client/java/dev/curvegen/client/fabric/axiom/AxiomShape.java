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
    private final boolean fullConnects;
    private volatile Object geometry;
    private volatile boolean cancelled;
    private EditShape.Content content;

    AxiomShape(Orient orient, Executor executor) {
        this(orient, executor, null);
    }

    AxiomShape(Orient orient, Executor executor, ShapeSettings fitted) {
        this(orient, executor, fitted, null);
    }

    private AxiomShape(Orient orient, Executor executor, ShapeSettings fitted, AxiomShape previous) {
        this.fitted = fitted;
        ShapeSettings copy = (fitted == null ? settings : fitted).copy();
        fullConnects = PaintBlocks.fullConnects(copy, choices);
        copy.fullConnects = fullConnects;
        if (previous != null && previous.fullConnects == fullConnects) geometry = previous.geometry;
        shape = EditShape.of(copy);
        this.orient = orient;
        Catalog catalog = copy.paint.on() ? PaintBlocks.catalog(copy, choices) : null;
        solve = CompletableFuture.supplyAsync(
                () -> {
                    if (cancelled) return null;
                    if (geometry == null) geometry = shape.solve(copy, orient, () -> cancelled);
                    return geometry == null || cancelled ? null : shape.paint(geometry, copy.paint, catalog);
                },
                executor);
    }

    AxiomShape repaint(Orient expected, Executor executor) {
        if (cancelled || fitting() || !orient.equals(expected) || !choices.equals(BlockChoices.CHOICE)) return null;
        ShapeSettings next = CurveGenClient.SETTINGS.copy();
        next.paint.set(settings.paint);
        next.fullConnects = settings.fullConnects;
        return next.same(settings) ? new AxiomShape(expected, executor, null, this) : null;
    }

    boolean sharesGeometry(AxiomShape other) {
        return geometry != null && geometry == other.geometry;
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
