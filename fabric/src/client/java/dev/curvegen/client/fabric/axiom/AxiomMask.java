package dev.curvegen.client.fabric.axiom;

import dev.curvegen.CurveGen;
import dev.curvegen.client.Lang;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

final class AxiomMask {
    record Handles(
            MethodHandle destination,
            MethodHandle context,
            MethodHandle position,
            MethodHandle test,
            MethodHandle luaError,
            MethodHandle useScript,
            MethodHandle script,
            MethodHandle lastCompile,
            MethodHandle isOpen) {}

    private static boolean warned;
    private final Handles handles;
    private final Object mask;
    private final Object context;

    private AxiomMask(Handles handles, Object mask, Object context) {
        this.handles = handles;
        this.mask = mask;
        this.context = context;
    }

    static AxiomMask read(Level level) {
        Handles handles;
        try {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Class<?> manager = Class.forName("com.moulberry.axiom.mask.MaskManager");
            Class<?> element = Class.forName("com.moulberry.axiom.mask.MaskElement");
            Class<?> context = Class.forName("com.moulberry.axiom.mask.MaskContext");
            Class<?> toolWindow = Class.forName("com.moulberry.axiom.editor.windows.global_mask.ToolMaskWindow");
            Class<?> windowType = Class.forName("com.moulberry.axiom.editor.EditorWindowType");
            MethodHandles.Lookup windowLookup = MethodHandles.privateLookupIn(toolWindow, MethodHandles.lookup());
            handles = new Handles(
                    lookup.findStatic(manager, "getDestMask", MethodType.methodType(element)),
                    lookup.findConstructor(context, MethodType.methodType(void.class, Level.class)),
                    lookup.findVirtual(
                            context, "setPosition", MethodType.methodType(void.class, int.class, int.class, int.class)),
                    lookup.findVirtual(element, "test", MethodType.methodType(boolean.class, context)),
                    lookup.findStaticGetter(toolWindow, "luaExecutionError", String.class),
                    lookup.findStaticGetter(manager, "useLuaScript", boolean.class),
                    lookup.findStaticGetter(manager, "luaScript", String.class),
                    windowLookup.findStaticGetter(toolWindow, "lastLuaCompile", long.class),
                    lookup.findVirtual(windowType, "isOpen", MethodType.methodType(boolean.class))
                            .bindTo(lookup.findStaticGetter(windowType, "TOOL_MASKS", windowType)
                                    .invoke()));
        } catch (Throwable e) {
            throw failure(e);
        }
        return read(level, handles);
    }

    static AxiomMask read(Level level, Handles handles) {
        try {
            if (!invalid(handles)) {
                Object mask = handles.destination.invoke();
                Object context = handles.context.invoke(level);
                if (!invalid(handles)) return new AxiomMask(handles, mask, context);
            }
        } catch (Throwable e) {
            throw failure(e);
        }
        throw new IllegalStateException();
    }

    boolean allows(BlockPos pos) {
        try {
            handles.position.invoke(context, pos.getX(), pos.getY(), pos.getZ());
            Object before = handles.luaError.invoke();
            boolean allowed = (boolean) handles.test.invoke(mask, context);
            Object after = handles.luaError.invoke();
            if ((after == null || after == before) && !invalid(handles)) return allowed;
        } catch (Throwable e) {
            throw failure(e);
        }
        throw new IllegalStateException();
    }

    private static IllegalStateException failure(Throwable cause) {
        if (cause instanceof VirtualMachineError error) throw error;
        if (!warned) {
            warned = true;
            CurveGen.LOGGER.warn(Lang.tr("curvegen.axiom.masked"), cause);
        }
        return new IllegalStateException(cause);
    }

    private static boolean invalid(Handles handles) throws Throwable {
        return (boolean) handles.isOpen.invoke()
                && (handles.luaError.invoke() != null
                        || ((boolean) handles.useScript.invoke()
                                && handles.script.invoke() == null
                                && (long) handles.lastCompile.invoke() > 0));
    }
}
