package dev.curvegen.client.fabric.axiom;

import static org.junit.jupiter.api.Assertions.*;

import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.ColorIndex;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.core.Pieces.Family;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Orient;
import dev.curvegen.core.paint.Paint;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AxiomMatchTest {
    private final ShapeSettings settings = CurveGenClient.SETTINGS;
    private final ShapeSettings before = settings.copy();
    private final Map<Family, Block> choices = new EnumMap<>(BlockChoices.CHOICE);
    private final int color = BlockChoices.pickedColor;

    @BeforeAll
    static void loadBlocks() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void restore() {
        settings.set(before);
        BlockChoices.CHOICE.putAll(choices);
        BlockChoices.pickedColor = color;
        ColorIndex.clear();
    }

    @Test
    void pinsTheActiveStairsButBuildsTheirStatesFromTheCurve() {
        settings.eW = 11;
        settings.eH = 7;
        Orient facing = Orient.facing(Orient.NORTH);
        AxiomShape old = new AxiomShape(facing, Runnable::run);
        BlockState active = Blocks.CHERRY_STAIRS
                .defaultBlockState()
                .setValue(StairBlock.FACING, Direction.NORTH)
                .setValue(StairBlock.HALF, Half.TOP)
                .setValue(StairBlock.WATERLOGGED, true);
        AxiomMatch match = AxiomMatch.read(() -> active);
        assertTrue(match.apply());
        assertFalse(old.current(facing));
        assertEquals(ColorIndex.of(Blocks.CHERRY_STAIRS), BlockChoices.pickedColor);
        for (Family f : BlockChoices.FAMILIES)
            assertSame(
                    f == Family.STAIRS ? Blocks.CHERRY_STAIRS : BlockChoices.closest(f, BlockChoices.pickedColor),
                    BlockChoices.CHOICE.get(f));
        var stairs = new AxiomShape(facing, Runnable::run)
                .content().blocks().stream()
                        .map(p -> p.state())
                        .filter(s -> s.is(Blocks.CHERRY_STAIRS))
                        .toList();
        assertTrue(stairs.stream().anyMatch(s -> s.getValue(StairBlock.HALF) == Half.BOTTOM));
        assertTrue(stairs.stream()
                .allMatch(s -> s.getValue(StairBlock.FACING).getAxis() == Direction.Axis.X
                        && !s.getValue(StairBlock.WATERLOGGED)));
        assertFalse(match.apply());
    }

    @Test
    void exactFullBlockChangesConnectionsWithoutChangingPaintOrPieceToggles() {
        settings.paint.seed = 789;
        settings.slab = false;
        settings.cushionColor = "blue";
        ShapeSettings expected = settings.copy();
        expected.cushionColor = ShapeSettings.MATCH_BLOCKS;
        for (Block block : new Block[] {Blocks.OAK_LEAVES, Blocks.OAK_PLANKS}) {
            assertTrue(AxiomMatch.read(block::defaultBlockState).apply());
            assertSame(block, BlockChoices.CHOICE.get(Family.FULL));
            expected.fullConnects = block == Blocks.OAK_PLANKS;
            assertTrue(expected.same(settings));
        }
        assertTrue(AxiomMatch.read(Blocks.CHERRY_SLAB::defaultBlockState).apply());
        assertSame(Blocks.CHERRY_SLAB, BlockChoices.CHOICE.get(Family.SLAB));
        assertFalse(settings.slab);
    }

    @Test
    void rejectsMissingUnsafeAndUnsupportedBlocksWithoutChangingAnything() {
        for (Block block :
                new Block[] {Blocks.AIR, Blocks.BARRIER, Blocks.BEDROCK, Blocks.COMMAND_BLOCK, Blocks.SAND, Blocks.TORCH
                }) {
            AxiomMatch match = AxiomMatch.read(block::defaultBlockState);
            assertEquals("curvegen.axiom.match_unsupported", match.problem());
            assertFalse(match.apply());
        }
        assertFalse(AxiomMatch.read(() -> null).apply());
        AxiomMatch missing = AxiomMatch.read(() -> {
            throw new NoSuchMethodError();
        });
        assertEquals("curvegen.axiom.match_unavailable", missing.problem());
        assertFalse(missing.apply());
        assertEquals(choices, BlockChoices.CHOICE);
        assertEquals(color, BlockChoices.pickedColor);
        assertTrue(before.same(settings));
    }

    @Test
    void incompatibleLastChoiceLeavesTheWholePaletteUntouched() {
        AxiomMatch invalid = new AxiomMatch(Blocks.CHERRY_STAIRS, Family.ROD, null);
        assertThrows(IllegalStateException.class, invalid::apply);
        assertEquals(choices, BlockChoices.CHOICE);
        assertEquals(color, BlockChoices.pickedColor);
        assertTrue(before.same(settings));
    }

    @Test
    void paintBlocksMatchingEvenIfEnabledBetweenReadAndClick() {
        AxiomMatch match = AxiomMatch.read(Blocks.CHERRY_STAIRS::defaultBlockState);
        settings.paint.source = Paint.Source.MIX;
        ShapeSettings painted = settings.copy();
        assertEquals(
                "curvegen.axiom.match_paint",
                AxiomMatch.read(Blocks.STONE::defaultBlockState).problem());
        assertFalse(match.apply());
        assertEquals(choices, BlockChoices.CHOICE);
        assertEquals(color, BlockChoices.pickedColor);
        assertTrue(painted.same(settings));
    }
}
