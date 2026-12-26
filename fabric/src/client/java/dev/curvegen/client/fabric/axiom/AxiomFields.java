package dev.curvegen.client.fabric.axiom;

import static dev.curvegen.client.Lang.tr;
import static dev.curvegen.client.fabric.axiom.AxiomTool.text;
import static dev.curvegen.client.fabric.axiom.AxiomTool.tip;
import static dev.curvegen.client.screen.InputScreen.fmt;

import dev.curvegen.client.Lang;
import dev.curvegen.core.edit.Option;
import imgui.moulberry92.ImGui;
import imgui.moulberry92.flag.ImGuiInputTextFlags;
import imgui.moulberry92.flag.ImGuiKey;
import imgui.moulberry92.flag.ImGuiPopupFlags;
import imgui.moulberry92.type.ImString;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

final class AxiomFields {
    private static final int MAX_LENGTH = 256;

    static final class Draft {
        private final int id;
        final ImString text;
        private boolean edited;

        Draft(String initial) {
            id = initial.hashCode();
            text = new ImString(initial, 4 * Math.max(MAX_LENGTH, initial.length()));
        }

        boolean needsRefresh(String value) {
            return !edited && !value.equals(text.get());
        }

        boolean update(String value) {
            edited = !value.equals(text.get());
            return edited;
        }
    }

    private final Map<String, Draft> drafts = new HashMap<>();
    private String error;
    private boolean typing;

    void reset() {
        drafts.clear();
        begin();
    }

    void begin() {
        typing = false;
        error = null;
    }

    String blocked() {
        return typing || error != null ? tr("curvegen.screen.enter_confirms_esc_cancels") : null;
    }

    void end() {
        typing |= ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopup);
        if (error != null) {
            text(error);
            if (ImGui.button(tr("curvegen.screen.cancel"))) reset();
        } else if (!typing) drafts.clear();
    }

    boolean option(Option option) {
        String label = tr(option.label());
        if (option instanceof Option.Number n) {
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() * 0.42f);
            boolean changed = number(n);
            ImGui.sameLine();
            ImGui.beginDisabled(n.off() != null);
            text(label);
            ImGui.endDisabled();
            if (n.off() != null) tip(tr(n.off()));
            return changed;
        }
        if (option instanceof Option.Text t) {
            text(label);
            ImGui.setNextItemWidth(-1);
            return input(t, t.get().get(), label, v -> Lang.text(t.check().apply(v)), t.set());
        }
        ImGui.beginDisabled(option.off() != null);
        boolean changed;
        if (option instanceof Option.Cycler c) changed = choice(c, label);
        else {
            changed = ImGui.button(label);
            if (changed) ((Option.Action) option).run().run();
        }
        ImGui.endDisabled();
        if (option.off() != null) tip(tr(option.off()));
        return changed;
    }

    private static boolean choice(Option.Cycler c, String label) {
        int current = c.get().getAsInt();
        String key = c.names().get(current);
        if (key.equals("curvegen.choice.on") || key.equals("curvegen.choice.off")) {
            if (!ImGui.checkbox(label, current == 1)) return false;
            c.set().accept(1 - current);
            return true;
        }
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() * 0.55f);
        boolean changed = false;
        if (ImGui.beginCombo(label, tr(key))) {
            for (int i = 0; i < c.names().size(); i++) {
                if (ImGui.selectable(tr(c.names().get(i)), current == i) && current != i) {
                    c.set().accept(i);
                    changed = true;
                }
            }
            ImGui.endCombo();
        }
        return changed;
    }

    boolean number(Option.Number n) {
        String range = tr(
                n.whole() ? "curvegen.screen.a_whole_number_from_s_to_s" : "curvegen.screen.a_number_from_s_to_s",
                fmt(n.min()),
                fmt(n.max()));
        return input(
                n,
                fmt(n.get().getAsDouble()),
                tr(n.label()) + '\n' + range,
                v -> valid(n, v) ? null : range,
                v -> n.set().accept(parse(v)));
    }

    private static double parse(String value) {
        try {
            return Double.parseDouble(value.trim().replace(',', '.'));
        } catch (NumberFormatException _) {
            return Double.NaN;
        }
    }

    static boolean valid(Option.Number n, String value) {
        double v = parse(value);
        return Double.isFinite(v) && n.fit(v) == v;
    }

    private boolean input(
            Option option, String value, String hint, Function<String, String> check, Consumer<String> set) {
        String key = option.label();
        boolean disabled = option.off() != null;
        if (disabled) drafts.remove(key);
        Draft field = drafts.computeIfAbsent(key, _ -> new Draft(value));
        boolean refresh = field.needsRefresh(value);
        if (refresh) {
            field = new Draft(value);
            drafts.put(key, field);
            ImGui.setKeyboardFocusHere();
        }
        ImGui.beginDisabled(disabled);
        ImGui.pushID(field.id);
        ImGui.inputText("##" + key, field.text, ImGuiInputTextFlags.AutoSelectAll);
        ImGui.popID();
        boolean active = ImGui.isItemActive();
        boolean finished = ImGui.isItemDeactivated();
        ImGui.endDisabled();
        tip(disabled ? tr(option.off()) : hint + '\n' + tr("curvegen.screen.enter_confirms_esc_cancels"));
        typing |= active || finished || refresh;
        boolean cancelled = finished && ImGui.isKeyPressed(ImGuiKey.Escape, false);
        boolean changed = !disabled && !cancelled && field.update(value);
        if (changed) {
            String draft = field.text.get();
            String problem = draft.length() > MAX_LENGTH ? tr("curvegen.axiom.length", MAX_LENGTH) : check.apply(draft);
            if (problem != null) {
                error = tr(key) + '\n' + problem;
                return false;
            }
            if (finished) set.accept(draft);
        }
        if (!active) drafts.remove(key);
        return finished && changed;
    }
}
