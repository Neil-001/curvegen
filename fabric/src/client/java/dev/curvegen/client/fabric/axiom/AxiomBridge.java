package dev.curvegen.client.fabric.axiom;

import dev.curvegen.CurveGen;
import dev.curvegen.client.Lang;
import dev.curvegen.client.Placement;
import dev.curvegen.client.screen.CurveScreen;
import java.lang.reflect.Method;
import java.util.ServiceConfigurationError;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.GameType;

public final class AxiomBridge {
    private static AxiomBridge instance;
    private final Method enabled, enable, disable;
    private Runnable clear;
    private ClientLevel editing;
    private boolean open, back;
    private boolean failed;

    private AxiomBridge() throws ReflectiveOperationException {
        Class<?> editor = Class.forName(
                "com.moulberry.axiom.editor.EditorUI", false, getClass().getClassLoader());
        enabled = editor.getMethod("isEnabled");
        enable = editor.getMethod("enable");
        disable = editor.getMethod("disable");
    }

    public static void register() {
        try {
            AxiomBridge bridge = new AxiomBridge();
            bridge.clear = AxiomTool.register(bridge);
            instance = bridge;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | ServiceConfigurationError e) {
            CurveGen.LOGGER.warn(Lang.tr("curvegen.axiom.failed"), e);
        }
    }

    public static boolean tick(Minecraft mc) {
        if (instance == null || instance.failed) return false;
        try {
            return instance.update(mc);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            instance.fail(e);
            return false;
        }
    }

    void edit() {
        open = true;
    }

    boolean active() {
        if (failed || open) return false;
        try {
            return (boolean) enabled.invoke(null);
        } catch (ReflectiveOperationException e) {
            fail(e);
            return false;
        }
    }

    private boolean update(Minecraft mc) throws ReflectiveOperationException {
        if (editing != mc.level) {
            editing = null;
            back = false;
        }
        if (back) {
            back = false;
            if (editing != null
                    && mc.gui.screen() == null
                    && mc.gameMode != null
                    && mc.gameMode.getPlayerMode() == GameType.CREATIVE
                    && !active()) enable.invoke(null);
            editing = null;
        }
        if (open) {
            open = false;
            if (mc.level != null && active()) {
                clear.run();
                disable.invoke(null);
                editing = mc.level;
                mc.gui.setScreen(new CurveScreen(() -> back = true));
                return true;
            }
        }
        if (mc.level != null && active()) return true;
        clear.run();
        return false;
    }

    boolean failed() {
        return failed;
    }

    void fail(Throwable cause) {
        if (failed) return;
        failed = true;
        CurveGen.LOGGER.warn(Lang.tr("curvegen.axiom.failed"), cause);
        Placement.say(Lang.component("curvegen.axiom.failed"));
    }
}
