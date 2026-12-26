package dev.curvegen.client.fabric.axiom;

import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.ColorIndex;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.core.Pieces.Family;
import dev.curvegen.core.ShapeSettings;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

record AxiomMatch(Block block, Family family, String problem) {
    private static final ShapeSettings S = CurveGenClient.SETTINGS;

    static AxiomMatch read(Supplier<BlockState> active) {
        if (S.paint.on()) return new AxiomMatch(null, null, "curvegen.axiom.match_paint");
        try {
            BlockState state = active.get();
            if (state != null && !state.isAir()) {
                Block block = state.getBlock();
                for (Family f : BlockChoices.FAMILIES)
                    if (BlockChoices.fits(block, f)) return new AxiomMatch(block, f, null);
            }
            return new AxiomMatch(null, null, "curvegen.axiom.match_unsupported");
        } catch (RuntimeException | LinkageError _) {
            return new AxiomMatch(null, null, "curvegen.axiom.match_unavailable");
        }
    }

    boolean apply() {
        if (problem != null || S.paint.on()) return false;
        int rgb = ColorIndex.of(block);
        Map<Family, Block> choices = new EnumMap<>(Family.class);
        for (Family f : BlockChoices.FAMILIES) {
            Block choice = f == family ? block : BlockChoices.closest(f, rgb);
            if (choice == null || !BlockChoices.fits(choice, f)) throw new IllegalStateException(f.name());
            choices.put(f, choice);
        }
        boolean connects = BlockChoices.connects(choices.get(Family.FULL));
        boolean changed = !choices.equals(BlockChoices.CHOICE)
                || S.fullConnects != connects
                || !ShapeSettings.MATCH_BLOCKS.equals(S.cushionColor);
        BlockChoices.CHOICE.putAll(choices);
        BlockChoices.pickedColor = rgb;
        S.cushionColor = ShapeSettings.MATCH_BLOCKS;
        S.fullConnects = connects;
        return changed;
    }
}
