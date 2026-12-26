package dev.curvegen.client.fabric.axiom;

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
            Object window,
            MethodHandle isOpen) {}

    private final Handles handles;
    private final Object mask;
    private final Object context;
    private boolean failed;

    private AxiomMask(Handles handles, Object mask, Object context) {
        this.handles = handles;
        this.mask = mask;
        this.context = context;
    }

    static AxiomMask read(Level level) {
        try {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Class<?> manager = Class.forName("com.moulberry.axiom.mask.MaskManager");
            Class<?> element = Class.forName("com.moulberry.axiom.mask.MaskElement");
            Class<?> context = Class.forName("com.moulberry.axiom.mask.MaskContext");
            Class<?> toolWindow = Class.forName("com.moulberry.axiom.editor.windows.global_mask.ToolMaskWindow");
            Class<?> windowType = Class.forName("com.moulberry.axiom.editor.EditorWindowType");
            MethodHandles.Lookup windowLookup = MethodHandles.privateLookupIn(toolWindow, MethodHandles.lookup());
            return read(
                    level,
                    new Handles(
                            lookup.findStatic(manager, "getDestMask", MethodType.methodType(element)),
                            lookup.findConstructor(context, MethodType.methodType(void.class, Level.class)),
                            lookup.findVirtual(
                                    context,
                                    "setPosition",
                                    MethodType.methodType(void.class, int.class, int.class, int.class)),
                            lookup.findVirtual(element, "test", MethodType.methodType(boolean.class, context)),
                            lookup.findStaticGetter(toolWindow, "luaExecutionError", String.class),
                            lookup.findStaticGetter(manager, "useLuaScript", boolean.class),
                            lookup.findStaticGetter(manager, "luaScript", String.class),
                            windowLookup.findStaticGetter(toolWindow, "lastLuaCompile", long.class),
                            lookup.findStaticGetter(windowType, "TOOL_MASKS", windowType)
                                    .invoke(),
                            lookup.findVirtual(windowType, "isOpen", MethodType.methodType(boolean.class))));
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    static AxiomMask read(Level level, Handles handles) {
        try {
            checkErrors(handles);
            Object mask = handles.destination.invoke();
            Object context = handles.context.invoke(level);
            checkErrors(handles);
            return new AxiomMask(handles, mask, context);
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    boolean allows(BlockPos pos) {
        if (failed) throw new IllegalStateException();
        try {
            checkErrors(handles);
            handles.position.invoke(context, pos.getX(), pos.getY(), pos.getZ());
            Object before = handles.luaError.invoke();
            boolean allowed = (boolean) handles.test.invoke(mask, context);
            Object after = handles.luaError.invoke();
            if (after != null && after != before) throw new IllegalStateException();
            checkErrors(handles);
            return allowed;
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable e) {
            failed = true;
            throw new IllegalStateException(e);
        }
    }

    private static void checkErrors(Handles handles) throws Throwable {
        if (!(boolean) handles.isOpen.invoke(handles.window)) return;
        if (handles.luaError.invoke() != null
                || ((boolean) handles.useScript.invoke()
                        && handles.script.invoke() == null
                        && (long) handles.lastCompile.invoke() > 0)) throw new IllegalStateException();
    }
}
