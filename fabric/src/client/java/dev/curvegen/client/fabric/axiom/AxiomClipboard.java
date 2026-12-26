package dev.curvegen.client.fabric.axiom;

import static dev.curvegen.client.Lang.tr;

import com.moulberry.axiomclientapi.regions.BlockRegion;
import dev.curvegen.CurveGen;
import dev.curvegen.client.edit.EditShape;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.function.Supplier;

final class AxiomClipboard {
    record Access(List<MethodHandle> checks, MethodHandle set) {
        static Access load() throws ReflectiveOperationException {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Class<?> client = Class.forName("com.moulberry.axiom.AxiomClient");
            Class<?> permission = Class.forName("com.moulberry.axiom.restrictions.AxiomPermission");
            Class<?> clipboard = Class.forName("com.moulberry.axiom.clipboard.Clipboard");
            Class<?> region = Class.forName("com.moulberry.axiom.render.regions.ChunkedBlockRegion");
            MethodHandle allowed =
                    lookup.findStatic(client, "hasPermission", MethodType.methodType(boolean.class, permission));
            return new Access(
                    List.of(
                            lookup.findStatic(client, "isAxiomActive", MethodType.methodType(boolean.class)),
                            allowed.bindTo(permission.getField("USE").get(null)),
                            allowed.bindTo(permission.getField("EDITOR_USE").get(null)),
                            allowed.bindTo(permission.getField("TOOL").get(null)),
                            allowed.bindTo(
                                    permission.getField("CAN_IMPORT_BLOCKS").get(null))),
                    lookup.findVirtual(
                                    clipboard,
                                    "setClipboard",
                                    MethodType.methodType(
                                            int.class,
                                            region,
                                            Long2ObjectMap.class,
                                            List.class,
                                            String.class,
                                            float.class,
                                            boolean.class))
                            .bindTo(clipboard.getField("INSTANCE").get(null)));
        }
    }

    private Access access;
    private boolean failed;

    AxiomClipboard() {
        this(null);
    }

    AxiomClipboard(Access access) {
        this.access = access;
    }

    String blocked(EditShape.Content content) {
        if (failed) return tr("curvegen.axiom.copy_unavailable");
        if (content.error() != null || content.blocks().isEmpty()) return tr("curvegen.editor.empty");
        if (!content.cushions().isEmpty()) return tr("curvegen.axiom.cushions");
        try {
            if (access == null) access = Access.load();
            for (MethodHandle check : access.checks()) {
                if (!(boolean) check.invokeExact()) return tr("curvegen.axiom.copy_denied");
            }
            return null;
        } catch (Throwable e) {
            return failure(e);
        }
    }

    String copy(EditShape.Content content, Supplier<BlockRegion> regions) {
        String reason = blocked(content);
        if (reason != null) return reason;
        try {
            BlockRegion region = regions.get();
            for (EditShape.Placed block : content.blocks())
                if (!block.state().isAir()) region.addBlock(block.dx(), block.dy(), block.dz(), block.state());
            if (region.isEmpty()) return tr("curvegen.editor.empty");
            int id = (int) access.set()
                    .invoke(region, Long2ObjectMaps.emptyMap(), List.of(), tr("key.category.curvegen.main"), 0f, false);
            return id < 0 ? tr("curvegen.axiom.copy_denied") : tr("curvegen.axiom.copied", region.count());
        } catch (Throwable e) {
            return failure(e);
        }
    }

    private String failure(Throwable cause) {
        if (cause instanceof VirtualMachineError error) throw error;
        failed = true;
        String message = tr("curvegen.axiom.copy_unavailable");
        CurveGen.LOGGER.warn(message, cause);
        return message;
    }
}
