package dev.curvegen.game;

import static org.junit.jupiter.api.Assertions.*;

import dev.curvegen.client.BlockChoices;
import dev.curvegen.core.Cushions2D;
import dev.curvegen.core.Pieces;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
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

    private static boolean clickable(int piece, int above, double y) {
        VoxelShape shape = Shapes.or(SHAPES[piece], SHAPES[above].move(0, 1, 0));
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
}
