package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import com.mojang.blaze3d.platform.InputConstants;
import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.Lang;
import dev.curvegen.client.PaintBlocks;
import dev.curvegen.client.PresetStore;
import dev.curvegen.client.PresetStore.Preset;
import dev.curvegen.core.Pieces.Family;
import dev.curvegen.core.PresetData;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.Solver;
import dev.curvegen.core.paint.Catalog;
import dev.curvegen.core.paint.Paint;
import dev.curvegen.core.paint.Painted;
import dev.curvegen.core.paint.Painter2D;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.block.Block;

public class PresetsScreen extends ControlScreen {
    private final Screen parent;
    private final ShapeSettings.Gen gen;
    private final BiConsumer<Preset, Boolean> onLoad;

    private EditBox search;
    private final ArrowFocus arrowFocus = new ArrowFocus();
    private String query = "";
    private List<Preset> shown = List.of();
    private Preset selected, previewed, hovered;
    private int lastMouseX, lastMouseY, keyMouseX = Integer.MIN_VALUE, keyMouseY = Integer.MIN_VALUE;
    private int scroll;
    private Preset lastClicked;
    private long lastClickTime;
    private AccentButton loadButton;
    private CycleButton<Boolean> blocksButton;
    private boolean loadBlocks = true;

    private final PreviewTexture texture = new PreviewTexture();
    private Preset textureFor;

    private record Key(Preset preset, boolean blocks) {}

    private record Shown(Solver.Result result, Painted painted) {}

    private final Map<Key, Shown> results = new HashMap<>();
    private final Map<Key, Future<Shown>> jobs = new HashMap<>();

    private record Shown3(CurveScreen.Solved3 solved, Repaint3.View painted) {}

    private record Job3(Future<Shown3> future, AtomicBoolean cancelled) {}

    private final Map<Key, Shown3> solved3 = new HashMap<>();
    private final Map<Key, Job3> jobs3 = new HashMap<>();
    private final Preview3 picture = new Preview3();
    private Key pictureFor;
    private int[] pictureIn;
    private boolean turning;

    private static final int ROW = 22, ICON = 12, FOOTER = 14, INFO = 34;
    private static final int PANEL = 0xFF15181D, EDGE = 0xFF3A424D, MUTED = 0xFF9AA5B3;
    static final String[] PIN = {
        "..#####..",
        "..#####..",
        "...###...",
        "...###...",
        ".#######.",
        "#########",
        "....#....",
        "....#....",
        "....#...."
    };
    static final String[] PENCIL = {
        "......##.",
        ".....#..#",
        "....#..#.",
        "...#..#..",
        "..#..#...",
        ".#..#....",
        "#.##.....",
        "##.......",
        "#........"
    };
    static final String[] TRASH = {
        "...###...",
        "#########",
        ".#######.",
        ".#.#.#.#.",
        ".#.#.#.#.",
        ".#.#.#.#.",
        ".#.#.#.#.",
        ".#.#.#.#.",
        "..#####.."
    };

    public PresetsScreen(Screen parent, ShapeSettings.Gen gen, BiConsumer<Preset, Boolean> onLoad) {
        super(Component.literal(
                switch (gen) {
                    case ELLIPSE -> tr("curvegen.screen.load_a_preset_ellipse");
                    case EQUATION -> tr("curvegen.screen.load_a_preset_equation");
                    case BEZIER -> tr("curvegen.screen.load_a_preset_bezier_curve");
                    case ELLIPSOID -> tr("curvegen.screen.load_a_preset_ellipsoid");
                    case TORUS -> tr("curvegen.screen.load_a_preset_torus");
                    case EQUATION3 -> tr("curvegen.screen.load_a_preset_3d_equation");
                    case BEZIER3 -> tr("curvegen.screen.load_a_preset_3d_bezier_curve");
                    case SURFACE -> tr("curvegen.screen.load_a_preset_bezier_surface");
                }));
        this.parent = parent;
        this.gen = gen;
        this.onLoad = onLoad;
    }

    private int listX() {
        return 8;
    }

    private int listW() {
        return Math.max(170, Math.min(260, (int) (width * 0.42)));
    }

    private int listTop() {
        return 50;
    }

    private int listBottom() {
        return height - 34;
    }

    private int listRowsBottom() {
        return listBottom() - FOOTER;
    }

    private int visibleRows() {
        return Math.max(1, (listRowsBottom() - listTop()) / ROW);
    }

    private int pvX0() {
        return listX() + listW() + 10;
    }

    private int pvY0() {
        return 26;
    }

    private int pvX1() {
        return width - 8;
    }

    private int pvY1() {
        return height - 34;
    }

    @Override
    protected void init() {
        search = new EditBox(font, listX(), 26, listW(), 20, Component.translatable("curvegen.screen.search"));
        search.setHint(Component.translatable("curvegen.screen.search_presets").withColor(MUTED));
        search.setValue(query);
        search.setResponder(v -> {
            query = v;
            scroll = 0;
            refilter();
        });
        addRenderableWidget(search);

        Component load = Component.translatable("curvegen.screen.load"),
                cancel = Component.translatable("curvegen.screen.cancel");
        int by = height - 26, bw = Math.max(60, Math.max(font.width(load), font.width(cancel)) + 20);
        Component blocksName = Component.translatable("curvegen.screen.load_blocks");
        int blocksW = Math.max(
                        font.width(CommonComponents.optionNameValue(blocksName, Lang.optionStatus(false))),
                        font.width(CommonComponents.optionNameValue(blocksName, Lang.optionStatus(true))))
                + 20;
        int x = width - 8 - 2 * bw - blocksW - 8;
        blocksButton = addRenderableWidget(cycler(
                List.of(true, false), loadBlocks, Lang::optionStatus, x, by, blocksW, blocksName.getString(), v -> {
                    loadBlocks = v;
                    textureFor = null;
                    pictureFor = null;
                }));
        loadButton = addRenderableWidget(new AccentButton(x + blocksW + 4, by, bw, load, AccentButton.PRIMARY, () -> {
            if (selected != null) load(selected);
        }));
        addRenderableWidget(new AccentButton(width - 8 - bw, by, bw, cancel, AccentButton.SECONDARY, this::onClose));
        refilter();
    }

    private void refilter() {
        shown = PresetStore.list(gen).stream()
                .filter(p -> PresetStore.matches(p, query))
                .toList();
        scroll = Math.max(0, Math.min(scroll, shown.size() - visibleRows()));
        if (selected != null && !shown.contains(selected)) select(null);
    }

    private void select(Preset p) {
        selected = p;
        previewed = p;
    }

    private void moveSelection(int by) {
        if (shown.isEmpty()) return;
        int i = selected == null
                ? (by > 0 ? 0 : shown.size() - 1)
                : Math.max(0, Math.min(shown.size() - 1, shown.indexOf(selected) + by));
        select(shown.get(i));
        keyMouseX = lastMouseX;
        keyMouseY = lastMouseY;
        minecraft.getNarrator().saySystemNow(Component.literal(selected.name));
        if (i < scroll) scroll = i;
        else if (i >= scroll + visibleRows()) scroll = i - visibleRows() + 1;
    }

    private void load(Preset p) {
        minecraft.setScreen(parent);
        onLoad.accept(p, withBlocks(p));
    }

    private boolean withBlocks(Preset p) {
        return loadBlocks && p.blocks != null;
    }

    private Map<Family, Block> choiceFor(Preset p) {
        Map<Family, Block> choice = new EnumMap<>(BlockChoices.CHOICE);
        if (withBlocks(p)) p.applyBlocks(CurveGenClient.SETTINGS.copy(), choice);
        return choice;
    }

    private ShapeSettings settingsFor(Preset p) {
        ShapeSettings s = CurveGenClient.SETTINGS.copy();
        PresetData.apply(p.data, gen, s);
        if (withBlocks(p)) p.applyBlocks(s, new EnumMap<>(BlockChoices.CHOICE));
        return s;
    }

    private boolean is3d() {
        return ShapeSettings.is3d(gen);
    }

    private Shown resultFor(Preset p) {
        Key k = new Key(p, withBlocks(p));
        Shown r = results.get(k);
        if (r != null) return r;
        Future<Shown> job = jobs.get(k);
        if (job == null) {
            ShapeSettings s = settingsFor(p);
            Paint paint = withBlocks(p) && s.paint.on() ? s.paint.copy() : null;
            Catalog catalog = paint == null ? null : PaintBlocks.catalog(s, choiceFor(p));
            jobs.put(k, CurveScreen.EXEC.submit(() -> {
                Solver.Result solved = Solver.run(s);
                return new Shown(
                        solved,
                        paint == null ? null : Painter2D.paint(solved, s.depth, paint, s.fullConnects, catalog));
            }));
            return null;
        }
        if (!job.isDone()) return null;
        jobs.remove(k);
        try {
            r = job.get();
        } catch (Exception ignored) {
            return null;
        }
        results.put(k, r);
        return r;
    }

    private void cancelOtherPreviews(Key keep) {
        jobs3.entrySet().removeIf(e -> {
            if (e.getKey().equals(keep)) return false;
            e.getValue().cancelled.set(true);
            return true;
        });
    }

    private Shown3 solved3For(Preset p) {
        Key k = new Key(p, withBlocks(p));
        cancelOtherPreviews(k);
        Shown3 r = solved3.get(k);
        if (r != null) return r;
        Job3 job = jobs3.get(k);
        if (job == null) {
            ShapeSettings s = settingsFor(p);
            AtomicBoolean cancelled = new AtomicBoolean();
            Paint paint = withBlocks(p) && s.paint.on() ? s.paint.copy() : null;
            Map<Family, Block> choice = choiceFor(p);
            Catalog catalog = paint == null ? null : PaintBlocks.catalog(s, choice);
            int[] byFamily = Preview3.palette(PreviewTexture.Colors.BLOCKS, choice, s.topColours);
            jobs3.put(
                    k,
                    new Job3(
                            CurveScreen.EXEC.submit(() -> {
                                CurveScreen.Solved3 solved = CurveScreen.solve3(s, cancelled::get);
                                if (solved == null || solved.error() != null || paint == null || cancelled.get())
                                    return new Shown3(solved, null);
                                return new Shown3(
                                        solved,
                                        Repaint3.paint(
                                                solved.painter(), paint, solved.fullConnects(), catalog, byFamily));
                            }),
                            cancelled));
            return null;
        }
        if (!job.future.isDone()) return null;
        jobs3.remove(k);
        try {
            r = job.future.get();
        } catch (Exception ignored) {
            return null;
        }
        if (r.solved() == null) return null;
        solved3.put(k, r);
        return r;
    }

    private void draw3(GuiGraphics ctx, Preset target, Shown3 shown, int x0, int y0, int x1, int y1) {
        Key k = new Key(target, withBlocks(target));
        int[] in = {x0, y0, x1, y1};
        if (!k.equals(pictureFor) || !java.util.Arrays.equals(in, pictureIn)) {
            pictureFor = k;
            pictureIn = in;
            CurveScreen.Solved3 r = shown.solved();
            var shape = r.result().shape();
            Repaint3.View painted = shown.painted();
            picture.mesh(painted != null && painted.mesh() != null ? painted.mesh() : r.mesh(), shape.pad());
            picture.wires(List.of(), 0);
            if (painted != null && CurveScreen.colors == PreviewTexture.Colors.BLOCKS)
                picture.palette(painted.palette(), painted.perBlock());
            else
                picture.palette(
                        Preview3.palette(CurveScreen.colors, choiceFor(target), CurveGenClient.SETTINGS.topColours));
            picture.fit(shape.nx(), shape.ny(), shape.nz(), shape.pad(), x0, y0, x1, y1);
        }
        ctx.enableScissor(x0, y0, x1, y1);
        picture.draw(ctx, x0, y0, x1, y1);
        ctx.disableScissor();
    }

    private int rowAt(double mx, double my) {
        if (mx < listX() || mx >= listX() + listW() || my < listTop() || my >= listTop() + visibleRows() * ROW)
            return -1;
        int i = scroll + (int) ((my - listTop()) / ROW);
        return i < shown.size() ? i : -1;
    }

    private int iconAt(int row, double mx, double my) {
        if (row < 0) return -1;
        Preset p = shown.get(row);
        if (p != hovered && p != selected) return -1;
        int y = listTop() + (row - scroll) * ROW + (ROW - ICON) / 2;
        for (int k = 0; k < 3; k++) {
            int x = iconX(k);
            if (mx >= x && mx < x + ICON && my >= y && my < y + ICON) return k;
        }
        return -1;
    }

    private int iconX(int k) {
        return listX() + listW() - 4 - (3 - k) * (ICON + 2);
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        lastMouseX = mx;
        lastMouseY = my;
        if (mx != keyMouseX || my != keyMouseY) keyMouseX = keyMouseY = Integer.MIN_VALUE;
        int hr = mx == keyMouseX && my == keyMouseY ? -1 : rowAt(mx, my);
        hovered = hr >= 0 ? shown.get(hr) : null;
        loadButton.active = selected != null;
        loadButton.setTooltip(
                selected == null
                        ? Tooltip.create(Component.translatable("curvegen.screen.select_a_preset_first"))
                        : null);
        boolean hasBlocks = selected != null && selected.blocks != null;
        blocksButton.active = hasBlocks;
        boolean showBlocks = loadBlocks && (selected == null || hasBlocks);
        if (blocksButton.getValue() != showBlocks) blocksButton.setValue(showBlocks);
        blocksButton.setTooltip(Tooltip.create(Component.literal(
                selected == null
                        ? tr("curvegen.screen.select_a_preset_first")
                        : hasBlocks
                                ? tr("curvegen.screen.also_load_the_preset_s_block_for_each_piece")
                                : tr("curvegen.screen.this_preset_was_saved_without_blocks"))));
        search.setSuggestion(query.isEmpty() && search.isFocused() ? " " + tr("curvegen.screen.search_presets") : null);
        super.render(ctx, mx, my, delta);
        ctx.drawString(font, title, listX(), 10, 0xFFFFFFFF);

        int x0 = listX(), x1 = x0 + listW(), top = listTop();
        ctx.fill(x0, top, x1, listBottom(), PANEL);
        ctx.renderOutline(x0 - 1, top - 1, x1 - x0 + 2, listBottom() - top + 2, EDGE);
        String footTip = null;
        if (shown.isEmpty()) {
            String msg = query.isBlank()
                    ? tr("curvegen.screen.no_presets_yet_use_save_preset_in_the_generator")
                    : tr("curvegen.screen.no_presets_match_your_search");
            ctx.drawWordWrap(font, Component.literal(msg), x0 + 6, top + 6, listW() - 12, MUTED, false);
        } else {
            ctx.fill(x0, listRowsBottom(), x1, listRowsBottom() + 1, EDGE);
            String hint = tr("curvegen.screen.double_click_a_preset_to_load_it");
            String text = TwoLines.clip(font, hint, listW() - 12);
            ctx.drawString(font, text, x0 + 6, listRowsBottom() + 3, MUTED, false);
            if (!text.equals(hint) && mx >= x0 && mx < x1 && my >= listRowsBottom() && my < listBottom())
                footTip = hint;
        }
        String tip = footTip;
        for (int i = scroll; i < shown.size() && i < scroll + visibleRows(); i++) {
            Preset p = shown.get(i);
            int y = top + (i - scroll) * ROW;
            boolean sel = p == selected, hov = p == hovered, icons = sel || hov;
            if (sel) ctx.fill(x0, y, x1, y + ROW, 0x603F7BE0);
            else if (hov) ctx.fill(x0, y, x1, y + ROW, 0x20FFFFFF);
            int room = listW() - 8 - (icons || p.pinned ? 3 * (ICON + 2) + 4 : 0);
            String name = TwoLines.clip(font, p.name, room);
            if (hov && !name.equals(p.name)) tip = p.name;
            ctx.drawString(font, name, x0 + 5, y + 7, 0xFFE4E9EF, false);
            int iy = y + (ROW - ICON) / 2;
            if (icons) {
                int over = iconAt(i, mx, my);
                for (int k = 0; k < 3; k++) {
                    int ix = iconX(k);
                    boolean on = over == k;
                    if (on) ctx.fill(ix, iy, ix + ICON, iy + ICON, k == 2 ? 0x50FF3355 : 0x30FFFFFF);
                    int c = k == 2 && on ? 0xFFFF5566 : k == 0 && p.pinned ? 0xFFFFC04D : on ? 0xFFFFFFFF : 0xFFB8C0CA;
                    drawArt(ctx, k == 0 ? PIN : k == 1 ? PENCIL : TRASH, ix, iy, c);
                    if (on)
                        tip = k == 0
                                ? (p.pinned ? tr("curvegen.screen.unpin") : tr("curvegen.screen.pin_to_the_top"))
                                : k == 1 ? tr("curvegen.screen.rename") : tr("curvegen.screen.delete");
                }
            } else if (p.pinned) {
                drawArt(ctx, PIN, iconX(0), iy, 0xFFFFC04D);
            }
        }
        if (shown.size() > visibleRows()) {
            int h = visibleRows() * ROW, bar = Math.max(8, h * visibleRows() / shown.size());
            int by = top + (h - bar) * scroll / (shown.size() - visibleRows());
            ctx.fill(x1 + 2, by, x1 + 4, by + bar, 0xA0FFFFFF);
        }

        int px0 = pvX0(), py0 = pvY0(), px1 = pvX1(), py1 = pvY1();
        ctx.fill(px0, py0, px1, py1, PANEL);
        ctx.renderOutline(px0 - 1, py0 - 1, px1 - px0 + 2, py1 - py0 + 2, EDGE);
        Preset target = hovered != null ? hovered : previewed;
        if (target == null) {
            if (!jobs3.isEmpty()) cancelOtherPreviews(null);
            ctx.drawWordWrap(
                    font,
                    Component.translatable("curvegen.screen.hover_a_preset_to_preview_it_or_select_one"),
                    px0 + 8,
                    py0 + 8,
                    px1 - px0 - 16,
                    MUTED,
                    false);
        } else {
            Shown shown = is3d() ? null : resultFor(target);
            Solver.Result r = shown == null ? null : shown.result();
            Shown3 s3 = is3d() ? solved3For(target) : null;
            CurveScreen.Solved3 r3 = s3 == null ? null : s3.solved();
            int infoH = INFO;
            if (is3d()) {
                if (r3 == null) ctx.drawString(font, tr("curvegen.screen.working"), px0 + 8, py0 + 8, MUTED, false);
                else if (r3.error() != null)
                    ctx.drawWordWrap(
                            font,
                            Component.literal(Lang.text(r3.error())),
                            px0 + 8,
                            py0 + 8,
                            px1 - px0 - 16,
                            0xFFFF8098,
                            false);
                else {
                    draw3(ctx, target, s3, px0, py0, px1, py1 - infoH);
                    ctx.drawString(font, tr("curvegen.paint.drag_hint"), px0 + 6, py1 - infoH - 14, MUTED, true);
                }
            } else if (r == null) ctx.drawString(font, tr("curvegen.screen.working"), px0 + 8, py0 + 8, MUTED, false);
            else if (r.target().error != null)
                ctx.drawWordWrap(
                        font,
                        Component.literal(Lang.text(r.target().error)),
                        px0 + 8,
                        py0 + 8,
                        px1 - px0 - 16,
                        0xFFFF8098,
                        false);
            else {
                if (textureFor != target || texture.id() == null) {
                    texture.update(r, CurveScreen.colors, true, true, choiceFor(target), shown.painted());
                    textureFor = target;
                }
                float aw = px1 - px0 - 12, ah = py1 - py0 - 12 - infoH;
                float z = Math.min(aw / r.nx(), ah / r.ny());
                float ox = px0 + (px1 - px0 - r.nx() * z) / 2f, oy = py0 + 6 + (ah - r.ny() * z) / 2f;
                ctx.enableScissor(px0, py0, px1, py1);
                var m = ctx.pose();
                m.pushMatrix();
                m.translate(ox, oy);
                float s = z / texture.sub;
                m.scale(s, s);
                ctx.blit(
                        RenderPipelines.GUI_TEXTURED,
                        texture.id(),
                        0,
                        0,
                        0f,
                        0f,
                        texture.width,
                        texture.height,
                        texture.width,
                        texture.height);
                m.popMatrix();
                ctx.disableScissor();
            }
            ctx.fill(px0, py1 - infoH, px1, py1, 0xB0000000);
            String desc = Lang.text(PresetData.defaultName(settingsFor(target), gen));
            String blocks = tr(
                    target.blocks != null
                            ? "curvegen.screen.this_preset_includes_blocks"
                            : "curvegen.screen.this_preset_was_saved_without_blocks");
            String[] info = {target.name, desc, blocks};
            int[] colors = {0xFFFFFFFF, MUTED, target.blocks != null ? 0xFF8FD18F : MUTED};
            boolean clipped = false;
            for (int i = 0; i < 3; i++) {
                String text = TwoLines.clip(font, info[i], px1 - px0 - 12);
                clipped |= !text.equals(info[i]);
                ctx.drawString(font, text, px0 + 6, py1 - infoH + 3 + 10 * i, colors[i], false);
            }
            if (clipped && tip == null && mx >= px0 && mx < px1 && my >= py1 - infoH && my < py1) {
                List<FormattedCharSequence> lines = new ArrayList<>();
                for (String line : info) lines.addAll(font.split(Component.literal(line), 200));
                ctx.setTooltipForNextFrame(font, lines, mx, my);
            }
        }
        if (tip != null) ctx.setTooltipForNextFrame(font.split(Component.literal(tip), 200), mx, my);
    }

    static void drawArt(GuiGraphics ctx, String[] art, int x, int y, int color) {
        int ox = x + (ICON - 9) / 2, oy = y + (ICON - 9) / 2;
        for (int r = 0; r < art.length; r++)
            for (int c = 0; c < art[r].length(); c++)
                if (art[r].charAt(c) == '#') ctx.fill(ox + c, oy + r, ox + c + 1, oy + r + 1, color);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        arrowFocus.clear();
        double mx = event.x(), my = event.y();
        int button = event.button();
        if (super.mouseClicked(event, doubled)) return true;
        if (is3d() && previewed != null && mx >= pvX0() && mx < pvX1() && my >= pvY0() && my < pvY1()) {
            turning = true;
            return true;
        }
        int row = rowAt(mx, my);
        if (row < 0 || button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        Preset p = shown.get(row);
        switch (iconAt(row, mx, my)) {
            case 0 -> {
                PresetStore.togglePin(p);
                select(p);
                refilter();
                return true;
            }
            case 1 -> {
                rename(p);
                return true;
            }
            case 2 -> {
                delete(p);
                return true;
            }
            default -> {}
        }
        long now = System.currentTimeMillis();
        if (p == lastClicked && now - lastClickTime < 350) {
            load(p);
            return true;
        }
        lastClicked = p;
        lastClickTime = now;
        select(p);
        setFocused(search);
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (turning) {
            picture.cam.orbit(dx, dy);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        turning = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (mx < pvX0()) {
            keyMouseX = keyMouseY = Integer.MIN_VALUE;
            scroll = Math.max(0, Math.min(Math.max(0, shown.size() - visibleRows()), scroll - (int) Math.signum(v)));
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    protected void setInitialFocus() {
        setInitialFocus(search);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isConfirmation() && selected != null && (getFocused() == null || getFocused() == search)) {
            if (arrowFocus.startsEditing(getFocused())) return true;
            load(selected);
            return true;
        }
        if (event.key() == InputConstants.KEY_UP || event.key() == InputConstants.KEY_DOWN) {
            moveSelection(event.key() == InputConstants.KEY_UP ? -1 : 1);
            return true;
        }
        GuiEventListener before = getFocused();
        boolean handled = super.keyPressed(event);
        arrowFocus.moved(event, handled, before, getFocused());
        return handled;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        arrowFocus.clear();
        return super.charTyped(event);
    }

    private void rename(Preset p) {
        select(p);
        minecraft.setScreen(new NameDialogScreen(
                        this,
                        tr("curvegen.screen.rename_preset"),
                        p.name,
                        name -> {
                            if (name.isEmpty())
                                return new NameDialogScreen.Check(
                                        false,
                                        tr("curvegen.screen.rename"),
                                        tr("curvegen.screen.type_a_name_for_the_preset"));
                            Preset other = PresetStore.find(gen, name);
                            if (other != null && other != p)
                                return new NameDialogScreen.Check(
                                        false,
                                        tr("curvegen.screen.rename"),
                                        tr("curvegen.screen.another_preset_already_has_this_name"));
                            return new NameDialogScreen.Check(true, tr("curvegen.screen.rename"), null);
                        },
                        name -> {
                            PresetStore.rename(p, name);
                            select(p);
                            refilter();
                        })
                .requireChange());
    }

    private void delete(Preset p) {
        select(p);
        minecraft.setScreen(new ConfirmDialogScreen(
                this,
                Component.translatable("curvegen.screen.delete_preset"),
                Component.translatable("curvegen.screen.delete_the_preset_s_this_can_t_be_undone", p.name),
                Component.translatable("curvegen.screen.delete"),
                () -> {
                    PresetStore.delete(p);
                    select(null);
                    hovered = lastClicked = textureFor = null;
                    pictureFor = null;
                    cancelOtherPreviews(null);
                    jobs.entrySet().removeIf(e -> {
                        if (e.getKey().preset() != p) return false;
                        e.getValue().cancel(false);
                        return true;
                    });
                    results.keySet().removeIf(k -> k.preset() == p);
                    solved3.keySet().removeIf(k -> k.preset() == p);
                    refilter();
                }));
    }

    @Override
    public void removed() {
        texture.close();
        textureFor = null;
        picture.close();
        pictureFor = null;
        cancelOtherPreviews(null);
        super.removed();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return parent != null && parent.isPauseScreen();
    }
}
