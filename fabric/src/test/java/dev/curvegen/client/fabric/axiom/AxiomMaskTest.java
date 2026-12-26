package dev.curvegen.client.fabric.axiom;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AxiomMaskTest {
    static String error;
    static boolean scriptEnabled;
    static String script;
    static long lastCompile;
    static boolean open;
    static boolean throwOnTest;
    static boolean runtimeError;

    public static final class Fake {
        private int x;

        public Fake(Level level) {}

        public static Fake destination() {
            return new Fake(null);
        }

        public void position(int x, int y, int z) {
            this.x = x;
        }

        public boolean test(Fake context) {
            if (throwOnTest) throw new IllegalArgumentException();
            if (runtimeError) error = "error";
            return context.x > 0;
        }

        public static boolean isOpen() {
            return open;
        }
    }

    private static AxiomMask.Handles handles() throws ReflectiveOperationException {
        var lookup = MethodHandles.lookup();
        return new AxiomMask.Handles(
                lookup.findStatic(Fake.class, "destination", MethodType.methodType(Fake.class)),
                lookup.findConstructor(Fake.class, MethodType.methodType(void.class, Level.class)),
                lookup.findVirtual(
                        Fake.class, "position", MethodType.methodType(void.class, int.class, int.class, int.class)),
                lookup.findVirtual(Fake.class, "test", MethodType.methodType(boolean.class, Fake.class)),
                lookup.findStaticGetter(AxiomMaskTest.class, "error", String.class),
                lookup.findStaticGetter(AxiomMaskTest.class, "scriptEnabled", boolean.class),
                lookup.findStaticGetter(AxiomMaskTest.class, "script", String.class),
                lookup.findStaticGetter(AxiomMaskTest.class, "lastCompile", long.class),
                Fake.class,
                MethodHandles.dropArguments(
                        lookup.findStatic(Fake.class, "isOpen", MethodType.methodType(boolean.class)),
                        0,
                        Object.class));
    }

    @BeforeEach
    void reset() {
        error = null;
        scriptEnabled = false;
        script = null;
        lastCompile = 0;
        open = true;
        throwOnTest = false;
        runtimeError = false;
    }

    @Test
    void destinationMaskFiltersPositions() throws Exception {
        AxiomMask mask = AxiomMask.read(null, handles());
        assertTrue(mask.allows(new BlockPos(1, 2, 3)));
        assertFalse(mask.allows(new BlockPos(-1, 2, 3)));
    }

    @Test
    void activeLuaErrorsAndCompileFailuresRefuse() throws Exception {
        error = "old error";
        assertThrows(IllegalStateException.class, () -> AxiomMask.read(null, handles()));
        error = null;
        scriptEnabled = true;
        lastCompile = 1;
        assertThrows(IllegalStateException.class, () -> AxiomMask.read(null, handles()));
        open = false;
        assertTrue(AxiomMask.read(null, handles()).allows(new BlockPos(1, 0, 0)));
    }

    @Test
    void runtimeErrorPermanentlyFailsMask() throws Exception {
        AxiomMask mask = AxiomMask.read(null, handles());
        runtimeError = true;
        assertThrows(IllegalStateException.class, () -> mask.allows(BlockPos.ZERO));
        runtimeError = false;
        error = null;
        assertThrows(IllegalStateException.class, () -> mask.allows(BlockPos.ZERO));
    }

    @Test
    void invocationFailurePermanentlyFailsMask() throws Exception {
        AxiomMask mask = AxiomMask.read(null, handles());
        throwOnTest = true;
        assertThrows(IllegalStateException.class, () -> mask.allows(BlockPos.ZERO));
        throwOnTest = false;
        assertThrows(IllegalStateException.class, () -> mask.allows(BlockPos.ZERO));
    }
}
