package dev.curvegen.client.fabric.axiom;

import dev.curvegen.CurveGen;
import dev.curvegen.client.Lang;
import dev.curvegen.client.Placement;
import dev.curvegen.client.edit.Capture;
import dev.curvegen.client.screen.CurveScreen;
import java.lang.reflect.Method;
import java.util.ServiceConfigurationError;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.GameType;

public final class AxiomBridge {
    private static AxiomBridge instance;
    private final Method enabled, active, enable, disable, currentTool;
    private final AxiomAccess build;
    private Runnable clear;
    private ClientLevel level;
    private Object selected;
    private Menu menu;
    private boolean failed;

    private static final class Menu {
        final Runnable resume;
        boolean opened;
        boolean back;

        Menu(Runnable resume) {
            this.resume = resume;
        }
    }

    private AxiomBridge() throws ReflectiveOperationException {
        build = AxiomAccess.load("BUILD_SECTION");
        Class<?> editor = Class.forName(
                "com.moulberry.axiom.editor.EditorUI", false, getClass().getClassLoader());
        enabled = editor.getMethod("isEnabled");
        active = editor.getMethod("isActive");
        enable = editor.getMethod("enable");
        disable = editor.getMethod("disable");
        currentTool = Class.forName(
                        "com.moulberry.axiom.tools.ToolManager",
                        false,
                        getClass().getClassLoader())
                .getMethod("getCurrentTool");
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

    void watch(ClientLevel world) {
        try {
            Object tool = currentTool.invoke(null);
            if (level != world || selected != tool) clear.run();
            level = world;
            selected = tool;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    ClientLevel level() {
        return level;
    }

    void forget() {
        menu = null;
        level = null;
        selected = null;
    }

    void edit(Runnable resume) {
        watch(Minecraft.getInstance().level);
        menu = new Menu(resume);
    }

    boolean canBuild() {
        return build.allowed();
    }

    boolean active() {
        if (failed || menu != null) return false;
        try {
            return (boolean) enabled.invoke(null)
                    && (boolean) active.invoke(null)
                    && (selected == null || selected == currentTool.invoke(null));
        } catch (ReflectiveOperationException e) {
            fail(e);
            return false;
        }
    }

    private boolean update(Minecraft mc) throws ReflectiveOperationException {
        boolean inEditor = (boolean) enabled.invoke(null);
        if (level != null && (level != mc.level || selected != currentTool.invoke(null))) clear.run();
        Menu visit = menu;
        if (visit == null) {
            if (!inEditor) clear.run();
            return inEditor;
        }
        if (!visit.opened) {
            if (inEditor) {
                visit.opened = true;
                disable.invoke(null);
                mc.gui.setScreen(new CurveScreen(() -> visit.back = true));
                return true;
            }
        } else if (!inEditor) {
            if (!visit.back) {
                if (mc.gui.screen() != null || Capture.isActive()) return false;
            } else if (mc.gui.screen() == null
                    && mc.gameMode != null
                    && mc.gameMode.getPlayerMode() == GameType.CREATIVE) {
                menu = null;
                enable.invoke(null);
                if ((boolean) enabled.invoke(null)) {
                    visit.resume.run();
                    return true;
                }
            }
        }
        clear.run();
        return inEditor;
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
