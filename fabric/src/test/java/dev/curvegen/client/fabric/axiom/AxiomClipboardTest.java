package dev.curvegen.client.fabric.axiom;

import static dev.curvegen.client.Lang.tr;
import static org.junit.jupiter.api.Assertions.*;

import com.moulberry.axiomclientapi.IAxiomWorldRenderContext;
import com.moulberry.axiomclientapi.regions.BlockRegion;
import dev.curvegen.PlacedCushion;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.core.Message;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AxiomClipboardTest {
    private boolean allowed = true;
    private Region copied;
    private final BlockState stair = Blocks.OAK_STAIRS
            .defaultBlockState()
            .setValue(StairBlock.HALF, Half.TOP)
            .setValue(StairBlock.FACING, Direction.EAST);
    private final List<EditShape.Placed> blocks = List.of(
            new EditShape.Placed(-1, 4, 0, stair),
            new EditShape.Placed(1, 0, 0, Blocks.AIR.defaultBlockState()),
            new EditShape.Placed(2, 1, -1, Blocks.MOSSY_COBBLESTONE.defaultBlockState()));
    private final EditShape.Content content =
            new EditShape.Content(blocks, List.of(), List.of(BlockPos.ZERO), false, null);

    @BeforeAll
    static void loadBlocks() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    public int set(
            Region region, Long2ObjectMap<?> blockEntities, List<?> entities, String name, float yaw, boolean air) {
        assertTrue(blockEntities.isEmpty());
        assertTrue(entities.isEmpty());
        assertFalse(air);
        copied = region;
        return 1;
    }

    private AxiomClipboard clipboard() throws ReflectiveOperationException {
        var lookup = MethodHandles.lookup();
        var check = lookup.findGetter(AxiomClipboardTest.class, "allowed", boolean.class)
                .bindTo(this);
        var setter = lookup.findVirtual(
                        AxiomClipboardTest.class,
                        "set",
                        MethodType.methodType(
                                int.class,
                                Region.class,
                                Long2ObjectMap.class,
                                List.class,
                                String.class,
                                float.class,
                                boolean.class))
                .bindTo(this);
        return new AxiomClipboard(new AxiomClipboard.Access(new AxiomAccess(List.of(check)), setter));
    }

    @Test
    void preservesLocalOffsetsAndStatesWithoutCarvingOrClearingTheClipboard() throws Exception {
        assertEquals(tr("curvegen.axiom.copied", 2), clipboard().copy(content, Region::new));
        assertEquals(
                Map.of(
                        new BlockPos(-1, 4, 0),
                        stair,
                        new BlockPos(2, 1, -1),
                        Blocks.MOSSY_COBBLESTONE.defaultBlockState()),
                copied.blocks);
    }

    @Test
    void rechecksPermissionBeforeCopyAndLeavesThePreviousRegionAlone() throws Exception {
        AxiomClipboard clipboard = clipboard();
        clipboard.copy(content, Region::new);
        Region first = copied;
        assertNull(clipboard.blocked(content));
        allowed = false;
        assertEquals(tr("curvegen.axiom.copy_denied"), clipboard.copy(content, () -> fail()));
        assertSame(first, copied);
        assertEquals(2, first.count());
        allowed = true;
        assertNull(clipboard.blocked(content));
    }

    @Test
    void rejectsInvalidEmptyAndCushionedShapesBeforeAllocating() throws Exception {
        var cushion = new PlacedCushion(BlockPos.ZERO, 1, null, DyeColor.BLUE);
        for (var shape : List.of(
                new EditShape.Content(blocks, List.of(cushion), List.of(), false, null),
                new EditShape.Content(blocks, List.of(), List.of(), false, Message.of("curvegen.editor.empty")),
                new EditShape.Content(List.of(), List.of(), List.of(BlockPos.ZERO), false, null))) {
            assertNotNull(clipboard().blocked(shape));
            clipboard().copy(shape, () -> fail());
        }
        assertNull(copied);
    }

    @Test
    void incompatibleClipboardDisablesFurtherCopies() {
        var incompatible = new AxiomClipboard(
                new AxiomClipboard.Access(new AxiomAccess(List.of()), MethodHandles.constant(int.class, 1)));
        assertNull(incompatible.blocked(content));
        assertEquals(tr("curvegen.axiom.copy_unavailable"), incompatible.copy(content, Region::new));
        assertEquals(tr("curvegen.axiom.copy_unavailable"), incompatible.blocked(content));
    }

    private static final class Region implements BlockRegion {
        final Map<BlockPos, BlockState> blocks = new HashMap<>();

        @Override
        public void addBlock(int x, int y, int z, BlockState state) {
            blocks.put(new BlockPos(x, y, z), state);
        }

        @Override
        public void clear() {
            blocks.clear();
        }

        @Override
        public int count() {
            return blocks.size();
        }

        @Override
        public boolean isEmpty() {
            return blocks.isEmpty();
        }

        @Override
        public void addBlockIfNotPresent(int x, int y, int z, BlockState state) {
            fail();
        }

        @Override
        public BlockPos min() {
            return fail();
        }

        @Override
        public BlockPos max() {
            return fail();
        }

        @Override
        public void render(IAxiomWorldRenderContext context, Vec3 offset, float opacity, float outline) {
            fail();
        }
    }
}
