package dev.curvegen.client.screen;

import static dev.curvegen.client.Lang.tr;

import com.mojang.blaze3d.platform.InputConstants;
import dev.curvegen.PlacedCushion;
import dev.curvegen.client.BlockChoices;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.CushionOptions;
import dev.curvegen.client.Lang;
import dev.curvegen.client.LitematicExporter;
import dev.curvegen.client.PaintBlocks;
import dev.curvegen.client.Placement;
import dev.curvegen.client.PresetStore;
import dev.curvegen.client.chroma.Chroma;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.client.edit.Editor;
import dev.curvegen.core.Bezier3;
import dev.curvegen.core.Count3;
import dev.curvegen.core.Cushions2D.Cushion;
import dev.curvegen.core.Layout;
import dev.curvegen.core.Mesh3;
import dev.curvegen.core.Message;
import dev.curvegen.core.Pieces;
import dev.curvegen.core.Pieces.Family;
import dev.curvegen.core.Pieces3;
import dev.curvegen.core.PresetData;
import dev.curvegen.core.Settle2D;
import dev.curvegen.core.Shape3;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.ShapeSettings.BzMode;
import dev.curvegen.core.ShapeSettings.CushionLevel;
import dev.curvegen.core.ShapeSettings.EllipseMode;
import dev.curvegen.core.ShapeSettings.Eq3Mode;
import dev.curvegen.core.ShapeSettings.EqMode;
import dev.curvegen.core.ShapeSettings.Gen;
import dev.curvegen.core.Silhouette;
import dev.curvegen.core.Solver;
import dev.curvegen.core.Solver3;
import dev.curvegen.core.edit.Edit3D;
import dev.curvegen.core.edit.HandleMath;
import dev.curvegen.core.edit.Orient;
import dev.curvegen.core.edit.PreviewFit;
import dev.curvegen.core.edit.Stepper;
import dev.curvegen.core.paint.Catalog;
import dev.curvegen.core.paint.Paint;
import dev.curvegen.core.paint.Painted;
import dev.curvegen.core.paint.Painter2D;
import dev.curvegen.core.paint.Solve3Painter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

public class CurveScreen extends ControlScreen {
    private enum Tab {
        ELLIPSE,
        EQUATION,
        BEZIER,
        ELLIPSOID,
        TORUS,
        EQUATION3,
        BEZIER3,
        SURFACE,
        BLOCKS,
        COUNT
    }

    private static final Tab[] TABS_2D = {Tab.ELLIPSE, Tab.EQUATION, Tab.BEZIER, Tab.BLOCKS, Tab.COUNT},
            TABS_3D = {Tab.ELLIPSOID, Tab.TORUS, Tab.EQUATION3, Tab.BEZIER3, Tab.SURFACE, Tab.BLOCKS, Tab.COUNT};
    private static final String[]
            NAMES_2D =
                    {
                        "curvegen.screen.ellipse",
                        "curvegen.screen.equation",
                        "curvegen.screen.bezier",
                        "curvegen.screen.blocks",
                        "curvegen.screen.count"
                    },
            NAMES_3D =
                    {
                        "curvegen.screen.ellipsoid",
                        "curvegen.screen.torus",
                        "curvegen.screen.equation",
                        "curvegen.screen.bezier",
                        "curvegen.screen.surface",
                        "curvegen.screen.blocks",
                        "curvegen.screen.count"
                    };

    private static Tab tabFor(Gen g) {
        return switch (g) {
            case ELLIPSE -> Tab.ELLIPSE;
            case EQUATION -> Tab.EQUATION;
            case BEZIER -> Tab.BEZIER;
            case ELLIPSOID -> Tab.ELLIPSOID;
            case TORUS -> Tab.TORUS;
            case EQUATION3 -> Tab.EQUATION3;
            case BEZIER3 -> Tab.BEZIER3;
            case SURFACE -> Tab.SURFACE;
        };
    }

    private static Gen genFor(Tab t) {
        return switch (t) {
            case ELLIPSE -> Gen.ELLIPSE;
            case EQUATION -> Gen.EQUATION;
            case BEZIER -> Gen.BEZIER;
            case ELLIPSOID -> Gen.ELLIPSOID;
            case TORUS -> Gen.TORUS;
            case EQUATION3 -> Gen.EQUATION3;
            case BEZIER3 -> Gen.BEZIER3;
            case SURFACE -> Gen.SURFACE;
            default -> null;
        };
    }

    private static final ShapeSettings S = CurveGenClient.SETTINGS;
    static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "curvegen.preview_solver");
        t.setDaemon(true);
        return t;
    });

    private static Tab tab = Tab.ELLIPSE;
    private static boolean mode3d;
    private static Gen last2d = Gen.ELLIPSE, last3d = Gen.ELLIPSOID;
    static PreviewTexture.Colors colors = PreviewTexture.Colors.BLOCKS;
    private static boolean showCurve = true;

    private Solver.Result result;
    private Future<Solver.Result> job;
    private Painted painted;
    private Solver.Result paintedResult, paintingResult;
    private Paint paintedFor, paintingFor;
    private Future<Painted> paintJob;
    private boolean jobConnects, resultConnects;
    private boolean dirty = true, textureDirty, autoFit = true;
    private final PreviewTexture preview = new PreviewTexture();
    private float zoom = 8, panX, panY;
    private int lastNx = -1, lastNy = -1;

    private record Label(int x, int y, String text, BooleanSupplier on) {
        Label(int x, int y, String text) {
            this(x, y, text, () -> true);
        }
    }

    private final List<Label> labels = new ArrayList<>();

    private record Icon(int x, int y, ItemStack stack) {}

    private final List<Icon> icons = new ArrayList<>();
    private String hint;
    private int hintY;
    private boolean showHint;
    private EditBox qHField, qLWField, bLWField;
    private CycleButton<EqMode> eqShape;
    private String status;
    private long statusUntil;

    private int dragPoint = -1;
    private boolean panning;

    private final Runnable returnToAxiom;

    public CurveScreen() {
        this(null);
    }

    public CurveScreen(Runnable returnToAxiom) {
        super(Component.translatable("curvegen.screen.title"));
        this.returnToAxiom = returnToAxiom;
        followShape();
        S.fullConnects = BlockChoices.fullConnects(S);
    }

    CurveScreen reopened() {
        return new CurveScreen(returnToAxiom);
    }

    private static final int M = 6,
            ROW = 22,
            ACCENT = 0xFF6EA0FF,
            CARD = 0xFF15181D,
            CARD_EDGE = 0xFF3A424D,
            BAND = 0xC00C0E11;
    private int panelW = 150;
    private static final int MODE_GAP = 6;
    private static final float MIN_ZOOM = 0.25f;
    private int dividerX, dividerX2;
    private boolean paintInStrip;

    private int top() {
        return 33;
    }

    private int row(int n) {
        return top() + n * ROW;
    }

    private int cx0() {
        return M + panelW + 10;
    }

    private int cy0() {
        return 30;
    }

    private int cx1() {
        return width - M;
    }

    private int cy1() {
        return height - 30;
    }

    private int py1() {
        return cy1() - 24;
    }

    private int stripY() {
        return cy1() - 22;
    }

    private int[] pair(int lead, int mid) {
        int w1 = (panelW - lead - mid + 1) / 2, w2 = panelW - lead - mid - w1;
        return new int[] {M + lead, w1, M + lead + w1 + 4, M + panelW - w2, w2};
    }

    private int half() {
        return (panelW - 4) / 2;
    }

    private int[] sizeRow(int y) {
        int[] r = pair(12, 18);
        String w = tr("curvegen.screen.w");
        labels.add(new Label(M, y + 6, w));
        labels.add(new Label(r[2], y + 6, tr("curvegen.screen.h"), () -> tab != Tab.EQUATION || !S.qLock));
        return r;
    }

    @Override
    protected void init() {
        labels.clear();
        icons.clear();
        pointFields.clear();
        countRows = null;
        hint = null;
        qHField = null;
        qLWField = null;
        bLWField = null;
        eqShape = null;
        binds.clear();
        live.clear();
        listCount = 0;
        panelW = Math.clamp((width - 427) / 3 + 150, 150, 180);

        Tab[] tabs = mode3d ? TABS_3D : TABS_2D;
        String[] names = java.util.Arrays.stream(mode3d ? NAMES_3D : NAMES_2D)
                .map(key -> tr(key))
                .toArray(String[]::new);
        Function<PreviewTexture.Colors, Component> colourName = c -> Component.literal(
                switch (c) {
                    case STONE -> tr("curvegen.screen.plain");
                    case PIECES -> tr("curvegen.screen.piece_types");
                    case BLOCKS -> tr("curvegen.screen.block_colours");
                });
        int colourText = 0;
        for (PreviewTexture.Colors c : PreviewTexture.Colors.values())
            colourText = Math.max(
                    colourText,
                    tw(CommonComponents.optionNameValue(
                                    Component.translatable("curvegen.screen.colour"), colourName.apply(c))
                            .getString()));
        int curveText = toggleWidth("curvegen.screen.curve");
        int modeText = Math.max(tw(tr("curvegen.screen.2d")), tw(tr("curvegen.screen.3d")));
        Component faceName = Component.translatable("curvegen.screen.match_colours_to");
        int
                faceText =
                        Math.max(
                                tw(CommonComponents.optionNameValue(
                                                faceName, Component.translatable("curvegen.screen.side"))
                                        .getString()),
                                tw(CommonComponents.optionNameValue(
                                                faceName, Component.translatable("curvegen.screen.top"))
                                        .getString())),
                room = cx1() - cx0() - 4,
                p = 12;
        while (p > 4 && colourText + faceText + 2 * p + 4 > room) p -= 2;
        int paintText = 0, viewUsed = colourText + p + (mode3d ? 4 + faceText + p : 0);
        for (Paint.Source s : Paint.Source.values())
            paintText = Math.max(paintText, tw(paintLabel(s).getString()));
        paintInStrip = viewUsed + 8 + paintText + p <= room;
        int pad = 12, gap = 4, cogW = 20, modeGap = MODE_GAP;
        boolean outlineIcon = false;
        for (; ; ) {
            int tabsW = modeText + pad + 2 + 2 * modeGap;
            for (String n : names) tabsW += tw(n) + pad + 2;
            int icons = paintInStrip ? 0 : cogW + gap;
            if (M + tabsW + gap + (outlineIcon ? cogW : curveText + pad) + gap + icons + cogW + M <= width) break;
            if (pad > 6 || pad > 4 && outlineIcon) {
                pad -= 2;
                if (gap > 2) gap--;
            } else if (!outlineIcon) {
                outlineIcon = true;
                pad = 12;
                gap = 4;
            } else if (modeGap > 2) modeGap -= 2;
            else if (pad > 2) pad -= 2;
            else break;
        }
        int tx = M;
        CycleButton<Boolean> mode = CycleButton.builder(
                        (Boolean v) -> Component.translatable(v ? "curvegen.screen.3d" : "curvegen.screen.2d"), mode3d)
                .withValues(List.of(false, true))
                .displayOnlyValue()
                .create(
                        tx,
                        6,
                        modeText + pad,
                        20,
                        Component.translatable("curvegen.screen.shapes"),
                        (_, v) -> setMode(v));
        mode.setTooltip(Tooltip.create(Component.translatable("curvegen.screen.switch_between_2d_and_3d_shapes")));
        reverse.put(mode, () -> setMode(!mode3d));
        addRenderableWidget(mode);
        tx += modeText + pad + 2;
        dividerX = tx + modeGap / 2 - 1;
        tx += modeGap;
        for (int k = 0; k < names.length; k++) {
            Tab t = tabs[k];
            if (t == Tab.BLOCKS) {
                dividerX2 = tx + modeGap / 2 - 2;
                tx += modeGap;
            }
            int w = tw(names[k]) + pad;
            TabButton b = addRenderableWidget(
                    new TabButton(tx, 6, w, 20, Component.literal(names[k]), tab == t, () -> switchTab(t)));
            b.shape = (tab == Tab.BLOCKS || tab == Tab.COUNT) && genFor(t) == S.gen;
            tx += w + 2;
        }
        int curveW = curveText + pad, cogX = width - M - cogW;
        addRenderableWidget(new CogButton(cogX, 6, cogW, 20, () -> minecraft.gui.setScreen(new SettingsScreen(this))));
        List<AbstractWidget> strip = new ArrayList<>();
        strip.add(addRenderableWidget(cycler(
                List.of(PreviewTexture.Colors.values()),
                colors,
                colourName,
                cx0() + 2,
                stripY(),
                colourText + p,
                tr("curvegen.screen.colour"),
                v -> {
                    colors = v;
                    textureDirty = true;
                })));
        if (mode3d) {
            CycleButton<Boolean> face = cycler(
                    List.of(false, true),
                    S.topColours,
                    v -> Component.translatable(v ? "curvegen.screen.top" : "curvegen.screen.side"),
                    cx0() + 2 + colourText + p + 4,
                    stripY(),
                    faceText + p,
                    tr("curvegen.screen.match_colours_to"),
                    Tooltip.create(Component.translatable("curvegen.screen.which_face_of_a_block_its_colour_is_taken")),
                    v -> S.topColours = v);
            strip.add(addRenderableWidget(face));
        }
        int stripCurveW = curveText + p;
        boolean outlineInStrip = paintInStrip && viewUsed + 4 + stripCurveW + 8 + paintText + p <= room;
        AbstractWidget outline;
        Consumer<Boolean> setCurve = v -> {
            showCurve = v;
            textureDirty = true;
        };
        if (outlineIcon && !outlineInStrip) {
            OutlineIcon icon =
                    new OutlineIcon(cogX - (paintInStrip ? 1 : 2) * (gap + cogW), 6, cogW, 20, showCurve, setCurve);
            reverse.put(icon, icon::flip);
            outline = icon;
        } else {
            int x = outlineInStrip ? cx0() + 2 + viewUsed + 4 : cogX - gap - curveW - (paintInStrip ? 0 : gap + cogW);
            outline = cycler(
                    List.of(true, false),
                    showCurve,
                    Lang::optionStatus,
                    x,
                    outlineInStrip ? stripY() : 6,
                    outlineInStrip ? stripCurveW : curveW,
                    tr("curvegen.screen.curve"),
                    Tooltip.create(Component.translatable("curvegen.screen.outline_tip")),
                    setCurve);
        }
        addRenderableWidget(outline);
        if (outlineInStrip) strip.add(outline);
        if (paintInStrip) {
            Button paint = Button.builder(
                            paintLabel(S.paint.source), _ -> minecraft.gui.setScreen(new PaintScreen(this)))
                    .bounds(
                            outlineInStrip ? cx0() + 2 + viewUsed + 4 + stripCurveW + 4 : cx1() - 2 - paintText - p,
                            stripY(),
                            paintText + p,
                            20)
                    .build();
            paint.setTooltip(Tooltip.create(Component.translatable("curvegen.screen.paint_shortcut_tip")));
            strip.add(addRenderableWidget(paint));
        } else {
            Component name = paintLabel(S.paint.source);
            PaintIcon paint = new PaintIcon(
                    cogX - gap - cogW, 6, cogW, 20, name, () -> minecraft.gui.setScreen(new PaintScreen(this)));
            paint.setTooltip(Tooltip.create(
                    CommonComponents.joinLines(name, Component.translatable("curvegen.screen.paint_shortcut_tip"))));
            addRenderableWidget(paint);
        }
        if (paintInStrip) {
            int n = strip.size(), used = 4 * (n - 1), widest = 0;
            for (AbstractWidget w : strip) {
                used += w.getWidth();
                widest = Math.max(widest, w.getWidth());
            }
            int even = (room - 4 * (n - 1)) / n, spare = room - used, x = cx0() + 2;
            for (int k = 0; k < n; k++) {
                AbstractWidget w = strip.get(k);
                w.setX(x);
                int share = widest <= even
                        ? even - w.getWidth() + (k < (room - 4 * (n - 1)) % n ? 1 : 0)
                        : spare / n + (k < spare % n ? 1 : 0);
                w.setWidth(w.getWidth() + share);
                x += w.getWidth() + 4;
            }
        }

        switch (tab) {
            case ELLIPSE -> {
                initEllipse();
                presetButtons();
            }
            case EQUATION -> {
                initEquation();
                presetButtons();
            }
            case BEZIER -> {
                initBezier();
                presetButtons();
            }
            case ELLIPSOID -> {
                initEllipsoid();
                presetButtons();
            }
            case TORUS -> {
                initTorus();
                presetButtons();
            }
            case EQUATION3 -> {
                initEquation3();
                presetButtons();
            }
            case BEZIER3 -> {
                initBezier3();
                presetButtons();
            }
            case SURFACE -> {
                initSurface();
                presetButtons();
            }
            case BLOCKS -> initBlocks();
            case COUNT -> {}
        }

        int hintLimit = tab == Tab.BLOCKS ? cy1() : presetRowY() - 4;
        showHint = hint != null && hintY + font.wordWrapHeight(Component.literal(hint), panelW) <= hintLimit;
        footer();
    }

    private int toggleWidth(String key) {
        Component label = Component.translatable(key);
        return Math.max(
                font.width(CommonComponents.optionNameValue(label, Lang.optionStatus(true))),
                font.width(CommonComponents.optionNameValue(label, Lang.optionStatus(false))));
    }

    private void footer() {
        int by = height - 26, fieldW = 32;
        Component build = Component.translatable("curvegen.screen.build");
        int namedOrient = Math.max(
                tw(CommonComponents.optionNameValue(build, Component.translatable("curvegen.screen.upright"))
                        .getString()),
                tw(CommonComponents.optionNameValue(build, Component.translatable("curvegen.screen.flat"))
                        .getString()));
        int orientText = namedOrient,
                labelW = Math.max(tw(tr("curvegen.screen.depth")), tw(tr("curvegen.screen.height"))) + 2;
        int replaceText = toggleWidth("curvegen.screen.replace"), carveText = toggleWidth("curvegen.screen.carve");
        boolean back = returnToAxiom != null || Editor.isActive();
        Component placeName = Component.translatable(
                returnToAxiom != null
                        ? "curvegen.axiom.back"
                        : back ? "curvegen.screen.back_to_shape" : "curvegen.screen.place");
        Component placeLabel = placeName;
        int[] actionTexts = {font.width(placeName), tw(tr("curvegen.screen.export")), tw(tr("curvegen.screen.done"))};
        int actionText = Math.max(actionTexts[1], actionTexts[2]), primaryText = Math.max(actionTexts[0], actionText);
        int bpad = 12, bgap = 4;
        boolean ownWidths = false;
        int depthAir = 3;
        for (; ; ) {
            int left = M
                    + orientText
                    + bpad
                    + bgap
                    + depthAir
                    + labelW
                    + fieldW
                    + bgap
                    + replaceText
                    + bpad
                    + bgap
                    + carveText
                    + bpad;
            int right = ownWidths
                    ? actionTexts[0] + actionTexts[1] + actionTexts[2] + 3 * bpad + 2 * bgap
                    : primaryText + 2 * actionText + 3 * (bpad + 8) + 2 * bgap;
            if (left + bgap + right + M <= width) break;
            if (depthAir > 0) depthAir = 0;
            else if (bpad > 4) {
                bpad -= 2;
                if (bgap > 2) bgap--;
            } else if (orientText == namedOrient) {
                orientText = Math.max(tw(tr("curvegen.screen.upright")), tw(tr("curvegen.screen.flat")));
            } else if (!ownWidths) {
                ownWidths = true;
                labelW--;
            } else if (back && placeLabel == placeName) {
                placeLabel = Component.translatable("curvegen.screen.back_to_shape_short");
                actionTexts[0] = font.width(placeLabel);
            } else break;
        }
        int x = M;
        CycleButton.Builder<Boolean> orientBuilder = CycleButton.builder(
                        (Boolean v) -> Component.translatable(v ? "curvegen.screen.flat" : "curvegen.screen.upright"),
                        S.floor)
                .withValues(List.of(false, true));
        if (orientText != namedOrient) orientBuilder.displayOnlyValue();
        CycleButton<Boolean> orient = orientBuilder.create(x, by, orientText + bpad, 20, build, (_, v) -> setFloor(v));
        orient.active = !S.is3d();
        Component orientTip = Component.translatable(
                orient.active
                        ? "curvegen.screen.upright_builds_a_wall_drawn_from_the_side_flat"
                        : "curvegen.screen.a_3d_shape_is_turned_in_the_world_with");
        orient.setTooltip(Tooltip.create(
                orientText == namedOrient
                        ? orientTip
                        : CommonComponents.joinLines(
                                orientTip, CommonComponents.optionNameValue(build, orient.getMessage()))));
        reverse.put(orient, () -> setFloor(!S.floor));
        addRenderableWidget(orient);
        x += orientText + bpad + bgap;
        labels.add(new Label(
                x + depthAir,
                by + 6,
                S.floor ? tr("curvegen.screen.height") : tr("curvegen.screen.depth"),
                () -> !S.is3d()));
        x += depthAir + labelW;
        EditBox depthField = spin(
                x,
                by,
                fieldW,
                20,
                String.valueOf(S.depth),
                v -> {
                    int d = clampInt(v, 1, 64, S.depth);
                    if (d != S.depth) {
                        S.depth = d;
                        dirty = true;
                    }
                },
                () -> S.depth,
                1,
                1,
                64,
                () -> !S.is3d(),
                true);
        fieldTip(
                depthField,
                Tooltip.create(Component.literal(
                        S.is3d()
                                ? tr("curvegen.screen.a_3d_shape_has_its_own_depth_resize_it")
                                : S.floor
                                        ? tr("curvegen.screen.how_many_layers_the_floor_is_stacked_up")
                                        : tr("curvegen.screen.how_many_blocks_deep_the_shape_is_built"))));
        if (S.is3d()) depthField.setEditable(false);
        x += fieldW + bgap;
        addRenderableWidget(cycler(
                List.of(true, false),
                S.overwrite,
                Lang::optionStatus,
                x,
                by,
                replaceText + bpad,
                tr("curvegen.screen.replace"),
                Tooltip.create(
                        Component.translatable("curvegen.screen.on_the_shape_replaces_blocks_already_in_its_way")),
                v -> S.overwrite = v));
        x += replaceText + bpad + bgap;
        addRenderableWidget(cycler(
                List.of(true, false),
                S.carve,
                Lang::optionStatus,
                x,
                by,
                carveText + bpad,
                tr("curvegen.screen.carve"),
                Tooltip.create(Component.translatable(
                        S.is3d() ? "curvegen.screen.carve_3d_tooltip" : "curvegen.screen.carve_2d_tooltip")),
                v -> S.carve = v));
        int[] aw = new int[3];
        for (int k = 0; k < 3; k++)
            aw[k] = ownWidths ? actionTexts[k] + bpad : (k == 0 ? primaryText : actionText) + bpad + 8;
        int bx = width - M - aw[0] - aw[1] - aw[2] - 2 * bgap;
        AccentButton place = new AccentButton(
                bx, by, aw[0], placeLabel, back ? AccentButton.PRIMARY : AccentButton.PLACE, this::place);
        place.active = back || !mode3d || RadialScreen.offers(S.gen);
        Component tip = Component.translatable(
                !place.active
                        ? "curvegen.screen.this_shape_can_t_be_put_in_the_world"
                        : returnToAxiom != null
                                ? "curvegen.axiom.back_tip"
                                : back
                                        ? "curvegen.screen.back_to_the_shape_in_the_world_with_the"
                                        : "curvegen.screen.puts_the_shape_in_the_world_as_a_hologram");
        place.setTooltip(Tooltip.create(placeLabel == placeName ? tip : CommonComponents.joinLines(placeName, tip)));
        addRenderableWidget(place);
        Button export = Button.builder(Component.translatable("curvegen.screen.export"), _ -> export())
                .bounds(bx + aw[0] + bgap, by, aw[1], 20)
                .build();
        Component exportTip = Component.translatable("curvegen.screen.export_litematica");
        if (CurveGenClient.platform.isModLoaded("axiom"))
            exportTip = CommonComponents.joinLines(
                    exportTip,
                    Component.translatable(
                            "curvegen.axiom.export",
                            Component.translatable("axiom.editorui.mainmenu.file"),
                            Component.translatable("axiom.editorui.mainmenu.file.import_schematic")));
        export.setTooltip(Tooltip.create(exportTip));
        addRenderableWidget(export);
        addRenderableWidget(Button.builder(Component.translatable("curvegen.screen.done"), _ -> onClose())
                .bounds(bx + aw[0] + aw[1] + 2 * bgap, by, aw[2], 20)
                .build());
    }

    private static Component paintLabel(Paint.Source source) {
        if (source == Paint.Source.OFF)
            return Component.translatable("curvegen.paint.title").append("…");
        return Component.translatable("curvegen.screen.paint_button", PaintScreen.sourceName(source));
    }

    private int[] extent(Object result) {
        if (result == extentFor) return extent;
        int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, hi = {-1, -1, -1};
        Object key = result;
        if (result instanceof Settle2D settled) result = settled.layer(0);
        if (result instanceof Solver.Result r) {
            for (int y = 0; y < r.ny(); y++)
                for (int x = 0; x < r.nx(); x++) if (r.at(x, y) != Pieces.EMPTY) grow(lo, hi, x, y, 0);
        } else if (result instanceof Solver3.Result r) {
            for (int y = 0, c = 0; y < r.ny(); y++)
                for (int z = 0; z < r.nz(); z++)
                    for (int x = 0; x < r.nx(); x++, c++) if (r.grid()[c] != Pieces3.AIR) grow(lo, hi, x, y, z);
        }
        extentFor = key;
        return extent = hi[0] < 0 ? new int[3] : new int[] {hi[0] - lo[0] + 1, hi[1] - lo[1] + 1, hi[2] - lo[2] + 1};
    }

    private static void grow(int[] lo, int[] hi, int x, int y, int z) {
        lo[0] = Math.min(lo[0], x);
        lo[1] = Math.min(lo[1], y);
        lo[2] = Math.min(lo[2], z);
        hi[0] = Math.max(hi[0], x);
        hi[1] = Math.max(hi[1], y);
        hi[2] = Math.max(hi[2], z);
    }

    private Object extentFor;
    private int[] extent;

    private int presetRowY() {
        return height - 53;
    }

    private void presetButtons() {
        int y = presetRowY(), w = half();
        Button save = Button.builder(Component.translatable("curvegen.screen.save_preset"), _ -> savePreset())
                .bounds(M, y, w, 20)
                .build();
        addRenderableWidget(save);
        Button load = Button.builder(
                        Component.translatable("curvegen.screen.load_preset"),
                        _ -> minecraft.gui.setScreen(new PresetsScreen(this, S.gen, this::loadPreset)))
                .bounds(M + panelW - w, y, w, 20)
                .build();
        addRenderableWidget(load);
    }

    private void savePreset() {
        Gen g = S.gen;
        String suggestion = PresetStore.unique(g, Lang.text(PresetData.defaultName(S, g)));
        minecraft.gui.setScreen(new NameDialogScreen(
                this,
                tr("curvegen.screen.save_preset"),
                suggestion,
                name -> {
                    if (name.isEmpty())
                        return new NameDialogScreen.Check(
                                false, tr("curvegen.screen.save"), tr("curvegen.screen.type_a_name_for_the_preset"));
                    if (PresetStore.find(g, name) != null)
                        return new NameDialogScreen.Check(
                                true,
                                tr("curvegen.screen.replace"),
                                tr("curvegen.screen.a_preset_with_this_name_exists_saving_replaces_it"));
                    return new NameDialogScreen.Check(true, tr("curvegen.screen.save"), null);
                },
                tr("curvegen.screen.save_blocks"),
                tr("curvegen.screen.also_save_the_block_for_each_piece_type_and"),
                (name, withBlocks) -> {
                    PresetStore.save(g, name, S, withBlocks);
                    flash(tr("curvegen.screen.saved_preset_s", name));
                }));
    }

    private void loadPreset(PresetStore.Preset p, boolean withBlocks) {
        ShapeSettings.Gen g = p.gen();
        if (g == null) return;
        PresetData.apply(p.data, g, S);
        boolean noGradient = false;
        if (withBlocks && p.blocks != null) {
            noGradient = p.applyBlocks(S, BlockChoices.CHOICE);
            textureDirty = true;
        }
        tab = tabFor(g);
        mode3d = S.is3d();
        remember();
        pointScroll = 0;
        dirty = true;
        autoFit = true;
        fit3.request();
        rebuildWidgets();
        flash(noGradient ? tr("curvegen.paint.preset_no_gradient") : tr("curvegen.screen.loaded_preset_s", p.name));
    }

    private void switchTab(Tab t) {
        tab = t;
        Gen g = genFor(t);
        if (g != null) {
            S.gen = g;
            remember();
            dirty = true;
            autoFit = true;
            fit3.request();
            if (mode3d) pointScroll = 0;
        }
        rebuildWidgets();
    }

    private static void followShape() {
        mode3d = S.is3d();
        remember();
        if (tab != Tab.BLOCKS && tab != Tab.COUNT) tab = tabFor(S.gen);
    }

    private static void remember() {
        if (S.is3d()) last3d = S.gen;
        else last2d = S.gen;
    }

    private void setMode(boolean three) {
        if (three == mode3d) return;
        mode3d = three;
        if (!three && cancel3 != null) cancel3.set(true);
        S.gen = three ? last3d : last2d;
        if (tab != Tab.BLOCKS && tab != Tab.COUNT) tab = tabFor(S.gen);
        pointScroll = 0;
        countScroll = 0;
        dirty = true;
        textureDirty = true;
        autoFit = true;
        fit3.request();
        rebuildWidgets();
    }

    private CycleButton<EllipseMode> ellipseMode(int y, EllipseMode mode, Consumer<EllipseMode> set) {
        Component shape = Component.translatable("curvegen.screen.shape");
        Function<EllipseMode, Component> name = m -> Component.translatable(
                switch (m) {
                    case THIN -> "curvegen.screen.thin";
                    case FILLED -> "curvegen.screen.filled";
                    case OUTWARDS -> "curvegen.screen.thick_outwards";
                    case INWARDS -> "curvegen.screen.thick_inwards";
                    case MIDDLE -> "curvegen.screen.thick_middle";
                });
        List<EllipseMode> modes = List.of(EllipseMode.values());
        var builder = CycleButton.builder(name, mode).withValues(modes);
        if (modes.stream()
                .anyMatch(m -> font.width(CommonComponents.optionNameValue(shape, name.apply(m))) + 4 > panelW))
            builder.displayOnlyValue()
                    .withTooltip(m -> Tooltip.create(CommonComponents.optionNameValue(shape, name.apply(m))));
        CycleButton<EllipseMode> button = builder.create(M, y, panelW, 20, shape, (_, v) -> {
            set.accept(v);
            dirty = true;
            rebuildWidgets();
        });
        reverse.put(button, () -> button.mouseScrolled(0, 0, 0, 1));
        return button;
    }

    private void initEllipse() {
        int[] wh = sizeRow(row(0));
        named(
                spin(
                        wh[0],
                        row(0),
                        wh[1],
                        20,
                        String.valueOf(S.eW),
                        v -> {
                            S.eW = clampInt(v, 1, 400, S.eW);
                            dirty = true;
                        },
                        () -> S.eW,
                        1,
                        1,
                        400,
                        () -> true,
                        true),
                "curvegen.screen.width");
        named(
                spin(
                        wh[3],
                        row(0),
                        wh[4],
                        20,
                        String.valueOf(S.eH),
                        v -> {
                            S.eH = clampInt(v, 1, 400, S.eH);
                            dirty = true;
                        },
                        () -> S.eH,
                        1,
                        1,
                        400,
                        () -> true,
                        true),
                "curvegen.screen.height");
        addRenderableWidget(ellipseMode(row(1), S.eMode, v -> S.eMode = v));
        boolean thick =
                S.eMode == EllipseMode.OUTWARDS || S.eMode == EllipseMode.INWARDS || S.eMode == EllipseMode.MIDDLE;
        labels.add(new Label(M, row(2) + 6, tr("curvegen.screen.thickness"), () -> thick));
        EditBox t = spin(
                M + 60,
                row(2),
                panelW - 60,
                20,
                fmt(S.eT),
                v -> {
                    S.eT = clampNum(v, 0.0625, 50, S.eT);
                    dirty = true;
                },
                () -> S.eT,
                0.25,
                0.0625,
                50,
                () -> thick,
                false);
        t.setEditable(thick);
        fieldTip(
                t,
                thick
                        ? null
                        : Tooltip.create(
                                Component.translatable("curvegen.screen.only_the_thick_shapes_have_a_thickness")));
        hint = switch (S.eMode) {
            case THIN -> tr("curvegen.screen.a_hollow_shell_the_outer_surface_follows_the_ellipse");
            case FILLED -> tr("curvegen.screen.everything_inside_the_ellipse");
            case OUTWARDS -> tr("curvegen.screen.a_wall_that_grows_outwards_from_the_ellipse");
            case INWARDS -> tr("curvegen.screen.a_wall_that_grows_inwards_from_the_ellipse");
            case MIDDLE -> tr("curvegen.screen.a_wall_centred_on_the_ellipse");
        };
        hintY = row(3) + 2;
    }

    private void initEquation() {
        EditBox eq = new EditBox(font, M, row(0), panelW, 20, Component.translatable("curvegen.screen.equation"));
        eq.setMaxLength(256);
        eq.setValue(S.src);
        eq.setResponder(v -> {
            S.src = v;
            dirty = true;
            updateEquationControls();
        });
        named(eq, "curvegen.screen.equation_2d_tooltip");
        addRenderableWidget(eq);
        int[] range = pair(12, tw(tr("curvegen.screen.to")) + 8);
        rangeRow(range, 1, "x", S.xmin, S.xmax, v -> S.xmin = v, v -> S.xmax = v);
        rangeRow(range, 2, "y", S.ymin, S.ymax, v -> S.ymin = v, v -> S.ymax = v);
        int[] r = sizeRow(row(3));
        named(
                spin(
                        r[0],
                        row(3),
                        r[1],
                        20,
                        String.valueOf(S.qW),
                        v -> {
                            S.qW = clampInt(v, 1, 400, S.qW);
                            dirty = true;
                        },
                        () -> S.qW,
                        1,
                        1,
                        400,
                        () -> true,
                        true),
                "curvegen.screen.width");
        qHField = spin(
                r[3],
                row(3),
                r[4],
                20,
                String.valueOf(S.qH),
                v -> {
                    if (!S.qLock) {
                        S.qH = clampInt(v, 1, 400, S.qH);
                        dirty = true;
                    }
                },
                () -> S.qH,
                1,
                1,
                400,
                () -> !S.qLock,
                true);
        qHField.setEditable(!S.qLock);
        addRenderableWidget(toggle(S.qLock, M, row(4), panelW, tr("curvegen.screen.same_scale"), v -> {
            S.qLock = v;
            qHField.setEditable(!v);
            dirty = true;
            updateEquationControls();
        }));
        eqShape = cycler(
                List.of(EqMode.values()),
                S.qMode,
                m -> Component.literal(
                        switch (m) {
                            case LINE -> tr("curvegen.screen.line");
                            case UNDER -> tr("curvegen.screen.fill_under");
                            case OVER -> tr("curvegen.screen.fill_over");
                        }),
                M,
                row(5),
                panelW,
                tr("curvegen.screen.shape"),
                v -> {
                    S.qMode = v;
                    dirty = true;
                    updateEquationControls();
                });
        addRenderableWidget(eqShape);
        labels.add(new Label(
                M, row(6) + 6, tr("curvegen.screen.line_width"), () -> !isInequality(S.src) && S.qMode == EqMode.LINE));
        qLWField = spin(
                M + 60,
                row(6),
                panelW - 60,
                20,
                fmt(S.qLW),
                v -> {
                    S.qLW = clampNum(v, 0.0625, 50, S.qLW);
                    dirty = true;
                },
                () -> S.qLW,
                0.25,
                0.0625,
                50,
                () -> !isInequality(S.src) && S.qMode == EqMode.LINE,
                false);
        updateEquationControls();
    }

    private void named(EditBox f, String key) {
        fieldTip(f, Tooltip.create(Component.translatable(key)));
    }

    private static boolean isInequality(String src) {
        return dev.curvegen.core.edit.Edit2D.isInequality(src);
    }

    private void updateEquationControls() {
        if (eqShape == null) return;
        boolean ineq = isInequality(S.src);
        eqShape.active = !ineq;
        eqShape.setTooltip(
                ineq
                        ? Tooltip.create(Component.translatable(
                                "curvegen.screen.your_inequality_sets_the_shape_use_to_choose_it"))
                        : null);
        named(
                qHField,
                S.qLock ? "curvegen.screen.same_scale_works_this_out_from_the_width_and" : "curvegen.screen.height");
        if (qLWField != null) {
            boolean line = !ineq && S.qMode == EqMode.LINE;
            qLWField.setEditable(line);
            fieldTip(
                    qLWField,
                    line
                            ? null
                            : Tooltip.create(
                                    Component.translatable("curvegen.screen.filled_shapes_don_t_use_a_line_width")));
        }
    }

    private void updateBezierControls() {
        boolean line = S.bMode == BzMode.LINE;
        bLWField.setEditable(line);
        fieldTip(
                bLWField,
                line
                        ? null
                        : Tooltip.create(
                                Component.translatable("curvegen.screen.filled_shapes_don_t_use_a_line_width")));
    }

    private CycleButton<Boolean> snap(int y, int w) {
        String name = tr("curvegen.screen.snap_to_half_blocks");
        if (toggleWidth("curvegen.screen.snap_to_half_blocks") + 4 <= w)
            return toggle(S.snap, M, y, w, name, v -> S.snap = v);
        Component label = Component.literal(name);
        CycleButton<Boolean> button = CycleButton.builder(Lang::optionStatus, S.snap)
                .withValues(List.of(true, false))
                .withTooltip(v -> Tooltip.create(CommonComponents.optionNameValue(label, Lang.optionStatus(v))))
                .withCustomNarration(b -> CommonComponents.optionNameValue(label, Lang.optionStatus(b.getValue()))
                        .copy())
                .create(M, y, w, 20, Component.translatable("curvegen.option.snap"), (_, v) -> S.snap = v);
        reverse.put(button, () -> {
            S.snap = !S.snap;
            button.setValue(S.snap);
        });
        return button;
    }

    private void initBezier() {
        int[] wh = sizeRow(row(0));
        named(
                spin(
                        wh[0],
                        row(0),
                        wh[1],
                        20,
                        String.valueOf(S.bW),
                        v -> {
                            S.bW = clampInt(v, 1, 400, S.bW);
                            dirty = true;
                            autoFit = true;
                        },
                        () -> S.bW,
                        1,
                        1,
                        400,
                        () -> true,
                        true),
                "curvegen.screen.width");
        named(
                spin(
                        wh[3],
                        row(0),
                        wh[4],
                        20,
                        String.valueOf(S.bH),
                        v -> {
                            S.bH = clampInt(v, 1, 400, S.bH);
                            dirty = true;
                            autoFit = true;
                        },
                        () -> S.bH,
                        1,
                        1,
                        400,
                        () -> true,
                        true),
                "curvegen.screen.height");
        addRenderableWidget(cycler(
                List.of(BzMode.values()),
                S.bMode,
                m -> Component.literal(m == BzMode.LINE ? tr("curvegen.screen.line") : tr("curvegen.screen.filled")),
                M,
                row(1),
                panelW,
                tr("curvegen.screen.shape"),
                v -> {
                    S.bMode = v;
                    dirty = true;
                    updateBezierControls();
                }));
        labels.add(new Label(M, row(2) + 6, tr("curvegen.screen.line_width"), () -> S.bMode == BzMode.LINE));
        bLWField = spin(
                M + 60,
                row(2),
                panelW - 60,
                20,
                fmt(S.bLW),
                v -> {
                    S.bLW = clampNum(v, 0.0625, 50, S.bLW);
                    dirty = true;
                },
                () -> S.bLW,
                0.25,
                0.0625,
                50,
                () -> S.bMode == BzMode.LINE,
                false);
        updateBezierControls();
        boolean compact = (presetRowY() - 4 - row(5) - 13) / POINT_ROW < 3;
        int addW = compact ? 20 : panelW, listRow = compact ? 4 : 5;
        int snapW = compact ? panelW - addW - 4 : panelW;
        addRenderableWidget(snap(row(3), snapW));
        Button add = Button.builder(
                        compact ? Component.literal("+") : Component.translatable("curvegen.screen.add_point"), _ -> {
                            int n = S.pts.size();
                            double[] a = S.pts.get(n - 2), c = S.pts.get(n - 1);
                            S.pts.add(n - 1, new double[] {(a[0] + c[0]) / 2, (a[1] + c[1]) / 2});
                            dirty = true;
                            rebuildWidgets();
                        })
                .createNarration(_ -> Component.translatable("curvegen.screen.add_point"))
                .bounds(compact ? M + panelW - addW : M, compact ? row(3) : row(4), addW, 20)
                .build();
        add.active = S.pts.size() < 10;
        add.setTooltip(
                add.active
                        ? compact ? Tooltip.create(Component.translatable("curvegen.screen.add_point")) : null
                        : Tooltip.create(
                                Component.translatable("curvegen.screen.a_curve_can_have_s_points_at_most", 10)));
        addRenderableWidget(add);
        pointFields.clear();
        int n = S.pts.size(), fw = (panelW - 34) / 2, x0 = M + 14, x1 = x0 + fw + 2;
        labels.add(new Label(x0 + (fw - ARROW_SLOT) / 2 - 2, row(listRow) + 3, "x"));
        labels.add(new Label(x1 + (fw - ARROW_SLOT) / 2 - 2, row(listRow) + 3, "y"));
        listCount = n;
        listTop = row(listRow) + 13;
        listVisible = Math.max(1, (presetRowY() - 4 - listTop) / POINT_ROW);
        pointScroll = Math.max(0, Math.min(pointScroll, n - listVisible));
        handleHint();
        for (int k = pointScroll; k < Math.min(n, pointScroll + listVisible); k++) {
            int y = listTop + (k - pointScroll) * POINT_ROW, idx = k;
            labels.add(new Label(M, y + 4, String.valueOf(k + 1)));
            EditBox fx = new EditBox(
                    font, x0, y, fw - ARROW_SLOT, 16, Component.translatable("curvegen.screen.point_s_x", k + 1));
            EditBox fy = new EditBox(
                    font, x1, y, fw - ARROW_SLOT, 16, Component.translatable("curvegen.screen.point_s_y", k + 1));
            Button x = Button.builder(Component.literal("×"), _ -> {
                        if (S.pts.size() > 2) {
                            S.pts.remove(idx);
                            dirty = true;
                            rebuildWidgets();
                        }
                    })
                    .bounds(M + panelW - 16, y, 16, 16)
                    .build();
            x.active = n > 2;
            x.setTooltip(Tooltip.create(Component.literal(
                    n > 2
                            ? tr("curvegen.screen.remove_point_s", k + 1)
                            : tr("curvegen.screen.curve_minimum_points_tooltip"))));
            addRenderableWidget(x);
            for (int axis = 0; axis < 2; axis++) {
                EditBox f = axis == 0 ? fx : fy;
                fieldTip(f, Tooltip.create(f.getMessage()));
                int a = axis;
                f.setMaxLength(12);
                f.setValue(coord(S.pts.get(k)[a]));
                f.setResponder(v -> {
                    if (syncingPoints) return;
                    double d = parseNumber(v);
                    if (Double.isFinite(d)) {
                        S.pts.get(idx)[a] = d;
                        dirty = true;
                    }
                });
                addRenderableWidget(f);
                arrows(
                        f,
                        (axis == 0 ? x0 : x1) + fw - ARROW_SLOT + 1,
                        y,
                        16,
                        () -> idx < S.pts.size() ? S.pts.get(idx)[a] : 0,
                        0.5,
                        0,
                        a == 0 ? S.bW : S.bH,
                        () -> true,
                        false);
                wheelNeedsFocus(f);
            }
            pointFields.add(new EditBox[] {fx, fy});
        }
    }

    private static final int POINT_ROW = 18;

    private void handleHint() {
        hint = tr("curvegen.screen.drag_the_numbered_handles_in_the_preview");
        hintY = listTop + Math.min(listCount, listVisible) * POINT_ROW + 2;
    }

    private static int pointScroll = 0;
    private int listTop, listVisible, listCount;
    private final List<EditBox[]> pointFields = new ArrayList<>();
    private boolean syncingPoints;

    private void syncPointFields() {
        syncingPoints = true;
        for (int r = 0; r < pointFields.size(); r++) {
            int k = pointScroll + r;
            if (k >= S.pts.size()) break;
            for (int a = 0; a < 2; a++) {
                EditBox f = pointFields.get(r)[a];
                String want = coord(S.pts.get(k)[a]);
                if (!f.isFocused() && !f.getValue().equals(want)) f.setValue(want);
            }
        }
        syncingPoints = false;
    }

    private void initBlocks() {
        int rows = BlockChoices.FAMILIES.length + 4,
                pitch = Math.min(ROW, (height - 30 - top()) / rows),
                h = Math.min(20, pitch - 1);
        int
                useW =
                        Math.max(
                                26,
                                Math.max(font.width(Lang.optionStatus(true)), font.width(Lang.optionStatus(false)))
                                        + 8),
                pickX = M + useW + 22,
                pickW = panelW - useW - 22;
        for (int k = 0; k < BlockChoices.FAMILIES.length; k++) {
            Family f = BlockChoices.FAMILIES[k];
            int y = top() + k * pitch;
            boolean on = S.allows(f);
            TabButton use = new TabButton(M, y, useW, h, Lang.optionStatus(on), false, on, () -> {
                S.allow(f, !S.allows(f));
                dirty = true;
                rebuildWidgets();
            });
            if (f == Family.FULL) {
                use.active = false;
                use.setTooltip(Tooltip.create(Component.translatable("curvegen.screen.full_blocks_always_used")));
            } else if (S.floor && !S.is3d() && (f == Family.SLAB || f == Family.STAIRS)) {
                use.active = false;
                use.setTooltip(Tooltip.create(Component.translatable(
                        "curvegen.screen.from_above_s_look_like_full_blocks_so_flat", BlockChoices.familyName(f))));
            } else {
                use.setTooltip(Tooltip.create(Component.translatable(
                        on ? "curvegen.screen.family_in_use" : "curvegen.screen.family_not_in_use",
                        BlockChoices.familyName(f))));
            }
            addRenderableWidget(use);
            Block block = BlockChoices.CHOICE.get(f);
            String full = block.getName().getString(),
                    name = tw(full) <= pickW - 8 ? full : font.plainSubstrByWidth(full, pickW - 8 - tw("…")) + "…";
            boolean used = on && use.active || f == Family.FULL;
            Button pick = Button.builder(
                            used
                                    ? Component.literal(name)
                                    : Component.literal(name).withColor(0xB0B8C2),
                            _ -> minecraft.gui.setScreen(new BlockPickerScreen(this, f, chosen -> {
                                BlockChoices.CHOICE.put(f, chosen);
                                S.fullConnects = BlockChoices.fullConnects(S);
                                dirty = true;
                                textureDirty = true;
                                rebuildWidgets();
                            })))
                    .bounds(pickX, y, pickW, h)
                    .build();
            pick.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                    BlockChoices.familyName(f) + ": " + block.getName().getString())));
            addRenderableWidget(pick);
            icons.add(new Icon(M + useW + 3, y + (h - 16) / 2, new ItemStack(block)));
        }
        cushionControls(top() + BlockChoices.FAMILIES.length * pitch, pitch, h, useW, pickX, pickW);
        AbstractWidget smoothness = percentSlider(
                M, top() + (rows - 2) * pitch, panelW, h, "curvegen.screen.smoothness", S.smoothness, v -> {
                    S.smoothness = v;
                    dirty = true;
                });
        smoothness.active =
                S.trap || S.shelf || S.fence || S.pane || S.wall || ((S.is3d() || !S.floor) && (S.stair || S.slab));
        smoothness.setTooltip(Tooltip.create(Component.translatable(
                smoothness.active ? "curvegen.screen.smoothness_tip" : "curvegen.screen.smoothness_off")));
        int ry = top() + (rows - 1) * pitch, room = paintInStrip ? panelW + 6 : panelW - 4, paintText = 0;
        if (!paintInStrip)
            for (Paint.Source s : Paint.Source.values())
                paintText = Math.max(paintText, tw(paintLabel(s).getString()));
        String match = tr("curvegen.screen.match_a_colour");
        if (tw(match) + paintText + 16 > room) match = tr("curvegen.screen.match_a_colour_short");
        int matchW = paintInStrip ? panelW : tw(match) + Math.max(0, room - tw(match) - paintText) / 2;
        if (!paintInStrip && room - matchW < paintText + 6) {
            matchW = room - paintText - 6;
            match = font.plainSubstrByWidth(match, matchW - 6 - tw("…")) + "…";
        }
        Button matchButton = Button.builder(
                        Component.literal(match),
                        _ -> minecraft.gui.setScreen(new ColorPickerScreen(
                                this, BlockChoices.pickedColor >= 0 ? BlockChoices.pickedColor : 0x8E6B4A, rgb -> {
                                    BlockChoices.autoSelect(rgb);
                                    S.fullConnects = BlockChoices.fullConnects(S);
                                    dirty = true;
                                    textureDirty = true;
                                    rebuildWidgets();
                                })))
                .bounds(M, ry, matchW, h)
                .build();
        matchButton.setTooltip(Tooltip.create(Component.translatable("curvegen.screen.match_a_colour_tip")));
        addRenderableWidget(matchButton);
        if (paintInStrip) {
            hint = tr("curvegen.screen.choose_a_block_per_piece_type_or_match_them");
            hintY = top() + rows * pitch + 2;
            return;
        }
        Button paintButton = Button.builder(
                        paintLabel(S.paint.source), _ -> minecraft.gui.setScreen(new PaintScreen(this)))
                .bounds(M + matchW + 4, ry, panelW - matchW - 4, h)
                .build();
        paintButton.setTooltip(Tooltip.create(Component.translatable("curvegen.screen.paint_button_tip")));
        addRenderableWidget(paintButton);
        hint = tr("curvegen.screen.choose_a_block_per_piece_type_or_match_them");
        hintY = top() + rows * pitch + 2;
    }

    private void cushionControls(int y, int pitch, int h, int useW, int pickX, int pickW) {
        String off = CushionOptions.off(S), levelOff = CushionOptions.levelOff(S);
        TabButton use = new TabButton(M, y, useW, h, Lang.optionStatus(S.cushions), false, S.cushions, () -> {
            S.cushions = !S.cushions;
            dirty = true;
            rebuildWidgets();
        });
        use.active = off == null;
        use.setTooltip(Tooltip.create(Component.translatable(
                off != null ? off : S.cushions ? "curvegen.cushions.in_use" : "curvegen.cushions.not_in_use")));
        addRenderableWidget(use);
        DyeColor color = CushionOptions.color(S);
        String full = CushionOptions.colorName(color).getString();
        Component name = Component.literal(TwoLines.clip(font, full, pickW - 8));
        Button pick = Button.builder(
                        levelOff == null ? name : name.copy().withColor(0xB0B8C2),
                        _ -> minecraft.gui.setScreen(new CushionPickerScreen(this, chosen -> {
                            S.cushionColor = chosen;
                            textureDirty = true;
                            rebuildWidgets();
                        })))
                .bounds(pickX, y, pickW, h)
                .build();
        pick.setTooltip(Tooltip.create(
                color == null
                        ? Component.translatable("curvegen.cushions.match.tip")
                        : Component.literal(tr("curvegen.cushions") + ": " + full)));
        addRenderableWidget(pick);
        icons.add(new Icon(M + useW + 3, y + (h - 16) / 2, CushionOptions.icon(color)));
        CycleButton<CushionLevel> level = CycleButton.<CushionLevel>builder(
                        v -> Component.translatable(CushionOptions.name(v)), S.cushionLevel)
                .withValues(CushionLevel.values())
                .withTooltip(v -> Tooltip.create(
                        Component.translatable(levelOff != null ? levelOff : CushionOptions.name(v) + ".tip")))
                .create(M, y + pitch, panelW, h, Component.translatable("curvegen.cushions.placement"), (_, v) -> {
                    S.cushionLevel = v;
                    dirty = true;
                });
        level.active = levelOff == null;
        addRenderableWidget(level);
    }

    private int countScroll, countContentH;

    private record CountRow(
            boolean header,
            String text,
            String count,
            int countW,
            int state,
            boolean dim,
            String tip,
            boolean solid,
            ItemStack item) {
        CountRow(
                boolean header,
                String text,
                String count,
                int countW,
                int state,
                boolean dim,
                String tip,
                boolean solid) {
            this(header, text, count, countW, state, dim, tip, solid, null);
        }
    }

    private List<CountRow> countRows;
    private Object countResult;
    private int countDepth;
    private static final int ICON = 14;
    private static final int[][][] ICON_RECTS = new int[Pieces.COUNT][][];

    private List<Integer> statesFor(Family f, boolean floor) {
        List<Integer> out = new ArrayList<>();
        switch (f) {
            case FULL -> out.add(Pieces.FULL);
            case SLAB -> {
                if (!floor) {
                    out.add(Pieces.SLAB_B);
                    out.add(Pieces.SLAB_T);
                }
            }
            case STAIRS -> {
                if (!floor) for (int st = Pieces.ST_UR; st <= Pieces.ST_DL; st++) out.add(st);
            }
            case TRAPDOOR ->
                out.addAll(
                        floor
                                ? List.of(Pieces.TD_L, Pieces.TD_R, Pieces.F_TD_U, Pieces.F_TD_D)
                                : List.of(Pieces.TD_B, Pieces.TD_T, Pieces.TD_L, Pieces.TD_R));
            case SHELF ->
                out.addAll(
                        floor
                                ? List.of(Pieces.F_SH_L, Pieces.F_SH_R, Pieces.F_SH_U, Pieces.F_SH_D)
                                : List.of(Pieces.SH_L, Pieces.SH_R));
            case FENCE -> {
                int b = floor ? Pieces.F_FENCE : Pieces.FENCE;
                for (int k = 0; k < (floor ? 16 : 4); k++) out.add(b + k);
            }
            case PANE -> {
                int b = floor ? Pieces.F_PANE : Pieces.PANE;
                for (int k = 0; k < (floor ? 16 : 4); k++) out.add(b + k);
            }
            case WALL -> {
                if (floor) for (int k = 0; k < 16; k++) out.add(Pieces.F_WALL + k);
                else
                    for (int st = Pieces.WALL; st < Pieces.F_TD_U; st++) {
                        int l = Pieces.wallLeft(st), r = Pieces.wallRight(st);
                        boolean possible = Pieces.wallPost(st)
                                == (S.depth > 1 || Pieces.wallPostRule(l, r, Pieces.wallCovered(st)));
                        if (possible || result.counts()[st] > 0) out.add(st);
                    }
            }
            case CHAIN -> {
                out.add(Pieces.CHAIN_H);
                out.add(Pieces.CHAIN_V);
            }
            case ROD -> {
                for (int st = Pieces.ROD_U; st <= Pieces.ROD_R; st++) out.add(st);
            }
            default -> {}
        }
        return out;
    }

    private List<CountRow> countRows() {
        Repaint3.View view = mode3d ? painted3() : null;
        Object from = mode3d ? view != null ? view : solved3 : result;
        if (countRows != null && countResult == from && countDepth == S.depth) return countRows;
        List<CountRow> rows = new ArrayList<>();
        countRows = rows;
        countResult = from;
        countDepth = S.depth;
        if (mode3d) {
            countRows3(rows);
            return rows;
        }
        if (result == null || result.target().error != null) return rows;
        boolean floor = result.floor();
        int mult = Math.max(1, S.depth);
        Painted painted = painted();
        PaintBlocks.Resolved resolved =
                painted == null ? null : PaintBlocks.resolve(painted, net.minecraft.core.Direction.UP);
        for (Family f : BlockChoices.FAMILIES) {
            java.util.LinkedHashMap<String, int[]> merged = new java.util.LinkedHashMap<>();
            for (int st : statesFor(f, floor))
                merged.computeIfAbsent(Pieces.SHORT_NAME[st], _ -> new int[] {st, 0})[1] += result.counts()[st] * mult;
            long total = 0;
            for (int[] m : merged.values()) total += m[1];
            if (painted != null && painted.open() > 0)
                total = java.util.Arrays.stream(painted.counts()[f.ordinal()]).sum();
            boolean unused = floor && (f == Family.SLAB || f == Family.STAIRS);
            String blockName = BlockChoices.CHOICE.get(f).getName().getString();
            String n = String.valueOf(total);
            int nw = tw(n);
            String title = unused
                    ? tr("curvegen.screen.family_unused_flat", BlockChoices.familyName(f))
                    : S.allows(f)
                            ? BlockChoices.familyName(f)
                            : tr("curvegen.screen.family_off", BlockChoices.familyName(f));
            rows.add(header(title, n, nw, unused || !S.allows(f) || total == 0, blockName, false));
            if (painted != null) {
                paintedRows(rows, f, painted, resolved);
                continue;
            }
            for (var e : merged.entrySet()) {
                int st = e.getValue()[0], count = e.getValue()[1];
                n = String.valueOf(count);
                nw = tw(n);
                String name = tr(e.getKey());
                int room = panelW - 20 - nw - 6;
                if (tw(name) > room) name = font.plainSubstrByWidth(name, room - tw("…")) + "…";
                rows.add(new CountRow(
                        false,
                        name,
                        n,
                        nw,
                        st,
                        count == 0,
                        tr("curvegen.screen.piece_count", tr(Pieces.NAME[st]), blockName, count),
                        false));
            }
        }
        cushionRows(rows, painted, resolved);
        return rows;
    }

    private void cushionRows(List<CountRow> rows, Painted painted, PaintBlocks.Resolved resolved) {
        if (!S.usesCushions() && result.cushions().isEmpty()) return;
        List<DyeColor> colors = new ArrayList<>();
        for (int k = 0; k < Math.max(1, S.depth); k++)
            for (Cushion c : PaintBlocks.cushions2D(result, k, painted))
                colors.add(PaintBlocks.cushionColor(
                        result, c, k, painted, resolved, BlockChoices.CHOICE, CushionOptions.color(S)));
        cushionRows(rows, colors);
    }

    private void cushionRows(List<CountRow> rows, List<DyeColor> colors) {
        int[] counts = new int[DyeColor.VALUES.size()];
        for (DyeColor color : colors) counts[color.ordinal()]++;
        int total = colors.size();
        String n = String.valueOf(total), many = tr("curvegen.editor.many_cushions", total);
        String name = tr("curvegen.cushions");
        rows.add(header(name, n, tw(n), total == 0, total > Editor.MANY_CUSHIONS ? many : name, false));
        for (DyeColor color : DyeColor.VALUES) {
            int count = counts[color.ordinal()];
            if (count > 0) rows.add(itemRow(CushionOptions.icon(color), name, count));
        }
    }

    private CountRow itemRow(ItemStack item, String kind, long count) {
        String full = item.getHoverName().getString(), n = String.valueOf(count), name = full;
        int nw = tw(n), room = panelW - 20 - nw - 6;
        if (tw(name) > room) name = font.plainSubstrByWidth(name, room - tw("…")) + "…";
        return new CountRow(
                false, name, n, nw, -1, false, tr("curvegen.screen.piece_count", kind, full, count), false, item);
    }

    private int openPieces() {
        Painted p = painted();
        if (p == null || p.open() == 0 || result == null) return 0;
        if (p == openFor) return openPieces;
        int n = result.nx() * result.ny(), open = 0;
        for (int c = 0; c < n; c++) {
            if (result.grid()[c] != Pieces.EMPTY && p.at(c) == Painted.OPEN) open++;
        }
        openFor = p;
        return openPieces = open;
    }

    private Painted openFor;
    private int openPieces;

    private CountRow header(String title, String n, int nw, boolean dim, String blockName, boolean solid) {
        int room = panelW - nw - 6;
        if (tw(title) <= room) return new CountRow(true, title, n, nw, -1, dim, blockName, solid);
        return new CountRow(
                true,
                font.plainSubstrByWidth(title, room - tw("…")) + "…",
                n,
                nw,
                -1,
                dim,
                title + '\n' + blockName,
                solid);
    }

    private void paintedRows(List<CountRow> rows, Family f, Painted painted, PaintBlocks.Resolved resolved) {
        long[] counts = painted.counts()[f.ordinal()];
        java.util.Map<Block, Long> byBlock = new java.util.LinkedHashMap<>();
        for (int e = 0; e < counts.length; e++) {
            if (counts[e] == 0) continue;
            Block b = resolved.block(e - 1);
            byBlock.merge(b != null ? b : BlockChoices.CHOICE.get(f), counts[e], Long::sum);
        }
        List<java.util.Map.Entry<Block, Long>> sorted = new ArrayList<>(byBlock.entrySet());
        sorted.sort(java.util.Map.Entry.<Block, Long>comparingByValue().reversed());
        for (var e : sorted) rows.add(itemRow(new ItemStack(e.getKey()), BlockChoices.familyName(f), e.getValue()));
    }

    private void countRows3(List<CountRow> rows) {
        if (solved3 == null || solved3.error != null) return;
        Repaint3.View view = painted3();
        Solver3.Result built = view == null ? solved3.result : view.done().result();
        int[] counts = built.counts();
        Painted painted = view == null ? null : view.done().painted();
        PaintBlocks.Resolved resolved =
                painted == null ? null : PaintBlocks.resolve(painted, PaintBlocks.viewer3(view.done()));
        for (Family f : BlockChoices.FAMILIES) {
            int total = 0;
            for (Count3.Group g : Count3.GROUPS) if (g.family() == f) total += g.count(counts);
            String blockName = BlockChoices.CHOICE.get(f).getName().getString();
            String n = String.valueOf(total);
            int nw = tw(n);
            String title = S.allows(f)
                    ? BlockChoices.familyName(f)
                    : tr("curvegen.screen.family_off", BlockChoices.familyName(f));
            rows.add(header(title, n, nw, !S.allows(f) || total == 0, blockName, true));
            if (painted != null) {
                paintedRows(rows, f, painted, resolved);
                continue;
            }
            for (Count3.Group g : Count3.GROUPS) {
                if (g.family() != f) continue;
                int count = g.count(counts);
                n = String.valueOf(count);
                nw = tw(n);
                String name = Lang.text(g.name());
                int room = panelW - 20 - nw - 6;
                if (tw(name) > room) name = font.plainSubstrByWidth(name, room - tw("…")) + "…";
                String full = f == Family.FULL
                        ? Lang.text(g.name())
                        : tr("curvegen.screen.piece_family_state", BlockChoices.familyName(f), Lang.text(g.name()));
                rows.add(new CountRow(
                        false,
                        name,
                        n,
                        nw,
                        g.icon(),
                        count == 0,
                        tr("curvegen.screen.piece_count", full, blockName, count),
                        true));
            }
        }
        if (S.usesCushions() || !built.cushions().isEmpty())
            cushionRows(
                    rows,
                    PaintBlocks.cushions3D(built, painted, new PaintBlocks.States3(resolved), CushionOptions.color(S))
                            .stream()
                            .map(PlacedCushion::color)
                            .toList());
    }

    private void drawIcon3(GuiGraphicsExtractor ctx, int s, int x, int y, boolean dim) {
        ctx.fill(x - 1, y - 1, x + ICON + 1, y + ICON + 1, 0x40FFFFFF);
        ctx.fill(x, y, x + ICON, y + ICON, PreviewTexture.BG);
        int fill =
                0xFF000000 | Preview3.families(colors, BlockChoices.CHOICE, S.topColours)[Pieces3.FAMILY[s].ordinal()];
        if (dim) fill = (fill & 0xFFFFFF) | 0x58000000;
        for (int[] b : Pieces3.BOXES[s]) {
            int x0 = Math.round(b[0] * ICON / 16f), x1 = Math.max(x0 + 1, Math.round(b[3] * ICON / 16f));
            int y0 = Math.round((16 - b[4]) * ICON / 16f), y1 = Math.max(y0 + 1, Math.round((16 - b[1]) * ICON / 16f));
            ctx.fill(x + x0, y + y0, x + x1, y + y1, fill);
        }
    }

    private int countBottom() {
        return height - 38;
    }

    private void drawCount(GuiGraphicsExtractor ctx, int mx, int my) {
        int top = top(), bottom = countBottom(), x0 = M, x1 = M + panelW;
        ctx.enableScissor(x0, top, x1 + 4, bottom);
        int y = top - countScroll;
        String tip = null;
        for (CountRow r : countRows()) {
            if (r.header) y += 4;
            int h = r.header ? 14 : 17;
            if (y + h <= top || y + h > bottom) {
                y += h;
                continue;
            }
            if (r.header) {
                int c = r.dim ? 0xFF8C96A2 : 0xFFE4E9EF;
                ctx.text(font, r.text, x0, y, c, false);
                ctx.text(font, r.count, x1 - r.countW, y, c, false);
                ctx.fill(x0, y + 10, x1, y + 11, 0x40FFFFFF);
                if (my >= y && my < y + 11 && mx >= x0 && mx < x1 && my >= top && my < bottom) tip = r.tip;
            } else {
                if (r.item != null) ctx.item(r.item, x0, y);
                else if (r.solid) drawIcon3(ctx, r.state, x0 + 1, y + 1, r.dim);
                else drawIcon(ctx, r.state, x0 + 1, y + 1, r.dim);
                int c = r.dim ? 0xFF78818D : 0xFFC8CED6;
                ctx.text(font, r.text, x0 + 20, y + 4, c, false);
                ctx.text(font, r.count, x1 - r.countW, y + 4, r.dim ? 0xFF78818D : 0xFFFFFFFF, false);
                if (my >= y && my < y + 16 && mx >= x0 && mx < x1 && my >= top && my < bottom) tip = r.tip;
            }
            y += h;
        }
        countContentH = y + countScroll - top;
        int view = bottom - top;
        if (countScroll > 0) ctx.fillGradient(x0, top, x1 + 1, top + 10, CARD, CARD & 0xFFFFFF);
        ctx.disableScissor();
        if (countContentH - countScroll > view) {
            int cx = (x0 + x1) / 2, ay = bottom + 2;
            for (int k = 0; k < 4; k++) ctx.fill(cx - 4 + k, ay + k, cx + 4 - k, ay + k + 1, 0xC0FFFFFF);
        }
        if (countContentH > view) {
            int bar = Math.max(10, view * view / countContentH),
                    by = top + (view - bar) * countScroll / (countContentH - view);
            ctx.fill(x1 + 1, top, x1 + 4, bottom, 0x40FFFFFF);
            ctx.fill(x1 + 1, by, x1 + 4, by + bar, 0xC0FFFFFF);
        }
        if (tip != null) ctx.setTooltipForNextFrame(font.split(Component.literal(tip), width), mx, my);
    }

    private void drawIcon(GuiGraphicsExtractor ctx, int p, int x, int y, boolean dim) {
        ctx.fill(x - 1, y - 1, x + ICON + 1, y + ICON + 1, 0x40FFFFFF);
        ctx.fill(x, y, x + ICON, y + ICON, PreviewTexture.BG);
        int[][] rects = ICON_RECTS[p];
        if (rects == null) rects = ICON_RECTS[p] = Silhouette.rects(p, ICON);
        int fill = PreviewTexture.colorFor(p, colors), dark = PreviewTexture.darken(fill, 0.55f);
        if (dim) {
            fill = (fill & 0xFFFFFF) | 0x58000000;
            dark = (dark & 0xFFFFFF) | 0x58000000;
        }
        for (int[] r : rects) ctx.fill(x + r[0], y + r[1], x + r[2], y + r[3], r[4] == 1 ? dark : fill);
    }

    private static final class Bind {
        final EditBox field;
        final Supplier<String> text;
        final BooleanSupplier on;
        final String tip, offTip;
        Boolean was;

        Bind(EditBox field, Supplier<String> text, BooleanSupplier on, String tip, String offTip) {
            this.field = field;
            this.text = text;
            this.on = on;
            this.tip = tip;
            this.offTip = offTip;
        }
    }

    private final List<Bind> binds = new ArrayList<>();
    private final List<Runnable> live = new ArrayList<>();
    private int pitch3, h3;

    private static boolean always() {
        return true;
    }

    private void rows3(int rows, int reserve) {
        pitch3 = Math.max(14, Math.min(ROW, (presetRowY() - 2 - top() - reserve) / rows));
        h3 = Math.min(20, pitch3 - 2);
    }

    private int r3(int n) {
        return top() + n * pitch3;
    }

    private void label3(int x, int row, String text) {
        label3(x, row, text, () -> true);
    }

    private void label3(int x, int row, String text, BooleanSupplier on) {
        labels.add(new Label(x, r3(row) + (h3 - 8) / 2, text, on));
    }

    private <W extends AbstractWidget> W short3(W w) {
        w.setHeight(h3);
        return addRenderableWidget(w);
    }

    private void bind(EditBox f, Supplier<String> text, BooleanSupplier on, String tip, String offTip) {
        Bind b = new Bind(f, text, on, tip, offTip);
        binds.add(b);
        sync(b);
    }

    private void sync(Bind b) {
        boolean on = b.on.getAsBoolean();
        if (b.was == null || b.was != on) {
            b.was = on;
            b.field.setEditable(on);
            String tip = on ? b.tip : b.offTip;
            fieldTip(b.field, tip == null ? null : Tooltip.create(Component.literal(tip)));
        }
        String want = b.text.get();
        if (!b.field.isFocused() && !b.field.getValue().equals(want)) b.field.setValue(want);
    }

    private void syncBinds() {
        syncingPoints = true;
        for (Bind b : binds) sync(b);
        syncingPoints = false;
        for (Runnable r : live) r.run();
    }

    private EditBox whole(
            int x,
            int row,
            int w,
            IntSupplier get,
            IntConsumer set,
            int min,
            int max,
            BooleanSupplier on,
            String tip,
            String offTip) {
        EditBox f = spin(
                x,
                r3(row),
                w,
                h3,
                String.valueOf(get.getAsInt()),
                v -> {
                    if (syncingPoints || !on.getAsBoolean()) return;
                    int n = clampInt(v, min, max, get.getAsInt());
                    if (n != get.getAsInt()) {
                        set.accept(n);
                        dirty = true;
                    }
                },
                get::getAsInt,
                1,
                min,
                max,
                on,
                true);
        bind(f, () -> String.valueOf(get.getAsInt()), on, tip, offTip);
        return f;
    }

    private EditBox thickness(int row, DoubleSupplier get, DoubleConsumer set, BooleanSupplier on, String offTip) {
        label3(M, row, tr("curvegen.screen.thickness"), on);
        EditBox f = spin(
                M + 60,
                r3(row),
                panelW - 60,
                h3,
                fmt(get.getAsDouble()),
                v -> {
                    if (syncingPoints || !on.getAsBoolean()) return;
                    double n = clampNum(v, 0.0625, 50, get.getAsDouble());
                    if (n != get.getAsDouble()) {
                        set.accept(n);
                        dirty = true;
                    }
                },
                get,
                0.25,
                0.0625,
                50,
                on,
                false);
        bind(f, () -> fmt(get.getAsDouble()), on, null, offTip);
        return f;
    }

    private void sizes3(
            int row,
            String[] names,
            String[] tips,
            IntSupplier[] get,
            IntConsumer[] set,
            BooleanSupplier[] on,
            String offTip) {
        int cell = (panelW + 2) / 3;
        int lw = Math.min(12, cell - 2 - ARROW_SLOT - 8 - tw(String.valueOf(Shape3.MAX_SIZE)));
        for (int k = 0; k < 3; k++) {
            int x = M + k * cell;
            label3(x, row, names[k], on[k]);
            whole(x + lw, row, cell - lw - 2, get[k], set[k], 1, Shape3.MAX_SIZE, on[k], tips[k], offTip);
        }
    }

    private static String[] whd() {
        return new String[] {tr("curvegen.screen.w"), tr("curvegen.screen.h"), tr("curvegen.screen.d")};
    }

    private void initEllipsoid() {
        rows3(3, 46);
        sizes3(
                0,
                whd(),
                new String[] {
                    tr("curvegen.screen.width_from_west_to_east"),
                    tr("curvegen.screen.height_tooltip"),
                    tr("curvegen.screen.depth_from_north_to_south")
                },
                new IntSupplier[] {() -> S.e3W, () -> S.e3H, () -> S.e3D},
                new IntConsumer[] {v -> S.e3W = v, v -> S.e3H = v, v -> S.e3D = v},
                new BooleanSupplier[] {CurveScreen::always, CurveScreen::always, CurveScreen::always},
                null);
        short3(ellipseMode(r3(1), S.e3Mode, v -> S.e3Mode = v));
        thickness(
                2,
                () -> S.e3T,
                v -> S.e3T = v,
                () -> S.e3Mode == EllipseMode.OUTWARDS
                        || S.e3Mode == EllipseMode.INWARDS
                        || S.e3Mode == EllipseMode.MIDDLE,
                tr("curvegen.screen.only_the_thick_shapes_have_a_thickness"));
        hint = switch (S.e3Mode) {
            case THIN -> tr("curvegen.screen.a_hollow_shell_the_outer_surface_follows_the_ellipsoid");
            case FILLED -> tr("curvegen.screen.everything_inside_the_ellipsoid");
            case OUTWARDS -> tr("curvegen.screen.a_shell_that_grows_outwards_from_the_ellipsoid");
            case INWARDS -> tr("curvegen.screen.a_shell_that_grows_inwards_from_the_ellipsoid");
            case MIDDLE -> tr("curvegen.screen.a_shell_centred_on_the_ellipsoid");
        };
        hintY = r3(3) + 2;
    }

    private record TorusSize(int ring, int tube, int width, int height, int depth) {
        void restore() {
            S.tRing = ring;
            S.tTube = tube;
            S.tW = width;
            S.tH = height;
            S.tD = depth;
        }
    }

    private final class TorusField extends EditBox {
        private TorusSize beforeEdit;

        TorusField(int x, int w) {
            super(CurveScreen.this.font, x, r3(1), w - ARROW_SLOT, h3, Component.empty());
        }

        @Override
        public void setFocused(boolean focused) {
            if (focused != isFocused()) beforeEdit = focused ? new TorusSize(S.tRing, S.tTube, S.tW, S.tH, S.tD) : null;
            super.setFocused(focused);
        }
    }

    private void torusField(int x, int w, IntSupplier get, IntConsumer set, String tip) {
        TorusField field = new TorusField(x, w);
        Supplier<String> text = () -> String.valueOf(get.getAsInt());
        spin(
                field,
                text.get(),
                v -> {
                    if (syncingPoints) return;
                    int value = clampInt(v, 1, Shape3.MAX_SIZE, get.getAsInt());
                    if (value == get.getAsInt()) return;
                    if (field.beforeEdit != null) field.beforeEdit.restore();
                    set.accept(value);
                    dirty = true;
                },
                get::getAsInt,
                1,
                1,
                Shape3.MAX_SIZE,
                CurveScreen::always,
                true);
        bind(field, text, CurveScreen::always, tip, null);
    }

    private void initTorus() {
        rows3(3, 46);
        sizes3(
                0,
                whd(),
                new String[] {
                    tr("curvegen.screen.width_of_the_box_the_ring_is_stretched_to"),
                    tr("curvegen.screen.height_of_the_box_the_ring_is_stretched_to"),
                    tr("curvegen.screen.depth_of_the_box_the_ring_is_stretched_to")
                },
                new IntSupplier[] {() -> S.tW, () -> S.tH, () -> S.tD},
                new IntConsumer[] {v -> S.tW = v, v -> S.tH = v, v -> S.tD = v},
                new BooleanSupplier[] {CurveScreen::always, CurveScreen::always, CurveScreen::always},
                null);
        int half = panelW / 2;
        int ringL = tw(tr("curvegen.screen.ring")) + 6, tubeL = tw(tr("curvegen.screen.tube")) + 6;
        label3(M, 1, tr("curvegen.screen.ring"));
        torusField(
                M + ringL,
                half - ringL - 3,
                () -> S.tRing,
                v -> Edit3D.setRing(S, v),
                tr("curvegen.screen.how_far_across_the_round_ring_is_changing_it"));
        label3(M + half + 3, 1, tr("curvegen.screen.tube"));
        torusField(
                M + half + 3 + tubeL,
                panelW - half - 3 - tubeL,
                () -> S.tTube,
                v -> Edit3D.setTube(S, v),
                tr("curvegen.screen.how_thick_the_tube_is_up_to_the_ring"));
        short3(cycler(
                List.of(false, true),
                S.tHollow,
                v -> Component.translatable(v ? "curvegen.screen.hollow" : "curvegen.screen.filled"),
                M,
                r3(2),
                panelW,
                tr("curvegen.screen.shape"),
                v -> {
                    S.tHollow = v;
                    dirty = true;
                }));
        hint = tr("curvegen.screen.ring_and_tube_describe_a_round_ring_the_box");
        hintY = r3(3) + 2;
    }

    private void rangeRow(
            int[] r, int row, String axis, String from, String to, Consumer<String> setFrom, Consumer<String> setTo) {
        int y = mode3d ? r3(row) : row(row), h = mode3d ? h3 : 20;
        labels.add(new Label(M, y + (h - 8) / 2, axis));
        labels.add(new Label(r[2], y + (h - 8) / 2, tr("curvegen.screen.to")));
        rangeField(r[0], y, r[1], h, Component.translatable("curvegen.screen.s_from", axis), from, setFrom);
        rangeField(r[3], y, r[4], h, Component.translatable("curvegen.screen.s_to", axis), to, setTo);
    }

    private void rangeField(int x, int y, int w, int h, Component name, String value, Consumer<String> set) {
        EditBox f = new EditBox(font, x, y, w, h, name);
        f.setMaxLength(64);
        f.setValue(value);
        f.setResponder(v -> {
            set.accept(v);
            dirty = true;
        });
        fieldTip(f, Tooltip.create(name));
        addRenderableWidget(f);
    }

    private void initEquation3() {
        rows3(8, 0);
        EditBox eq = new EditBox(font, M, r3(0), panelW, h3, Component.translatable("curvegen.screen.equation"));
        eq.setMaxLength(256);
        eq.setValue(S.src3);
        eq.setResponder(v -> {
            S.src3 = v;
            dirty = true;
        });
        named(eq, "curvegen.screen.anything_in_x_y_and_z_with_or_where");
        addRenderableWidget(eq);
        int[] range = pair(12, tw(tr("curvegen.screen.to")) + 8);
        rangeRow(range, 1, "x", S.x3min, S.x3max, v -> S.x3min = v, v -> S.x3max = v);
        rangeRow(range, 2, "y", S.y3min, S.y3max, v -> S.y3min = v, v -> S.y3max = v);
        rangeRow(range, 3, "z", S.z3min, S.z3max, v -> S.z3min = v, v -> S.z3max = v);
        BooleanSupplier free = () -> !S.q3Lock;
        sizes3(
                4,
                whd(),
                new String[] {
                    tr("curvegen.screen.width_in_blocks_along_x"),
                    tr("curvegen.screen.height_in_blocks_along_z"),
                    tr("curvegen.screen.depth_in_blocks_along_y")
                },
                new IntSupplier[] {
                    () -> S.q3W, () -> S.q3Lock ? live3().ny() : S.q3H, () -> S.q3Lock ? live3().nz() : S.q3D
                },
                new IntConsumer[] {v -> S.q3W = v, v -> S.q3H = v, v -> S.q3D = v},
                new BooleanSupplier[] {CurveScreen::always, free, free},
                tr("curvegen.screen.same_scale_works_this_out_from_the_width_and"));
        short3(toggle(S.q3Lock, M, r3(5), panelW, tr("curvegen.screen.same_scale"), v -> {
            if (!v && live3().error() == null) {
                S.q3D = live3().nz();
                S.q3H = live3().ny();
            }
            S.q3Lock = v;
            dirty = true;
        }));
        CycleButton<Eq3Mode> shape = short3(cycler(
                List.of(Eq3Mode.values()),
                S.q3Mode,
                m -> Component.literal(
                        switch (m) {
                            case SURFACE -> tr("curvegen.screen.surface");
                            case BELOW -> tr("curvegen.screen.fill_below");
                            case ABOVE -> tr("curvegen.screen.fill_above");
                        }),
                M,
                r3(6),
                panelW,
                tr("curvegen.screen.shape"),
                v -> {
                    S.q3Mode = v;
                    dirty = true;
                }));
        boolean[] was = {false};
        Runnable inequality = () -> {
            boolean ineq = isInequality(S.src3);
            if (ineq == was[0] && shape.active == !ineq) return;
            was[0] = ineq;
            shape.active = !ineq;
            shape.setTooltip(
                    ineq
                            ? Tooltip.create(Component.translatable(
                                    "curvegen.screen.your_inequality_sets_the_shape_use_to_choose_it"))
                            : null);
        };
        inequality.run();
        live.add(inequality);
        thickness(
                7,
                () -> S.q3T,
                v -> S.q3T = v,
                () -> !isInequality(S.src3) && S.q3Mode == Eq3Mode.SURFACE,
                tr("curvegen.screen.only_a_surface_has_a_thickness"));
    }

    private void initBezier3() {
        rows3(5, 16 + 3 * POINT_ROW);
        sizes3(
                0,
                whd(),
                new String[] {
                    tr("curvegen.screen.width_of_the_box_the_curve_is_in"),
                    tr("curvegen.screen.height_of_the_box_the_curve_is_in"),
                    tr("curvegen.screen.depth_of_the_box_the_curve_is_in")
                },
                new IntSupplier[] {() -> S.b3W, () -> S.b3H, () -> S.b3D},
                new IntConsumer[] {v -> S.b3W = v, v -> S.b3H = v, v -> S.b3D = v},
                new BooleanSupplier[] {CurveScreen::always, CurveScreen::always, CurveScreen::always},
                null);
        CycleButton<Integer> shape = short3(cycler(
                List.of(0, 1, 2),
                !S.b3Hollow ? 0 : S.b3Open ? 1 : 2,
                m -> Component.translatable(
                        m == 0
                                ? "curvegen.screen.line"
                                : m == 1 ? "curvegen.screen.hollow" : "curvegen.screen.hollow_capped"),
                M,
                r3(1),
                panelW,
                tr("curvegen.screen.shape"),
                Tooltip.create(Component.translatable("curvegen.screen.curve_shape_tooltip")),
                m -> {
                    S.b3Hollow = m != 0;
                    if (m != 0) S.b3Open = m == 1;
                    dirty = true;
                }));
        boolean[] was = {false};
        Runnable room = () -> {
            boolean on = S.b3T >= ShapeSettings.HOLLOW_MIN;
            if (on == was[0] && shape.active == on) return;
            was[0] = on;
            shape.active = on;
            shape.setTooltip(Tooltip.create(Component.translatable(
                    on ? "curvegen.screen.curve_shape_tooltip" : "curvegen.option.off.hollow_thin")));
        };
        room.run();
        live.add(room);
        thickness(2, () -> S.b3T, v -> S.b3T = v, CurveScreen::always, null);
        short3(snap(r3(3), panelW));
        int n = S.pts3.size();
        Button add = Button.builder(Component.translatable("curvegen.screen.add_point"), _ -> {
                    if (Bezier3.insert(S.pts3, 0.5) >= 0) {
                        dirty = true;
                        rebuildWidgets();
                    }
                })
                .bounds(M, r3(4), half(), h3)
                .build();
        add.active = n < Bezier3.MAX_POINTS;
        add.setTooltip(Tooltip.create(Component.literal(
                add.active
                        ? tr("curvegen.screen.adds_a_point_without_changing_the_curve_the_points")
                        : tr("curvegen.screen.a_curve_can_have_s_points_at_most", Bezier3.MAX_POINTS))));
        Button rem = Button.builder(Component.translatable("curvegen.screen.simplify"), _ -> {
                    if (S.pts3.size() > 2) {
                        List<double[]> fewer = Bezier3.reduce(S.pts3);
                        S.pts3.clear();
                        S.pts3.addAll(fewer);
                        dirty = true;
                        rebuildWidgets();
                    }
                })
                .bounds(M + panelW - half(), r3(4), half(), h3)
                .build();
        rem.active = n > 2;
        rem.setTooltip(Tooltip.create(Component.literal(
                rem.active
                        ? tr("curvegen.screen.takes_a_point_out_and_keeps_the_curve_as")
                        : tr("curvegen.screen.curve_minimum_points_tooltip"))));
        addRenderableWidget(add);
        addRenderableWidget(rem);
        pointList3(5, S.pts3, 0);
        handleHint();
    }

    private void initSurface() {
        rows3(4, 16 + 3 * POINT_ROW);
        sizes3(
                0,
                whd(),
                new String[] {
                    tr("curvegen.screen.width_of_the_box_the_surface_is_in"),
                    tr("curvegen.screen.height_of_the_box_the_surface_is_in"),
                    tr("curvegen.screen.depth_of_the_box_the_surface_is_in")
                },
                new IntSupplier[] {() -> S.sW, () -> S.sH, () -> S.sD},
                new IntConsumer[] {v -> S.sW = v, v -> S.sH = v, v -> S.sD = v},
                new BooleanSupplier[] {CurveScreen::always, CurveScreen::always, CurveScreen::always},
                null);
        thickness(1, () -> S.sT, v -> S.sT = v, CurveScreen::always, null);
        short3(snap(r3(2), panelW));
        int rowsW = tw(tr("curvegen.screen.rows")) + 5,
                colsW = tw(tr("curvegen.screen.columns")),
                gridW = (panelW - rowsW - 7 - colsW) / 2;
        label3(M, 3, tr("curvegen.screen.rows"));
        whole(
                M + rowsW,
                3,
                gridW,
                () -> S.sRows,
                v -> grid(v, S.sCols),
                Bezier3.MIN_GRID,
                Bezier3.MAX_GRID,
                CurveScreen::always,
                tr("curvegen.screen.surface_rows_hint", Bezier3.MIN_GRID, Bezier3.MAX_GRID),
                null);
        label3(M + panelW - gridW - colsW - 3, 3, tr("curvegen.screen.columns"));
        whole(
                M + panelW - gridW,
                3,
                gridW,
                () -> S.sCols,
                v -> grid(S.sRows, v),
                Bezier3.MIN_GRID,
                Bezier3.MAX_GRID,
                CurveScreen::always,
                tr("curvegen.screen.surface_columns_hint", Bezier3.MIN_GRID, Bezier3.MAX_GRID),
                null);
        pointList3(4, S.sPts, S.sCols);
        hint = tr("curvegen.screen.surface_handles_hint");
        hintY = listTop + Math.min(listCount, listVisible) * POINT_ROW + 2;
    }

    private void grid(int rows, int cols) {
        while (S.sRows < rows && Bezier3.addRow(S, 0.5) >= 0) {}
        while (S.sRows > rows && Bezier3.removeRow(S)) {}
        while (S.sCols < cols && Bezier3.addColumn(S, 0.5) >= 0) {}
        while (S.sCols > cols && Bezier3.removeColumn(S)) {}
        relist = true;
    }

    private void pointList3(int row, List<double[]> pts, int cols) {
        boolean grid = cols > 0;
        int n = pts.size(), x0 = M + (grid ? 18 : 14), fw = (panelW - (grid ? 22 : 37)) / 3, step = fw + 2;
        for (int a = 0; a < 3; a++)
            labels.add(new Label(x0 + a * step + fw / 2 - 3, r3(row) + 1, String.valueOf("xyz".charAt(a))));
        listCount = n;
        listTop = r3(row) + 11;
        listVisible = Math.max(1, (presetRowY() - 4 - listTop) / POINT_ROW);
        pointScroll = Math.max(0, Math.min(pointScroll, n - listVisible));
        for (int k = pointScroll; k < Math.min(n, pointScroll + listVisible); k++) {
            int y = listTop + (k - pointScroll) * POINT_ROW, idx = k;
            String name = grid ? (k / cols + 1) + "," + (k % cols + 1) : String.valueOf(k + 1);
            labels.add(new Label(M, y + 4, name));
            for (int axis = 0; axis < 3; axis++) {
                int a = axis;
                EditBox f = new EditBox(
                        font,
                        x0 + a * step,
                        y,
                        fw,
                        16,
                        Component.translatable("curvegen.screen.point_s_s", name, String.valueOf("xyz".charAt(a))));
                f.setMaxLength(12);
                f.setValue(coord(pts.get(k)[a]));
                f.setResponder(v -> {
                    if (syncingPoints || idx >= pts.size()) return;
                    double d = parseNumber(v);
                    if (Double.isFinite(d) && d != pts.get(idx)[a]) {
                        pts.get(idx)[a] = d;
                        dirty = true;
                    }
                });
                addRenderableWidget(f);
                bind(
                        f,
                        () -> idx < pts.size() ? coord(pts.get(idx)[a]) : "",
                        CurveScreen::always,
                        f.getMessage().getString(),
                        null);
                wheel(
                        f,
                        dir -> {
                            if (idx >= pts.size()) return;
                            double v = pts.get(idx)[a],
                                    max =
                                            (tab == Tab.BEZIER3
                                                            ? new int[] {S.b3W, S.b3H, S.b3D}
                                                            : new int[] {S.sW, S.sH, S.sD})
                                                    [a];
                            write(f, S.snap ? Stepper.next(v, 0.5, dir, 0, max) : Stepper.step(v, dir, 0, max), false);
                        },
                        CurveScreen::always);
                wheelNeedsFocus(f);
            }
            if (grid) continue;
            Button x = Button.builder(Component.literal("×"), _ -> {
                        if (pts.size() > 2 && idx < pts.size()) {
                            pts.remove(idx);
                            dirty = true;
                            rebuildWidgets();
                        }
                    })
                    .bounds(M + panelW - 17, y, 17, 16)
                    .build();
            x.active = n > 2;
            x.setTooltip(Tooltip.create(Component.literal(
                    n > 2
                            ? tr("curvegen.screen.remove_point_s", k + 1)
                            : tr("curvegen.screen.curve_minimum_points_tooltip"))));
            addRenderableWidget(x);
        }
    }

    record Solved3(
            Solver3.Result result,
            Mesh3 mesh,
            int blocks,
            Message error,
            Solve3Painter painter,
            boolean fullConnects) {}

    static final Orient UNTURNED = new Orient(Orient.EAST, Orient.UP, Orient.SOUTH);
    private final Repaint3 repaint3 = new Repaint3();

    private final Preview3 preview3 = new Preview3();
    private Solved3 solved3;
    private Future<Solved3> job3;
    private AtomicBoolean cancel3;
    private long droppingSince;
    private static final long DROP_FOR = 400;
    private final PreviewFit fit3 = new PreviewFit();
    private boolean relist, orbiting;
    private Shape3 live3;
    private ShapeSettings liveFor;
    private double[] grab;

    private Shape3 live3() {
        if (liveFor == null || !S.same(liveFor)) {
            liveFor = S.copy();
            live3 = Shape3.of(liveFor);
            preview3.wires(
                    live3.error() == null ? outlineOnly(live3.wireframe(), live3.pad()) : List.of(), live3.pad());
        }
        return live3;
    }

    private List<double[]> outlineOnly(List<double[]> wires, int pad) {
        List<double[]> pts = S.gen == Gen.BEZIER3 ? S.pts3 : S.gen == Gen.SURFACE ? S.sPts : null;
        if (pts == null) return wires;
        List<double[]> out = new ArrayList<>();
        for (double[] line : wires) {
            boolean control = true;
            for (int q = 0; q + 2 < line.length && control; q += 3) {
                boolean found = false;
                for (double[] c : pts)
                    if (Math.abs(c[0] + pad - line[q]) < 1e-9
                            && Math.abs(c[1] + pad - line[q + 1]) < 1e-9
                            && Math.abs(c[2] + pad - line[q + 2]) < 1e-9) {
                        found = true;
                        break;
                    }
                control = found;
            }
            if (!control) out.add(line);
        }
        return out;
    }

    private void poll3() {
        if (relist) {
            relist = false;
            rebuildWidgets();
        }
        Shape3 shape = live3();
        syncBinds();
        if (job3 != null && job3.isDone()) {
            Solved3 r = null;
            try {
                r = job3.get();
            } catch (Exception e) {
                flash(tr("curvegen.screen.couldn_t_build_this_shape_s", e.getMessage()));
            }
            if (r == null && cancel3.get()) dirty = true;
            job3 = null;
            if (r != null) {
                solved3 = r;
                droppingSince = 0;
                preview3.mesh(r.mesh, r.result == null ? 0 : r.result.shape().pad());
            }
        }
        if (dirty) {
            long now = System.currentTimeMillis();
            if (job3 == null) {
                dirty = false;
                ShapeSettings copy = S.copy();
                AtomicBoolean cancelled = cancel3 = new AtomicBoolean();
                job3 = EXEC.submit(() -> solve3(copy, cancelled::get));
            } else if (!cancel3.get()) {
                if (droppingSince == 0) droppingSince = now;
                if (now - droppingSince < DROP_FOR) cancel3.set(true);
            }
        }
        if (solved3 != null && solved3.error == null && job3 == null && S.fullConnects != solved3.fullConnects)
            dirty = true;
        if (repaint3.poll(solved3 == null ? null : solved3.painter, solved3 != null && solved3.fullConnects, S))
            countRows = null;
        Repaint3.View view = painted3();
        if (solved3 != null && solved3.result != null)
            preview3.mesh(
                    view != null && view.mesh() != null ? view.mesh() : solved3.mesh,
                    solved3.result.shape().pad());
        if (view != null && colors == PreviewTexture.Colors.BLOCKS) preview3.palette(view, CushionOptions.color(S));
        else preview3.palette(colors, BlockChoices.CHOICE, S.topColours, CushionOptions.color(S));
        preview3.showWires(showCurve);
        int pad = shape.pad();
        int[] size = {shape.nx() - 2 * pad, shape.ny() - 2 * pad, shape.nz() - 2 * pad},
                room = {cx1() - cx0(), py1() - cy0()};
        if (fit3.refit(size, room, shape.error() == null))
            preview3.fit(shape.nx(), shape.ny(), shape.nz(), pad, cx0(), cy0() + 12, cx1(), py1());
        Solver3.Result r = solved3 == null || job3 != null || dirty ? null : solved3.result;
        if (dragPoint < 0
                && r != null
                && r.nx() == shape.nx()
                && r.ny() == shape.ny()
                && r.nz() == shape.nz()
                && fit3.zoom(r)) {
            preview3.fit(shape.nx(), shape.ny(), shape.nz(), pad, cx0(), cy0() + 12, cx1(), py1());
            preview3.tighten(r.grid(), r.nx(), r.ny(), r.nz(), Pieces3.AIR, points3(), cx0(), cy0() + 12, cx1(), py1());
        }
    }

    private Repaint3.View painted3() {
        return solved3 == null ? null : repaint3.current(solved3.painter, S.paint);
    }

    static Solved3 solve3(ShapeSettings copy, BooleanSupplier cancelled) {
        Shape3 shape = Shape3.of(copy);
        if (shape.error() != null) return new Solved3(null, null, 0, shape.error(), null, copy.fullConnects);
        Solver3.Result r = Solver3.solve(shape, copy, cancelled);
        if (r == null) return null;
        int blocks = 0;
        for (int p = 1; p < Pieces3.COUNT; p++) blocks += r.counts()[p];
        return new Solved3(r, new Mesh3(r), blocks, null, new Solve3Painter(r, shape, UNTURNED), copy.fullConnects);
    }

    private List<double[]> points3() {
        return tab == Tab.BEZIER3 ? S.pts3 : tab == Tab.SURFACE ? S.sPts : null;
    }

    private int handle(int argb, int k) {
        return dragPoint >= 0 && k != dragPoint ? HandleMath.dimmed(argb) : argb;
    }

    private static final int NET = 0xE08FB8FF;

    private void drawHandles3(GuiGraphicsExtractor ctx, int mx, int my) {
        List<double[]> pts = points3();
        boolean grid = tab == Tab.SURFACE, inside = mx >= cx0() && mx < cx1() && my >= cy0() + 12 && my < py1();
        int hover = dragPoint >= 0
                ? dragPoint
                : inside && !orbiting && !panning ? preview3.cam.pick(pts, mx, my, grid ? 5 : 6) : -1;
        double[][] at = new double[pts.size()][];
        for (int k = 0; k < pts.size(); k++) at[k] = preview3.cam.project(pts.get(k)[0], pts.get(k)[1], pts.get(k)[2]);
        if (grid) {
            for (int k = 0; k < pts.size(); k++) {
                if ((k + 1) % S.sCols != 0)
                    dashedLine(
                            ctx, (float) at[k][0], (float) at[k][1], (float) at[k + 1][0], (float) at[k + 1][1], NET);
                if (k + S.sCols < pts.size())
                    dashedLine(
                            ctx,
                            (float) at[k][0],
                            (float) at[k][1],
                            (float) at[k + S.sCols][0],
                            (float) at[k + S.sCols][1],
                            NET);
            }
        } else {
            for (int k = 0; k + 1 < pts.size(); k++)
                dashedLine(ctx, (float) at[k][0], (float) at[k][1], (float) at[k + 1][0], (float) at[k + 1][1], NET);
        }
        for (int k = 0; k < pts.size(); k++) {
            double[] s = at[k];
            int x = (int) Math.round(s[0]), y = (int) Math.round(s[1]), r = grid ? 3 : 5;
            ctx.fill(x - r, y - r, x + r + 1, y + r + 1, handle(0xFFFFFFFF, k));
            ctx.fill(x - r + 1, y - r + 1, x + r, y + r, handle(k == hover ? 0xFFFFB84D : 0xFF3F7BE0, k));
            if (grid) {
                int row = k / S.sCols, col = k % S.sCols;
                boolean corner = (row == 0 || row == S.sRows - 1) && (col == 0 || col == S.sCols - 1);
                if (corner || k == hover) {
                    String rc = (k / S.sCols + 1) + "," + (k % S.sCols + 1);
                    int lw = font.width(rc), lx = x + r + 2, ly = y - r - 9;
                    if (lx + lw + 1 > cx1()) lx = x - r - 2 - lw;
                    if (ly - 1 < cy0() + 12) ly = y + r + 2;
                    ctx.fill(lx - 1, ly - 1, lx + lw + 1, ly + 8, handle(0xA0000000, k));
                    ctx.text(font, rc, lx, ly, handle(0xFFDDE3EA, k), false);
                }
                continue;
            }
            String n = String.valueOf(k + 1);
            ctx.text(font, n, x - font.width(n) / 2 + 1, y - 3, handle(0xFFFFFFFF, k), false);
        }
        if (grid && hover >= 0 && dragPoint < 0)
            ctx.setTooltipForNextFrame(
                    font,
                    Component.translatable("curvegen.screen.row_s_column_s", hover / S.sCols + 1, hover % S.sCols + 1),
                    mx,
                    my);
    }

    private boolean clicked3(double mx, double my, int button, boolean doubled) {
        setFocused(null);
        List<double[]> pts = points3();
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            int k = pts == null ? -1 : preview3.cam.pick(pts, mx, my, tab == Tab.SURFACE ? 5 : 6);
            if (k >= 0) {
                double[] p = pts.get(k), s = preview3.cam.project(p[0], p[1], p[2]);
                dragPoint = k;
                fit3.moved();
                grab = new double[] {s[0] - mx, s[1] - my, s[2]};
                if (k < pointScroll || k >= pointScroll + listVisible) {
                    pointScroll = Math.max(0, k - listVisible / 2);
                    relist = true;
                }
            } else if (doubled) fit3.request();
            else orbiting = true;
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_RIGHT || button == InputConstants.MOUSE_BUTTON_MIDDLE) {
            panning = true;
            return true;
        }
        return false;
    }

    private boolean dragged3(double mx, double my, double dx, double dy) {
        List<double[]> pts = points3();
        if (dragPoint >= 0) {
            if (pts == null || dragPoint >= pts.size()) return true;
            double[] p = preview3.cam.unproject(mx + grab[0], my + grab[1], grab[2]);
            int[] box = tab == Tab.BEZIER3 ? new int[] {S.b3W, S.b3H, S.b3D} : new int[] {S.sW, S.sH, S.sD};
            for (int a = 0; a < 3; a++) {
                if (S.snap) p[a] = Math.round(p[a] * 2) / 2.0;
                p[a] = Math.max(0, Math.min(box[a], p[a]));
            }
            pts.set(dragPoint, p);
            dirty = true;
            return true;
        }
        if (orbiting) {
            preview3.cam.orbit(dx, dy);
            fit3.moved();
            return true;
        }
        if (panning) {
            preview3.cam.pan(dx, dy);
            fit3.moved();
            return true;
        }
        return false;
    }

    private void export3() {
        if (solved3 == null || job3 != null || dirty || solved3.error == null && repaint3.pending(solved3.painter, S)) {
            flash(tr("curvegen.screen.still_working_on_the_shape_try_again_in_a"));
            return;
        }
        if (solved3.error != null) {
            flash(tr("curvegen.screen.fix_the_shape_first_s", Lang.text(solved3.error)));
            return;
        }
        Repaint3.View view = repaint3.fresh(solved3.painter, S);
        Solver3.Result r = view == null ? solved3.result : view.done().result();
        Painted painted = view == null ? null : view.done().painted();
        PaintBlocks.States3 states = new PaintBlocks.States3(
                painted == null ? null : PaintBlocks.resolve(painted, PaintBlocks.viewer3(view.done())));
        List<EditShape.Placed> blocks = new ArrayList<>(solved3.blocks);
        for (int y = 0, c = 0, k = 0; y < r.ny(); y++)
            for (int z = 0; z < r.nz(); z++)
                for (int x = 0; x < r.nx(); x++, c++)
                    if (r.grid()[c] != Pieces3.AIR)
                        blocks.add(new EditShape.Placed(
                                x, y, z, states.get(r.grid()[c], painted == null ? -1 : painted.at(k++))));
        if (blocks.isEmpty()) {
            flash(tr("curvegen.screen.empty_export"));
            return;
        }
        try {
            String author = minecraft.player != null
                    ? minecraft.player.getName().getString()
                    : tr("key.category.curvegen.main");
            Path file = LitematicExporter.export(
                    blocks,
                    PaintBlocks.cushions3D(r, painted, states, CushionOptions.color(S)),
                    LitematicExporter.defaultName(S.gen.name().toLowerCase(java.util.Locale.ROOT)),
                    author);
            flash(tr(
                    "curvegen.screen.exported_to_schematics_s",
                    file.getFileName().toString()));
            Placement.say(Component.translatable(
                    "curvegen.screen.exported_to_schematics_s",
                    file.getFileName().toString()));
        } catch (Exception e) {
            flash(tr("curvegen.screen.export_failed_s", e.getMessage()));
        }
    }

    private static final class OutlineIcon extends AbstractButton {
        private boolean on;
        private final Consumer<Boolean> set;

        OutlineIcon(int x, int y, int w, int h, boolean on, Consumer<Boolean> set) {
            super(x, y, w, h, name(on));
            this.on = on;
            this.set = set;
            tip();
        }

        private void tip() {
            setTooltip(Tooltip.create(
                    CommonComponents.joinLines(name(on), Component.translatable("curvegen.screen.outline_tip"))));
        }

        void flip() {
            on = !on;
            setMessage(name(on));
            tip();
            set.accept(on);
        }

        private static Component name(boolean on) {
            return CommonComponents.optionNameValue(
                    Component.translatable("curvegen.screen.curve"), Lang.optionStatus(on));
        }

        @Override
        public void onPress(InputWithModifiers input) {
            flip();
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double sx, double sy) {
            if (sy == 0) return false;
            flip();
            return true;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor ctx) {
            extractDefaultSprite(ctx);
            int c = !active ? 0xFF6A7079 : on ? PreviewTexture.CURVE : 0xFF8A919B,
                    cx = getX() + width / 2,
                    cy = getY() + height / 2;
            for (int a = 0; a < 48; a++) {
                double t = a * Math.PI / 24;
                int x = cx + (int) Math.round(Math.cos(t) * 6.5 - 0.5),
                        y = cy + (int) Math.round(Math.sin(t) * 4 - 0.5);
                ctx.fill(x, y, x + 1, y + 1, c);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput builder) {
            defaultButtonNarrationText(builder);
        }
    }

    private static final class PaintIcon extends AbstractButton {
        private static final String[] PALETTE = {
            "...#####...",
            ".#########.",
            "#1##2######",
            "###########",
            "#3####..###",
            "#####...##.",
            ".######....",
            "..####.....",
        };
        private final Runnable action;

        PaintIcon(int x, int y, int w, int h, Component name, Runnable action) {
            super(x, y, w, h, name);
            this.action = action;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            action.run();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor ctx) {
            extractDefaultSprite(ctx);
            int rows = PALETTE.length,
                    cols = PALETTE[0].length(),
                    x0 = getX() + (width - cols) / 2,
                    y0 = getY() + (height - rows) / 2;
            for (int r = 0; r < rows; r++)
                for (int k = 0; k < cols; k++) {
                    int c = switch (PALETTE[r].charAt(k)) {
                        case '#' -> 0xFFC8A36A;
                        case '1' -> 0xFFE05050;
                        case '2' -> 0xFF5CC860;
                        case '3' -> 0xFF5A8CE8;
                        default -> 0;
                    };
                    if (c == 0) continue;
                    ctx.fill(x0 + k + 1, y0 + r + 1, x0 + k + 2, y0 + r + 2, 0xFF3F3F3F);
                    ctx.fill(x0 + k, y0 + r, x0 + k + 1, y0 + r + 1, active ? c : 0xFFA0A0A0);
                }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput builder) {
            defaultButtonNarrationText(builder);
        }
    }

    private static final class CogButton extends AbstractButton {
        private static final String[] COG = {
            "....###....",
            ".##.###.##.",
            ".#########.",
            "..#######..",
            "####...####",
            "####...####",
            "####...####",
            "..#######..",
            ".#########.",
            ".##.###.##.",
            "....###....",
        };
        private final Runnable action;

        CogButton(int x, int y, int w, int h, Runnable action) {
            super(x, y, w, h, Component.translatable("curvegen.screen.settings"));
            this.action = action;
            setTooltip(Tooltip.create(Component.translatable("curvegen.screen.settings")));
        }

        @Override
        public void onPress(InputWithModifiers input) {
            action.run();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor ctx) {
            extractDefaultSprite(ctx);
            int n = COG.length, x0 = getX() + (width - n) / 2, y0 = getY() + (height - n) / 2;
            for (int pass = 0; pass < 2; pass++) {
                int c = pass == 0 ? 0xFF3F3F3F : active ? 0xFFFFFFFF : 0xFFA0A0A0, o = 1 - pass;
                for (int r = 0; r < n; r++)
                    for (int k = 0; k < n; k++)
                        if (COG[r].charAt(k) == '#')
                            ctx.fill(x0 + k + o, y0 + r + o, x0 + k + o + 1, y0 + r + o + 1, c);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput builder) {
            defaultButtonNarrationText(builder);
        }
    }

    private static final class TabButton extends AbstractButton {
        private final boolean selected, familyOn;
        private final Runnable action;
        boolean shape;

        TabButton(int x, int y, int w, int h, Component name, boolean selected, Runnable action) {
            this(x, y, w, h, name, selected, false, action);
        }

        TabButton(int x, int y, int w, int h, Component name, boolean selected, boolean familyOn, Runnable action) {
            super(x, y, w, h, name);
            this.selected = selected;
            this.familyOn = familyOn;
            this.action = action;
            if (selected) setOverrideRenderHighlightedSprite(() -> false);
        }

        @Override
        public void onPress(InputWithModifiers input) {
            if (!selected) action.run();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor ctx) {
            extractDefaultSprite(ctx);
            int x = getX(), y = getY();
            if (selected) {
                ctx.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0x503F7BE0);
                ctx.fill(x + 1, y + height - 3, x + width - 1, y + height - 1, ACCENT);
                if (isFocused() && !Minecraft.getInstance().getLastInputType().isMouse())
                    ctx.outline(x, y, width, height, 0xFFFFFFFF);
            } else if (shape) {
                ctx.fill(x + 1, y + height - 2, x + width - 1, y + height - 1, ACCENT);
            } else if (active && familyOn) {
                ctx.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0x5530A050);
            }
            extractDefaultLabel(ctx.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE));
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput builder) {
            if (selected)
                builder.add(
                        net.minecraft.client.gui.narration.NarratedElementType.TITLE,
                        Component.translatable("curvegen.screen.selected_tab", getMessage()));
            else defaultButtonNarrationText(builder);
        }
    }

    private void setFloor(boolean flat) {
        S.floor = flat;
        dirty = true;
        textureDirty = true;
        autoFit = true;
        rebuildWidgets();
    }

    private static int clampInt(String v, int lo, int hi, int d) {
        try {
            return Math.max(lo, Math.min(hi, Integer.parseInt(v.trim())));
        } catch (NumberFormatException _) {
            return d;
        }
    }

    private static double clampNum(String v, double lo, double hi, double d) {
        double x = parseNumber(v);
        return x > 0 ? Math.max(lo, Math.min(hi, x)) : d;
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    private void poll() {
        exportHologram();
        if (mode3d) {
            poll3();
            return;
        }
        if (job != null && job.isDone()) {
            try {
                result = job.get();
            } catch (Exception e) {
                flash(tr("curvegen.screen.couldn_t_build_this_shape_s", e.getMessage()));
            }
            job = null;
            resultConnects = jobConnects;
            if (result != null) {
                if (S.gen == Gen.EQUATION && S.qLock && result.target().error == null) {
                    S.qH = result.ny();
                    if (qHField != null && !qHField.getValue().equals(String.valueOf(S.qH)))
                        qHField.setValue(String.valueOf(S.qH));
                }
                textureDirty = true;
            }
        }
        if (result != null && job == null && S.fullConnects != resultConnects) dirty = true;
        if (dirty && job == null) {
            dirty = false;
            ShapeSettings copy = S.copy();
            jobConnects = copy.fullConnects;
            job = EXEC.submit(() -> Solver.run(copy));
        }
        repaint();
        if (result != null && preview.id() == null) textureDirty = true;
        if (textureDirty && result != null) {
            textureDirty = false;
            preview.update(result, colors, showCurve, true, BlockChoices.CHOICE, painted(), CushionOptions.color(S));
            if (autoFit || result.nx() != lastNx || result.ny() != lastNy) fitView();
            lastNx = result.nx();
            lastNy = result.ny();
        }
    }

    private void repaint() {
        if (paintJob != null && paintJob.isDone()) {
            try {
                painted = paintJob.get();
            } catch (Exception e) {
                painted = null;
                flash(tr("curvegen.screen.couldn_t_build_this_shape_s", e.getMessage()));
            }
            paintedResult = paintingResult;
            paintedFor = paintingFor;
            paintedMatcher = paintingMatcher;
            paintJob = null;
            textureDirty = true;
            countRows = null;
        }
        if (paintJob != null || job != null || result == null || mode3d) return;
        if (paintedResult == result
                && paintedFor != null
                && paintedFor.same(S.paint)
                && (!S.paint.on() || paintedMatcher == Chroma.matcherVersion())) return;
        Paint paint = S.paint.copy();
        Solver.Result r = result;
        int depth = S.depth;
        boolean connects = resultConnects;
        Catalog catalog = paint.on() ? PaintBlocks.catalog(S) : null;
        paintingResult = r;
        paintingFor = paint;
        paintingMatcher = Chroma.matcherVersion();
        paintJob = EXEC.submit(() -> Painter2D.paint(r, depth, paint, connects, catalog));
    }

    private int paintedMatcher, paintingMatcher;

    Painted painted() {
        return paintedResult == result && paintedFor != null && paintedFor.same(S.paint) ? painted : null;
    }

    private boolean paintPending() {
        return S.paint.on() && !mode3d && painted() == null;
    }

    private void fitView() {
        if (result == null) return;
        float cw = cx1() - cx0() - 24, ch = py1() - cy0() - 12 - 16, fit = Math.min(cw / result.nx(), ch / result.ny());
        if (fit < 0.5f) fit = Math.min((cw + 16) / result.nx(), (ch + 6) / result.ny());
        zoom = Math.max(MIN_ZOOM, Math.min(64f, fit));
        panX = cx0() + (cx1() - cx0() - result.nx() * zoom) / 2f;
        panY = cy0() + 12 + (py1() - cy0() - 12 - result.ny() * zoom) / 2f;
        autoFit = false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        int mouseX = ctx.mouseX(), mouseY = ctx.mouseY();
        poll();
        ctx.fill(0, 0, width, cy0() - 2, BAND);
        ctx.fill(0, cy1() + 2, width, height, BAND);
        ctx.fill(M - 4, cy0(), M + panelW + 4, cy1(), CARD);
        ctx.fill(cx0(), py1(), cx1(), cy1(), CARD);
        ctx.outline(M - 5, cy0() - 1, panelW + 10, cy1() - cy0() + 2, CARD_EDGE);
        ctx.fill(dividerX, 9, dividerX + 1, 23, 0x80FFFFFF);
        ctx.fill(dividerX2, 9, dividerX2 + 1, 23, 0x80FFFFFF);
        super.extractRenderState(ctx);
        for (Label l : labels) ctx.text(font, l.text, l.x, l.y, l.on.getAsBoolean() ? 0xFFC8CED6 : 0xFF828A94);
        for (Icon ic : icons) ctx.item(ic.stack, ic.x, ic.y);
        if (showHint) ctx.textWithWordWrap(font, Component.literal(hint), M, hintY, panelW, 0xFFAEB7C2, false);
        if (listCount > listVisible) {
            int h = listVisible * POINT_ROW - 2, bar = Math.max(6, h * listVisible / listCount);
            int by = listTop + (h - bar) * pointScroll / Math.max(1, listCount - listVisible);
            ctx.fill(M + panelW + 1, listTop, M + panelW + 4, listTop + h, 0x40FFFFFF);
            ctx.fill(M + panelW + 1, by, M + panelW + 4, by + bar, 0xC0FFFFFF);
        }

        if (tab == Tab.COUNT) drawCount(ctx, mouseX, mouseY);

        int x0 = cx0(), y0 = cy0(), x1 = cx1(), y1 = py1();
        ctx.fill(x0, y0, x1, y1, CARD);
        ctx.enableScissor(x0, y0, x1, y1);
        if (mode3d) {
            preview3.draw(ctx, x0, y0, x1, y1);
            if (points3() != null) drawHandles3(ctx, mouseX, mouseY);
        } else if (result != null && preview.id() != null) {
            var m = ctx.pose();
            m.pushMatrix();
            m.translate(panX, panY);
            float s = zoom / preview.sub;
            m.scale(s, s);
            ctx.blit(
                    GuiPipeline.TEXTURED,
                    preview.id(),
                    0,
                    0,
                    0f,
                    0f,
                    preview.width,
                    preview.height,
                    preview.width,
                    preview.height);
            m.popMatrix();
            drawHover(ctx, mouseX, mouseY);
            if (S.gen == Gen.BEZIER && tab == Tab.BEZIER) drawHandles(ctx);
        }
        ctx.disableScissor();
        ctx.outline(x0 - 1, y0 - 1, x1 - x0 + 2, cy1() - y0 + 2, CARD_EDGE);
        ctx.fill(x0, y1, x1, y1 + 1, CARD_EDGE);

        String line, full = null;
        int color = 0xFFDDE3EA;
        if (mode3d) {
            if (solved3 == null) line = tr("curvegen.screen.working");
            else if (solved3.error != null) {
                line = Lang.text(solved3.error);
                color = 0xFFFF8098;
            } else {
                Solver3.Result r = solved3.result;
                double pct = r.volume() > 0 ? r.err() / r.volume() * 100 : 0;
                boolean busy = job3 != null || dirty;
                Repaint3.View view = painted3();
                long blocks = solved3.blocks
                        - (view == null ? 0 : view.done().painted().open());
                int[] e = extent(view == null ? r : view.done().result());
                full = tr(
                        "curvegen.screen.status_3d",
                        blocks,
                        e[0],
                        e[1],
                        e[2],
                        String.format(java.util.Locale.ROOT, "%.1f", r.err()),
                        String.format(java.util.Locale.ROOT, "%.1f", pct));
                line = tr(
                        "curvegen.screen.status_3d_short",
                        blocks,
                        e[0],
                        e[1],
                        e[2],
                        String.format(java.util.Locale.ROOT, "%.1f", pct));
                if (tw(busy ? tr("curvegen.screen.status_updating", line) : line) > x1 - x0 - 6)
                    line = tr(
                            "curvegen.screen.status_3d_compact",
                            blocks,
                            String.format(java.util.Locale.ROOT, "%.1f", pct));
                if (busy) line = tr("curvegen.screen.status_updating", line);
            }
        } else if (result == null) line = tr("curvegen.screen.working");
        else if (result.target().error != null) {
            line = Lang.text(result.target().error);
            color = 0xFFFF8098;
        } else {
            int total = 0;
            for (int p = 1; p < Pieces.COUNT; p++) total += result.counts()[p];
            total -= openPieces();
            double pct = result.area() > 0 ? result.err() / result.area() * 100 : 0;
            Painted shown = painted();
            int[] e = extent(shown != null && shown.settled() != null ? shown.settled() : result);
            full = tr(
                    "curvegen.screen.status_2d",
                    total,
                    e[0],
                    e[1],
                    String.format(java.util.Locale.ROOT, "%.2f", result.err()),
                    String.format(java.util.Locale.ROOT, "%.1f", pct));
            line = tr(
                    "curvegen.screen.status_2d_short",
                    total,
                    e[0],
                    e[1],
                    String.format(java.util.Locale.ROOT, "%.1f", pct));
            if (tw(decorate2(line)) > x1 - x0 - 6)
                line = tr(
                        "curvegen.screen.status_2d_compact", total, String.format(java.util.Locale.ROOT, "%.1f", pct));
            if (result.floor() && tw(tr("curvegen.screen.status_above", line)) <= x1 - x0 - 6)
                line = tr("curvegen.screen.status_above", line);
            if (job != null) line = tr("curvegen.screen.status_updating", line);
        }
        if (status != null && System.currentTimeMillis() < statusUntil) {
            line = status;
            full = null;
            color = 0xFFFFE08A;
        }
        ctx.fill(x0, y0, x1, y0 + 12, 0xB0000000);
        String visible = TwoLines.clip(font, line, x1 - x0 - 6);
        ctx.text(font, visible, x0 + 3, y0 + 2, color, false);
        if (mouseX >= x0 && mouseX < x1 && mouseY >= y0 && mouseY < y0 + 12) {
            if (full == null && visible.equals(line) && (hint == null || showHint)) return;
            String tip = full == null
                    ? line
                    : full + '\n' + tr(mode3d ? "curvegen.screen.status_3d_tip" : "curvegen.screen.status_2d_tip");
            if (hint != null && !showHint) tip += '\n' + hint;
            ctx.setTooltipForNextFrame(font.split(Component.literal(tip), 240), mouseX, mouseY);
        }
    }

    private String decorate2(String line) {
        if (result.floor()) line = tr("curvegen.screen.status_above", line);
        return job != null ? tr("curvegen.screen.status_updating", line) : line;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx) {
        super.extractBackground(ctx);
        ctx.fill(0, 0, width, height, 0x80101317);
    }

    private int[] cellAt(double mx, double my) {
        if (result == null || mx < cx0() || mx >= cx1() || my < cy0() + 12 || my >= py1()) return null;
        int i = (int) Math.floor((mx - panX) / zoom), jr = (int) Math.floor((my - panY) / zoom);
        if (i < 0 || jr < 0 || i >= result.nx() || jr >= result.ny()) return null;
        return new int[] {i, result.ny() - 1 - jr};
    }

    private void drawHover(GuiGraphicsExtractor ctx, int mx, int my) {
        int[] c = cellAt(mx, my);
        if (c == null) return;
        int sx = Math.round(panX + c[0] * zoom),
                sy = Math.round(panY + (result.ny() - 1 - c[1]) * zoom),
                sz = Math.max(2, Math.round(zoom));
        ctx.outline(sx, sy, sz, sz, 0xFF6EA0FF);
        int p = result.at(c[0], c[1]);
        String txt = p == Pieces.EMPTY
                ? tr("curvegen.screen.hover_empty", c[0] + 1, c[1] + 1, tr(Pieces.NAME[p]))
                : tr(
                        "curvegen.screen.hover_block",
                        c[0] + 1,
                        c[1] + 1,
                        tr(Pieces.NAME[p]),
                        BlockChoices.blockFor(p).getName().getString());
        if (result.target().hasMath) {
            var t = result.target();
            txt = tr(
                    "curvegen.screen.hover_math",
                    txt,
                    String.format(java.util.Locale.ROOT, "%.2f", t.mx0 + (c[0] + .5) * t.msx),
                    String.format(java.util.Locale.ROOT, "%.2f", t.my0 + (c[1] + .5) * t.msy));
        }
        int y = py1() - 12;
        ctx.fill(cx0(), y, cx1(), py1(), 0xB0000000);
        ctx.text(font, font.plainSubstrByWidth(txt, cx1() - cx0() - 6), cx0() + 3, y + 2, 0xFFDDE3EA, false);
    }

    private float[] handleScreen(int k) {
        double[] p = S.pts.get(k);
        return new float[] {panX + (float) p[0] * zoom, panY + (float) (result.ny() - p[1]) * zoom};
    }

    private void drawHandles(GuiGraphicsExtractor ctx) {
        float[] prev = null;
        for (int k = 0; k < S.pts.size(); k++) {
            float[] h = handleScreen(k);
            if (prev != null) dashedLine(ctx, prev[0], prev[1], h[0], h[1]);
            prev = h;
        }
        for (int k = 0; k < S.pts.size(); k++) {
            float[] h = handleScreen(k);
            int x = Math.round(h[0]), y = Math.round(h[1]);
            ctx.fill(x - 5, y - 5, x + 6, y + 6, handle(0xFFFFFFFF, k));
            ctx.fill(x - 4, y - 4, x + 5, y + 5, handle(k == dragPoint ? 0xFFFFB84D : 0xFF3F7BE0, k));
            String n = String.valueOf(k + 1);
            ctx.text(font, n, x - font.width(n) / 2 + 1, y - 3, handle(0xFFFFFFFF, k), false);
        }
    }

    private void dashedLine(GuiGraphicsExtractor ctx, float x1, float y1, float x2, float y2) {
        dashedLine(ctx, x1, y1, x2, y2, 0xAA6EA0FF);
    }

    private void dashedLine(GuiGraphicsExtractor ctx, float x1, float y1, float x2, float y2, int argb) {
        double dx = x2 - x1, dy = y2 - y1, len = Math.hypot(dx, dy);
        if (!Double.isFinite(len)) return;
        double[] t = {0, 1};
        if (!clip(-dx, x1 - cx0(), t)
                || !clip(dx, cx1() - 1 - x1, t)
                || !clip(-dy, y1 - (cy0() + 12), t)
                || !clip(dy, py1() - 1 - y1, t)) return;
        double start = t[0] * len, clipped = (t[1] - t[0]) * len, off = (3 - start % 3) % 3;
        double ux = len == 0 ? 0 : dx / len, uy = len == 0 ? 0 : dy / len, sx = x1 + dx * t[0], sy = y1 + dy * t[0];
        int phase = (int) (Math.ceil(start / 3) % 4);
        for (int i = 0; ; i++) {
            double d = off + i * 3;
            if (d > clipped || i > 4096) break;
            if (((phase + i) / 2) % 2 == 1) continue;
            int x = (int) Math.round(sx + ux * d), y = (int) Math.round(sy + uy * d);
            ctx.fill(x, y, x + 1, y + 1, argb);
        }
    }

    private static boolean clip(double p, double q, double[] t) {
        if (p == 0) return q >= 0;
        double r = q / p;
        if (p < 0) {
            if (r > t[1]) return false;
            t[0] = Math.max(t[0], r);
        } else {
            if (r < t[0]) return false;
            t[1] = Math.min(t[1], r);
        }
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        double mx = event.x(), my = event.y();
        int button = event.button();
        if (super.mouseClicked(event, doubled)) return true;
        boolean inCanvas = mx >= cx0() && mx < cx1() && my >= cy0() && my < py1();
        if (mode3d) return inCanvas && clicked3(mx, my, button, doubled);
        if (!inCanvas || result == null) return false;
        setFocused(null);
        if (button == InputConstants.MOUSE_BUTTON_LEFT && S.gen == Gen.BEZIER && tab == Tab.BEZIER) {
            for (int k = S.pts.size() - 1; k >= 0; k--) {
                float[] h = handleScreen(k);
                if (Math.abs(mx - h[0]) <= 6 && Math.abs(my - h[1]) <= 6) {
                    dragPoint = k;
                    return true;
                }
            }
        }
        if (button == InputConstants.MOUSE_BUTTON_RIGHT
                || button == InputConstants.MOUSE_BUTTON_MIDDLE
                || button == InputConstants.MOUSE_BUTTON_LEFT) {
            panning = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        double mx = event.x(), my = event.y();
        if (mode3d) return dragged3(mx, my, dx, dy) || super.mouseDragged(event, dx, dy);
        if (dragPoint >= 0 && result != null) {
            double bx = (mx - panX) / zoom, by = result.ny() - (my - panY) / zoom;
            bx = Math.max(0, Math.min(result.nx(), bx));
            by = Math.max(0, Math.min(result.ny(), by));
            if (S.snap) {
                bx = Math.round(bx * 2) / 2.0;
                by = Math.round(by * 2) / 2.0;
            }
            S.pts.set(dragPoint, new double[] {bx, by});
            dirty = true;
            syncPointFields();
            return true;
        }
        if (panning) {
            panX += (float) dx;
            panY += (float) dy;
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragPoint = -1;
        panning = false;
        orbiting = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (wheelTurned(mx, my, v)) return true;
        if (tab == Tab.COUNT && mx < M + panelW + 4 && my >= top()) {
            countScroll = Math.max(
                    0,
                    Math.min(
                            Math.max(0, countContentH - (countBottom() - top())),
                            countScroll - (int) Math.round(v * 24)));
            return true;
        }
        if (listCount > listVisible && mx < M + panelW && my >= listTop) {
            pointScroll = Math.max(0, Math.min(listCount - listVisible, pointScroll - (int) Math.signum(v)));
            rebuildWidgets();
            return true;
        }
        if (mode3d) {
            if (mx < cx0() || mx >= cx1() || my < cy0() || my >= py1()) return super.mouseScrolled(mx, my, h, v);
            preview3.cam.zoom(mx, my, Math.pow(1.15, v));
            fit3.moved();
            return true;
        }
        if (mx >= cx0() && mx < cx1() && my >= cy0() && my < py1() && result != null) {
            float old = zoom;
            zoom = Math.max(MIN_ZOOM, Math.min(96f, zoom * (float) Math.pow(1.15, v)));
            panX = (float) (mx - (mx - panX) * zoom / old);
            panY = (float) (my - (my - panY) * zoom / old);
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }

    private boolean ready() {
        if (result == null || job != null || dirty || paintPending()) {
            flash(tr("curvegen.screen.still_working_on_the_shape_try_again_in_a"));
            return false;
        }
        if (result.target().error != null) {
            flash(tr("curvegen.screen.fix_the_equation_first"));
            return false;
        }
        return true;
    }

    @Override
    public void onClose() {
        super.onClose();
        if (returnToAxiom != null) returnToAxiom.run();
    }

    private void place() {
        if (returnToAxiom != null || Editor.isActive()) {
            onClose();
            return;
        }
        if (S.is3d()) {
            if (!Placement.canPlace(minecraft))
                Placement.say(Component.translatable("curvegen.screen.you_ll_need_operator_permissions_to_place_this"));
            onClose();
            Editor.start();
            return;
        }
        if (!ready()) return;
        if (Layout.of(result).isEmpty()) {
            flash(tr("curvegen.screen.empty_placement"));
            return;
        }
        if (!Placement.canPlace(minecraft))
            Placement.say(Component.translatable("curvegen.screen.you_ll_need_operator_permissions_to_place_this"));
        onClose();
        Editor.start();
    }

    private boolean exporting;

    private void exportHologram() {
        if (!exporting) return;
        if (!Editor.isActive()) {
            exporting = false;
            return;
        }
        if (Editor.catchingUp()) {
            flash(tr("curvegen.screen.exporting_as_soon_as_the_shape_in_the_world"));
            return;
        }
        exporting = false;
        String message = Editor.export();
        flash(message);
        Placement.say(Component.literal(message));
    }

    private void export() {
        if (Editor.isActive()) {
            exporting = true;
            exportHologram();
            return;
        }
        if (S.is3d()) {
            export3();
            return;
        }
        if (!ready()) return;
        Layout layout = Layout.of(result);
        if (layout.isEmpty()) {
            flash(tr("curvegen.screen.empty_export"));
            return;
        }
        String kind = switch (S.gen) {
            case ELLIPSE -> "ellipse";
            case EQUATION -> "equation";
            case BEZIER -> "bezier";
            default -> "shape";
        };
        try {
            String author = minecraft.player != null
                    ? minecraft.player.getName().getString()
                    : tr("key.category.curvegen.main");
            Path file = LitematicExporter.export(
                    result,
                    S.depth,
                    painted(),
                    CushionOptions.color(S),
                    LitematicExporter.defaultName(kind) + (S.floor ? "_floor" : ""),
                    author);
            flash(tr(
                    "curvegen.screen.exported_to_schematics_s",
                    file.getFileName().toString()));
            Placement.say(Component.translatable(
                    "curvegen.screen.exported_to_schematics_s",
                    file.getFileName().toString()));
        } catch (Exception e) {
            flash(tr("curvegen.screen.export_failed_s", e.getMessage()));
        }
    }

    private void flash(String msg) {
        status = msg;
        statusUntil = System.currentTimeMillis() + 4000;
    }

    @Override
    public void removed() {
        preview.close();
        preview3.close();
        if (cancel3 != null) cancel3.set(true);
        super.removed();
    }
}
