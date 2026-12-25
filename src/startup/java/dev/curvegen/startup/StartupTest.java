package dev.curvegen.startup;

import com.mojang.blaze3d.platform.InputConstants;
import dev.curvegen.PlacedCushion;
import dev.curvegen.client.ClientPlatform;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.ModSettings;
import dev.curvegen.client.Placement;
import dev.curvegen.client.PresetStore;
import dev.curvegen.client.edit.EditShape;
import dev.curvegen.client.edit.Editor;
import dev.curvegen.client.edit.Hologram;
import dev.curvegen.client.screen.CurveScreen;
import dev.curvegen.client.screen.CushionPickerScreen;
import dev.curvegen.client.screen.PaintScreen;
import dev.curvegen.client.screen.PresetsScreen;
import dev.curvegen.client.screen.RadialScreen;
import dev.curvegen.client.screen.SettingsScreen;
import dev.curvegen.core.ShapeSettings.CushionLevel;
import dev.curvegen.core.ShapeSettings.Gen;
import dev.curvegen.core.paint.Paint;
import dev.curvegen.net.PlaceCushionsPayload;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.MixinEnvironment;

public final class StartupTest {
    private static final int LIMIT = 2400;
    private static final int SETTLE = 40;
    private static final int CHECKED = 120;
    private static final int REACH = 48;

    private record Step(String waitingFor, BooleanSupplier ready, Runnable then) {}

    private final Minecraft mc = Minecraft.getInstance();
    private final Deque<Step> steps = new ArrayDeque<>();
    private final List<Path> pictures = new ArrayList<>();
    private int waited, expected;
    private EditShape.Content overlapping, apart;

    public StartupTest() {
        step("the title screen", () -> mc.gui.screen() != null && mc.gui.overlay() == null, this::createWorld);
        step(
                "the world",
                () -> mc.player != null && mc.gui.screen() == null,
                () -> MixinEnvironment.getCurrentEnvironment().audit());
        for (Gen gen : Gen.values())
            window(gen.name().toLowerCase(Locale.ROOT), CurveScreen.class, () -> {
                CurveGenClient.SETTINGS.gen = gen;
                return new CurveScreen();
            });
        window("paint", PaintScreen.class, () -> {
            CurveGenClient.SETTINGS.paint.source = Paint.Source.MIX;
            return new PaintScreen(null);
        });
        window("cushion_colours", CushionPickerScreen.class, () -> new CushionPickerScreen(null, _ -> {}));
        window("settings", SettingsScreen.class, () -> new SettingsScreen(null));
        window("radial", RadialScreen.class, () -> {
            ModSettings.radialToggle = true;
            return new RadialScreen();
        });
        step("an empty world", () -> !blocksAbove(), () -> {
            CurveGenClient.SETTINGS.gen = Gen.TORUS;
            mc.gui.setScreen(null);
            mc.player.setXRot(5);
            Editor.start();
        });
        step("the server's channel", () -> CurveGenClient.platform.canSendToServer(PlaceCushionsPayload.ID), () -> {});
        step("the hologram", () -> waited > SETTLE && Editor.notReady() == null, () -> {
            capture("hologram");
            Editor.confirm();
        });
        step("the placed blocks", () -> waited > SETTLE && blocksAbove(), () -> {
            capture("placed");
            Placement.undo();
        });
        step("the undo", () -> !blocksAbove(), () -> {});
        restoreCushion("buried", List.of(), Blocks.STONE);
        restoreCushion("dropped", List.of(Blocks.STONE, Blocks.SAND, Blocks.SAND, Blocks.SAND), Blocks.AIR);
        placeCushions("cushions", Gen.ELLIPSE, DyeColor.RED, CurveGenClient.platform);
        replaceCushions();
        placeCushions("cushion_commands", Gen.ELLIPSE, null, withoutChannels());
        placeCushions("cushions_3d", Gen.ELLIPSOID, DyeColor.LIME, CurveGenClient.platform);
        step("no command replies", () -> true, StartupTest::checkChat);
        buildCushions(CushionLevel.HAND);
        buildCushions(CushionLevel.TEMPORARY);
        showCushions(Paint.Source.OFF);
        showCushions(Paint.Source.MIX);
        step("the pictures", () -> waited > SETTLE && pictures.stream().allMatch(Files::exists), this::pass);
    }

    private void step(String waitingFor, BooleanSupplier ready, Runnable then) {
        steps.add(new Step(waitingFor, ready, then));
    }

    private void window(String name, Class<? extends Screen> type, Supplier<Screen> open) {
        step("the last picture", () -> waited > 1, () -> {
            mc.gui.setScreen(open.get());
            if (mc.gui.screen() instanceof PresetsScreen presets)
                presets.keyPressed(new KeyEvent(InputConstants.KEY_DOWN, 0, 0, false));
        });
        step("the " + name + " window", () -> waited > SETTLE && type.isInstance(mc.gui.screen()), () -> capture(name));
    }

    public void tick() {
        Step step = steps.peek();
        if (step == null) return;
        if (++waited > LIMIT)
            throw new IllegalStateException("Gave up waiting for " + step.waitingFor() + " on " + mc.gui.screen());
        if (!step.ready().getAsBoolean()) return;
        steps.remove();
        waited = 0;
        step.then().run();
    }

    private boolean blocksAbove() {
        BlockPos feet = mc.player.blockPosition();
        return BlockPos.betweenClosedStream(feet.offset(-REACH, 0, -REACH), feet.offset(REACH, REACH, REACH))
                .anyMatch(p -> !mc.level.getBlockState(p).isAir());
    }

    private void placeCushions(String name, Gen gen, DyeColor color, ClientPlatform platform) {
        CushionLevel level = CushionLevel.COMMANDS;
        step("the last cushions", () -> true, () -> {
            clear();
            CurveGenClient.SETTINGS.paint.source = Paint.Source.OFF;
            CushionBuilder.choose(CurveGenClient.SETTINGS, gen, level);
            if (color != null) CurveGenClient.SETTINGS.cushionColor = color.getSerializedName();
            expected = CushionBuilder.shape(gen, level).cushions().size();
        });
        step("a cleared world", () -> !blocksAbove() && allCushions() == 0, () -> {
            CurveGenClient.platform = platform;
            Editor.start();
        });
        step("the " + name + " hologram", () -> waited > SETTLE && Editor.notReady() == null, () -> {
            capture(name + "_hologram");
            Editor.export();
            Editor.confirm();
        });
        step("the " + name, () -> waited > CHECKED && allCushions() == expected, () -> {
            capture(name);
            if (color != null && !cushions().allMatch(c -> c.getColor() == color))
                throw new IllegalStateException("Not every cushion is " + color);
            checkExport(newestExport());
            Placement.undo();
        });
        step("their undo", () -> !blocksAbove() && allCushions() == 0, Placement::redo);
        step("their redo", () -> waited > SETTLE && allCushions() == expected, Placement::undo);
        step("their second undo", () -> !blocksAbove() && allCushions() == 0, () -> {});
    }

    private void checkExport(Path file) {
        onServer(player -> CushionBuilder.checkExport(player, file, REACH));
    }

    private static Path newestExport() {
        try (Stream<Path> files = Files.list(Path.of("schematics"))) {
            return files.max(Comparator.comparingLong(f -> f.toFile().lastModified()))
                    .orElseThrow();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void replaceCushions() {
        ClientPlatform loader = CurveGenClient.platform;
        BooleanSupplier all =
                () -> waited > SETTLE && allCushions() == overlapping.cushions().size() && standing(overlapping);
        step("the last cushions", () -> true, () -> {
            CurveGenClient.platform = loader;
            overlapping = CushionBuilder.shape(Gen.ELLIPSE, CushionLevel.COMMANDS);
            apart = CushionBuilder.shape(Gen.ELLIPSE, CushionLevel.TEMPORARY);
            clear();
        });
        step("a cleared world", () -> !blocksAbove() && allCushions() == 0, () -> place(overlapping, true));
        step("the overlapping cushions", all, () -> {
            checkExport(CushionBuilder.export(Gen.ELLIPSE, CushionLevel.COMMANDS));
            place(apart, true);
        });
        step("the cushions that replace them", () -> standing(apart), Placement::undo);
        step("the replaced cushions to return", all, this::clearCushions);
        step("a finished build", () -> allCushions() == 0, () -> place(overlapping, false));
        step("the cushions added to it", all, () -> {
            clearCushions();
            onServer(player -> CushionBuilder.bury(player.level(), buildAt(), overlapping));
        });
        step("a buried build", () -> waited > SETTLE && allCushions() == 0, () -> {
            expected = place(overlapping, false);
            if (expected == overlapping.cushions().size())
                throw new IllegalStateException("The hologram offers cushions inside solid ground");
        });
        step("the cushions that fit", () -> waited > CHECKED && allCushions() == expected, () -> {});
    }

    private BlockPos buildAt() {
        return mc.player.blockPosition().offset(-15, 2, 20);
    }

    private int place(EditShape.Content shape, boolean replace) {
        Hologram hologram = new Hologram(shape, 0);
        List<BlockPos> pos = new ArrayList<>();
        List<BlockState> states = new ArrayList<>(), old = new ArrayList<>();
        hologram.collect(mc, buildAt(), replace, false, pos, states, old);
        List<PlacedCushion> cushions = hologram.cushions(mc, buildAt(), replace, false);
        Placement.place(mc, pos, states, old, cushions, replace);
        return cushions.size();
    }

    private boolean standing(EditShape.Content shape) {
        return shape.cushions().stream()
                .map(c -> c.offset(buildAt()))
                .allMatch(c -> mc.level.getEntitiesOfClass(Cushion.class, c.box()).stream()
                        .anyMatch(there -> there.getColor() == c.color()
                                && there.position().closerThan(c.position(), 0.00001)));
    }

    private void showCushions(Paint.Source paint) {
        String name = "_cushions_" + paint.name().toLowerCase(Locale.ROOT);
        window("paint" + name, PaintScreen.class, () -> {
            CushionBuilder.choose(CurveGenClient.SETTINGS, Gen.ELLIPSOID, CushionLevel.COMMANDS);
            CurveGenClient.SETTINGS.paint.source = paint;
            return new PaintScreen(null);
        });
        window("presets" + name, PresetsScreen.class, () -> {
            PresetStore.save(Gen.ELLIPSOID, "Cushions", CurveGenClient.SETTINGS, true);
            return new PresetsScreen(null, Gen.ELLIPSOID, (_, _) -> {});
        });
    }

    private void buildCushions(CushionLevel level) {
        step("the last cushions", () -> true, () -> {
            clear();
            EditShape.Content shape = CushionBuilder.shape(Gen.ELLIPSE, level);
            expected = shape.cushions().size();
            onServer(player -> CushionBuilder.build(player, buildAt(), shape, level == CushionLevel.TEMPORARY));
        });
        step(
                "the cushions placed with " + level,
                () -> waited > CHECKED && allCushions() == expected,
                () -> capture("cushions_" + level.name().toLowerCase(Locale.ROOT)));
    }

    private ClientPlatform withoutChannels() {
        ClientPlatform loader = CurveGenClient.platform;
        return (ClientPlatform) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {ClientPlatform.class},
                (_, method, args) -> method.getName().equals("canSendToServer") ? false : method.invoke(loader, args));
    }

    private static void checkChat() {
        try (Stream<String> log = Files.lines(Path.of("logs", "latest.log"))) {
            List<String> replies = log.filter(l -> l.contains("[CHAT]")).toList();
            if (!replies.isEmpty()) throw new IllegalStateException("The chat shows " + replies);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void clear() {
        onServer(player -> CushionBuilder.clear(player.level(), player.blockPosition(), REACH));
    }

    private void clearCushions() {
        onServer(player -> CushionBuilder.clearCushions(player.level(), player.blockPosition(), REACH));
    }

    private void onServer(Consumer<ServerPlayer> task) {
        IntegratedServer server = mc.getSingleplayerServer();
        server.submit(() -> task.accept(server.getPlayerList().getPlayer(mc.player.getUUID())))
                .join();
    }

    private int allCushions() {
        return (int) cushions().count();
    }

    private Stream<Cushion> cushions() {
        return mc.level.getEntitiesOfClass(Cushion.class, new AABB(mc.player.blockPosition()).inflate(REACH)).stream();
    }

    private void restoreCushion(String name, List<Block> under, Block placed) {
        step("the last cushion", () -> true, () -> {
            for (int y = 0; y < under.size(); y++)
                command(
                        "setblock",
                        y,
                        BuiltInRegistries.BLOCK.getKey(under.get(y)).toString());
            command("summon cushion", under.size(), "{color:red}");
        });
        BooleanSupplier standing = () -> hasCushion(under.size())
                && IntStream.range(0, under.size())
                        .allMatch(y -> mc.level.getBlockState(column(y)).is(under.get(y)));
        step("the cushion to be " + name, standing, () -> {
            BlockPos base = column(0);
            Placement.place(
                    mc,
                    List.of(base),
                    List.of(placed.defaultBlockState()),
                    List.of(mc.level.getBlockState(base)),
                    List.of(),
                    true);
        });
        step("the " + name + " cushion to break", () -> !hasCushion(under.size()), Placement::undo);
        step("the " + name + " cushion to return", standing, () -> {});
    }

    private BlockPos column(int y) {
        return mc.player.blockPosition().offset(2, y, 2);
    }

    private void command(String name, int y, String what) {
        BlockPos at = column(y);
        String line = name + " " + at.getX() + " " + at.getY() + " " + at.getZ() + " " + what;
        MinecraftServer server = mc.getSingleplayerServer();
        onServer(_ -> server.getCommands()
                .performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), line));
    }

    private boolean hasCushion(int y) {
        return mc.level.getEntitiesOfClass(Cushion.class, new AABB(column(y))).stream()
                .anyMatch(c -> c.getColor() == DyeColor.RED);
    }

    private void createWorld() {
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = TutorialSteps.NONE;
        LevelSettings settings = new LevelSettings(
                "startup",
                GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
                true,
                WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows()
                .createFreshLevel(
                        "startup",
                        settings,
                        new WorldOptions(0, false, false),
                        WorldPresets::createTestWorldDimensions,
                        mc.gui.screen());
    }

    private void capture(String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, _ -> {});
        pictures.add(Path.of("screenshots", name + ".png"));
    }

    private void pass() {
        try {
            Files.writeString(Path.of("passed"), "");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        mc.stop();
    }
}
