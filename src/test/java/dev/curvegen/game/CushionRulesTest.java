package dev.curvegen.game;

import static org.junit.jupiter.api.Assertions.*;

import dev.curvegen.client.BlockChoices;
import dev.curvegen.core.Cushions2D;
import dev.curvegen.core.Cushions3D;
import dev.curvegen.core.Pieces;
import dev.curvegen.core.Pieces3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CushionRulesTest {
    private static final VoxelShape[] SHAPES = new VoxelShape[Pieces.COUNT];

    @BeforeAll
    static void loadBlocks() throws ReflectiveOperationException {
        GameRules2Test.loadBlocks();
        for (int p = 0; p < Pieces.COUNT; p++)
            SHAPES[p] = p == Pieces.EMPTY
                    ? Shapes.empty()
                    : BlockChoices.stateFor(
                                    p,
                                    Pieces.EMPTY,
                                    Pieces.FAMILY[p] == Pieces.Family.WALL && Pieces.wallPost(p),
                                    Direction.EAST,
                                    Direction.SOUTH,
                                    0,
                                    1,
                                    false,
                                    null)
                            .getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    private static boolean upright(int p) {
        return p > Pieces.EMPTY
                && !Pieces.isFloorConnector(p)
                && p != Pieces.F_TD_U
                && p != Pieces.F_TD_D
                && (p < Pieces.F_SH_L || p > Pieces.F_SH_D)
                && (Pieces.FAMILY[p] != Pieces.Family.WALL
                        || Pieces.wallPost(p)
                        || !Pieces.wallPostRule(Pieces.wallLeft(p), Pieces.wallRight(p), Pieces.wallCovered(p)));
    }

    private static boolean possible(int state) {
        if (!Pieces3.isWall(state) || Pieces3.up(state)) return true;
        boolean n = Pieces3.side(state, Pieces3.N) > 0, e = Pieces3.side(state, Pieces3.E) > 0;
        return (n || e) && n == Pieces3.side(state, Pieces3.S) > 0 && e == Pieces3.side(state, Pieces3.W) > 0;
    }

    private static boolean clickable(int piece, int above, double y) {
        return clickable(Shapes.or(SHAPES[piece], SHAPES[above].move(0, 1, 0)), y);
    }

    private static boolean clickable(VoxelShape shape, double y) {
        for (int x = 1; x < 32; x += 2)
            for (int z = 1; z < 32; z += 2) {
                Vec3 at = new Vec3(x / 32.0, y, z / 32.0);
                BlockHitResult hit = shape.clip(at.add(0, 1 / 64.0, 0), at.add(0, -1 / 64.0, 0), BlockPos.ZERO);
                if (hit != null && hit.getDirection() == Direction.UP && !hit.isInside()) return true;
            }
        return false;
    }

    @Test
    void cushionsRestOnFacesAPlayerCanClick() {
        int seen = 0;
        for (int p = 0; p < Pieces.COUNT; p++)
            for (int above = 0; above < Pieces.COUNT; above++) {
                if (!upright(p) || (above != Pieces.EMPTY && !upright(above))) continue;
                for (int top = above == Pieces.EMPTY ? 1 : 16; top <= 16; top++) {
                    if (!Cushions2D.holds(p, above, top, 0, true)) continue;
                    seen++;
                    assertTrue(clickable(p, above, top / 16.0), p + " under " + above + " at " + top);
                }
            }
        assertTrue(seen > 500, "only " + seen);
    }

    @Test
    void cushionsHangWithinABlocksBounds() {
        for (int p = 0; p < Pieces.COUNT; p++) {
            if (!upright(p) || SHAPES[p].isEmpty()) continue;
            AABB box = SHAPES[p].bounds();
            for (int top = 1; top <= 16; top++)
                for (int side = -1; side <= 1; side++) {
                    if (!Cushions2D.holds(p, Pieces.EMPTY, top, side, false)) continue;
                    String where = p + " at " + top + " from " + side;
                    assertTrue(box.minY < top / 16.0 && box.maxY >= top / 16.0, where);
                    if (side < 0) assertEquals(1, box.maxX, where);
                    if (side > 0) assertEquals(0, box.minX, where);
                }
        }
    }

    @Test
    void solidShapesFollowTheSameRules() {
        VoxelShape[] shapes = new VoxelShape[Pieces3.COUNT];
        BlockState[] states = BlockChoices.statesFor3();
        for (int p = 0; p < Pieces3.COUNT; p++)
            shapes[p] =
                    p == Pieces3.AIR ? Shapes.empty() : states[p].getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        int[] over = {
            Pieces3.AIR,
            Pieces3.FULL,
            Pieces3.SLAB_T,
            Pieces3.SLAB_B,
            Pieces3.stair(0, Pieces3.N, Pieces3.INNER_LEFT),
            Pieces3.TRAP_OPEN,
            Pieces3.FENCE,
            Pieces3.PANE + 5,
            Pieces3.WALL_POST
        };
        int resting = 0;
        for (int p = 1; p < Pieces3.COUNT; p++) {
            if (!possible(p)) continue;
            for (int above : over)
                for (int top = above == Pieces3.AIR ? 1 : 16; top <= 16; top++) {
                    if (!Cushions3D.holds(p, above, top, -1, true)) continue;
                    resting++;
                    VoxelShape both = Shapes.or(shapes[p], shapes[above].move(0, 1, 0));
                    assertTrue(clickable(both, top / 16.0), p + " under " + above + " at " + top);
                }
        }
        assertTrue(resting > 1000, "only " + resting);
        for (int p = 1; p < Pieces3.COUNT; p++) {
            if (!possible(p)) continue;
            AABB box = shapes[p].bounds();
            for (int top = 1; top <= 16; top++)
                for (int side = -1; side < 4; side++) {
                    if (!Cushions3D.holds(p, Pieces3.AIR, top, side, false)) continue;
                    String where = p + " at " + top + " from " + side;
                    assertTrue(box.minY < top / 16.0 && box.maxY >= top / 16.0, where);
                    if (side == Pieces3.N) assertEquals(1, box.maxZ, where);
                    if (side == Pieces3.E) assertEquals(0, box.minX, where);
                    if (side == Pieces3.S) assertEquals(0, box.minZ, where);
                    if (side == Pieces3.W) assertEquals(1, box.maxX, where);
                }
        }
    }
}
