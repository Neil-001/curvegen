package dev.curvegen.client.fabric.axiom;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

record AxiomAccess(List<MethodHandle> checks) {
    static AxiomAccess load(String operation) throws ReflectiveOperationException {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        Class<?> client = Class.forName("com.moulberry.axiom.AxiomClient");
        Class<?> permission = Class.forName("com.moulberry.axiom.restrictions.AxiomPermission");
        MethodHandle allowed =
                lookup.findStatic(client, "hasPermission", MethodType.methodType(boolean.class, permission));
        return new AxiomAccess(List.of(
                lookup.findStatic(client, "isAxiomActive", MethodType.methodType(boolean.class)),
                allowed.bindTo(permission.getField("USE").get(null)),
                allowed.bindTo(permission.getField("EDITOR_USE").get(null)),
                allowed.bindTo(permission.getField("TOOL").get(null)),
                allowed.bindTo(permission.getField(operation).get(null))));
    }

    boolean allowed() {
        try {
            for (MethodHandle check : checks) if (!(boolean) check.invokeExact()) return false;
            return true;
        } catch (Throwable e) {
            if (e instanceof VirtualMachineError error) throw error;
            throw new IllegalStateException(e);
        }
    }
}
