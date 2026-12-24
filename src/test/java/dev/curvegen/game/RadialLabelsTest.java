package dev.curvegen.game;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.curvegen.core.Pieces.Family;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.edit.Edit2D;
import dev.curvegen.core.edit.Edit3D;
import dev.curvegen.core.edit.Option;
import dev.curvegen.core.edit.PaintOptions;
import dev.curvegen.core.edit.Radial;
import dev.curvegen.core.paint.Paint;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class RadialLabelsTest {
    private static Map<Integer, Integer> fontAdvances() throws Exception {
        Map<Integer, Integer> advance = new HashMap<>();
        advance.put((int) ' ', 4);
        JsonObject font;
        try (InputStream in =
                RadialLabelsTest.class.getResourceAsStream("/assets/minecraft/font/include/default.json")) {
            assertNotNull(in, "the game's font is on the test classpath");
            font = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                    .getAsJsonObject();
        }
        for (var e : font.getAsJsonArray("providers")) {
            JsonObject p = e.getAsJsonObject();
            if (!p.get("type").getAsString().equals("bitmap")) continue;
            String file = p.get("file").getAsString().replace("minecraft:", "");
            BufferedImage img;
            try (InputStream in = RadialLabelsTest.class.getResourceAsStream("/assets/minecraft/textures/" + file)) {
                img = ImageIO.read(in);
            }
            var rows = p.getAsJsonArray("chars");
            int cols = (int) rows.get(0).getAsString().codePoints().count();
            int cw = img.getWidth() / cols, ch = img.getHeight() / rows.size();
            double scale = (p.has("height") ? p.get("height").getAsInt() : 8) / (double) ch;
            for (int r = 0; r < rows.size(); r++) {
                int[] cps = rows.get(r).getAsString().codePoints().toArray();
                for (int c = 0; c < cps.length; c++) {
                    if (cps[c] == 0 || advance.containsKey(cps[c])) continue;
                    int last = -1;
                    for (int x = 0; x < cw; x++)
                        for (int y = 0; y < ch; y++) if ((img.getRGB(c * cw + x, r * ch + y) >>> 24) != 0) last = x;
                    advance.put(cps[c], (int) (0.5 + (last + 1) * scale) + 1);
                }
            }
        }
        return advance;
    }

    @Test
    void fixedShapeAndBlockLabelsFitTheWedgeOrOneFooterLine() throws Exception {
        Map<Integer, Integer> advance = fontAdvances();
        Set<String> keys = new LinkedHashSet<>(
                List.of("curvegen.editor.add_point", "curvegen.editor.remove_point", "curvegen.radial.always_on"));
        for (Family family : Family.values())
            if (family != Family.AIR)
                keys.add("curvegen.family." + family.name().toLowerCase(Locale.ROOT));
        ShapeSettings settings = new ShapeSettings();
        for (ShapeSettings.Gen gen : ShapeSettings.Gen.values()) {
            keys.add("curvegen.radial.kind." + gen.name().toLowerCase(Locale.ROOT));
            settings.gen = gen;
            for (Option option : settings.is3d() ? Edit3D.options(settings) : Edit2D.options(settings)) {
                keys.add(option.label());
                if (option instanceof Option.Cycler c) keys.addAll(c.names());
            }
        }
        try (var files = Files.list(Path.of("../src/main/resources/assets/curvegen/lang"))) {
            for (Path f : files.sorted().toList()) {
                JsonObject lang = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                for (String key : keys) {
                    assertTrue(lang.has(key), f.getFileName() + " has " + key);
                    String text = lang.get(key).getAsString();
                    int width = text.codePoints()
                            .map(cp -> advance.getOrDefault(cp, 9))
                            .sum();
                    boolean status = key.equals("curvegen.choice.on") || key.equals("curvegen.choice.off");
                    int room = status || key.startsWith("curvegen.family.") || key.equals("curvegen.radial.always_on")
                            ? Radial.LABEL_W - 26
                            : Radial.LABEL_W - 8;
                    if (width > room) assertTrue(!status && width <= 427 - 12, f.getFileName() + " " + text);
                }
            }
        }
    }

    @Test
    void theTopAndPaintWedgesFitTheirLabelsInEveryLanguage() throws Exception {
        Map<Integer, Integer> advance = fontAdvances();
        for (Object[] seen : new Object[][] {
            {"Choose a gradient", 92}, {"Выбрать градиент", 95}, {"グラデーションを選ぶ", 90}, {"Mélange moussu", 79}
        })
            assertEquals(
                    seen[1],
                    ((String) seen[0])
                            .codePoints()
                            .map(cp -> advance.getOrDefault(cp, 9))
                            .sum(),
                    (String) seen[0]);
        Set<String> keys = new LinkedHashSet<>(List.of("curvegen.radial.back", "curvegen.radial.paint.choose"));
        for (String id : Radial.START) keys.add(Radial.name(id));
        for (String id : Radial.EDIT) keys.add(Radial.name(id));
        for (Paint.Source src : Paint.Source.values())
            for (boolean gradients : new boolean[] {false, true})
                for (boolean wraps : new boolean[] {false, true}) {
                    Paint p = new Paint();
                    p.source = src;
                    for (Option o : PaintOptions.of(p, gradients, wraps)) {
                        keys.add(o.label());
                        if (o instanceof Option.Cycler c) keys.addAll(c.names());
                    }
                }
        int room = Radial.LABEL_W - 8;
        List<String> cut = new ArrayList<>();
        try (var files = Files.list(Path.of("../src/main/resources/assets/curvegen/lang"))) {
            for (Path f : files.sorted().toList()) {
                JsonObject lang = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                for (String key : keys) {
                    assertTrue(lang.has(key), f.getFileName() + " has " + key);
                    String text = lang.get(key).getAsString();
                    int w = text.codePoints()
                            .map(cp -> advance.getOrDefault(cp, 9))
                            .sum();
                    if (w > room) cut.add(f.getFileName() + " " + key + " \"" + text + "\" is " + w + " pixels");
                }
            }
        }
        assertEquals(List.of(), cut, "wider than a label's " + room + " pixels");
    }
}
