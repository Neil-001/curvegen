package dev.curvegen.core.edit;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.curvegen.core.Pieces.Family;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.paint.Paint;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class RadialTest {
    @Test
    void theCursorsDirectionPicksTheWedge() {
        assertEquals(0, Radial.wedgeAt(0, -50, 4, 9, 1, true));
        assertEquals(1, Radial.wedgeAt(50, 0, 4, 9, 1, true));
        assertEquals(2, Radial.wedgeAt(0, 50, 4, 9, 1, true));
        assertEquals(3, Radial.wedgeAt(-50, 0, 4, 9, 1, true));
        assertEquals(0, Radial.wedgeAt(40, -50, 4, 9, 1, true));
        assertEquals(1, Radial.wedgeAt(50, -40, 4, 9, 1, true));
        assertEquals(0, Radial.wedgeAt(-400, -500, 4, 9, 1, true));
        assertEquals(3, Radial.wedgeAt(-500, -400, 4, 9, 1, true));
    }

    @Test
    void theCentreAndAnEmptyMenuPickNothing() {
        assertEquals(-1, Radial.wedgeAt(0, 0, 4, 9, 1, true));
        assertEquals(-1, Radial.wedgeAt(6, -6, 4, 9, 1, true));
        assertEquals(0, Radial.wedgeAt(0, -9, 4, 9, 1, true));
        assertEquals(-1, Radial.wedgeAt(0, -50, 0, 9, 1, true));
        assertEquals(0, Radial.wedgeAt(30, 30, 1, 9, 1, true), "a single wedge is every direction");
    }

    @Test
    void aStretchedMenusWedgesAreSlicesOfAnOval() {
        assertEquals(1, Radial.wedgeAt(50, -40, 4, 9, 1, true));
        assertEquals(0, Radial.wedgeAt(50, -40, 4, 9, 2, true));
        assertEquals(1, Radial.wedgeAt(90, -40, 4, 9, 2, true));
        assertEquals(-1, Radial.wedgeAt(8, 0, 4, 9, 2, true));
        assertEquals(1, Radial.wedgeAt(10, 0, 4, 9, 2, true));
        assertEquals(-1, Radial.wedgeAt(0, -8, 4, 9, 2, true));
        assertEquals(0, Radial.wedgeAt(0, -10, 4, 9, 2, true));
    }

    @Test
    void theStretchedRingsDeadCentreIsAnOvalToo() {
        assertEquals(0, Radial.wedgeAt(50, -40, 4, 9, 2, false));
        assertEquals(1, Radial.wedgeAt(90, -40, 4, 9, 2, false));
        assertEquals(-1, Radial.wedgeAt(17, 0, 4, 9, 2, false));
        assertEquals(1, Radial.wedgeAt(19, 0, 4, 9, 2, false));
        assertEquals(-1, Radial.wedgeAt(0, -8, 4, 9, 2, false));
        assertEquals(0, Radial.wedgeAt(0, -10, 4, 9, 2, false));
        for (double x = -30; x <= 30; x += 1.5)
            for (double y = -30; y <= 30; y += 1.5)
                assertEquals(Radial.wedgeAt(x, y, 5, 9, 1, true), Radial.wedgeAt(x, y, 5, 9, 1, false));
    }

    private static final int[][] SCREENS = {
        {427, 240}, {320, 240}, {640, 360}, {960, 540}, {1920, 1080}, {860, 360}, {300, 500}
    };

    @Test
    void theRoundRingIsACircleOnEveryScreen() {
        int size = 2 * Radial.RING;
        for (int[] screen : SCREENS) {
            int[] r = Radial.radii(screen[0], screen[1]);
            double stretch = Radial.stretch(r[0], r[1]);
            for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
                byte[] ring = Radial.ring(n, stretch, true);
                assertEquals(size * size, ring.length);
                int[] lo = {size, size}, hi = {-1, -1};
                for (int j = 0; j < size; j++)
                    for (int i = 0; i < size; i++) {
                        double dx = i + 0.5 - Radial.RING, dy = j + 0.5 - Radial.RING, d = Math.hypot(dx, dy);
                        boolean drawn = ring[j * size + i] >= 0;
                        if (d > Radial.RING || d < Radial.RING_IN)
                            assertFalse(drawn, "nothing outside the ring or in its hole");
                        else if (n == 1) assertTrue(drawn, "one wedge fills the ring");
                        if (!drawn) continue;
                        lo[0] = Math.min(lo[0], i);
                        hi[0] = Math.max(hi[0], i);
                        lo[1] = Math.min(lo[1], j);
                        hi[1] = Math.max(hi[1], j);
                    }
                assertArrayEquals(
                        new int[] {0, 0},
                        lo,
                        screen[0] + " wide, " + n + " wedges: it reaches its square's top and left");
                assertArrayEquals(
                        new int[] {size - 1, size - 1}, hi, "and its bottom and right, so it's as wide as it is tall");
            }
        }
    }

    @Test
    void theRoundRingShowsTheWedgeTheCursorPicks() {
        int size = 2 * Radial.RING;
        for (int[] screen : SCREENS) {
            int[] r = Radial.radii(screen[0], screen[1]);
            double stretch = Radial.stretch(r[0], r[1]);
            for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
                byte[] ring = Radial.ring(n, stretch, true);
                int[] pixels = new int[n];
                for (int j = 0; j < size; j++)
                    for (int i = 0; i < size; i++) {
                        int w = ring[j * size + i];
                        if (w < 0) continue;
                        pixels[w]++;
                        for (double[] in :
                                new double[][] {{0.5, 0.5}, {0.05, 0.05}, {0.95, 0.05}, {0.05, 0.95}, {0.95, 0.95}})
                            assertEquals(
                                    w,
                                    Radial.wedgeAt(
                                            i + in[0] - Radial.RING, j + in[1] - Radial.RING, n, 0, stretch, true),
                                    screen[0] + " wide, " + n + " wedges: pixel " + i + ", " + j);
                    }
                for (int k = 0; k < n; k++)
                    assertTrue(
                            pixels[k] >= 20,
                            screen[0] + " wide, " + n + " wedges: wedge " + k + " has a slice to show");
                int[][] at = Radial.labels(n, 0, 0, r[0], r[1]);
                for (int k = 0; k < n; k++) {
                    double lx = at[k][0] + Radial.LABEL_W / 2.0,
                            ly = at[k][1] + Radial.LABEL_H / 2.0,
                            far = Math.hypot(lx, ly);
                    double px = lx / far * (Radial.RING + Radial.RING_IN) / 2.0,
                            py = ly / far * (Radial.RING + Radial.RING_IN) / 2.0;
                    assertEquals(
                            k,
                            ring[(int) Math.floor(py + Radial.RING) * size + (int) Math.floor(px + Radial.RING)],
                            screen[0] + " wide, " + n + " wedges: the ring towards label " + k);
                }
            }
        }
    }

    @Test
    void theStretchedRingIsAnOvalInTheMenusProportions() {
        int high = 2 * Radial.RING;
        for (int[] screen : SCREENS) {
            int[] r = Radial.radii(screen[0], screen[1]);
            double stretch = Radial.stretch(r[0], r[1]);
            int half = Radial.ringHalf(stretch, false), wide = 2 * half;
            assertEquals((int) Math.ceil(Radial.RING * stretch), half);
            assertEquals(Radial.RING, Radial.ringHalf(stretch, true), "the round ring's box is square");
            for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
                byte[] ring = Radial.ring(n, stretch, false);
                assertEquals(wide * high, ring.length);
                int[] lo = {wide, high}, hi = {-1, -1};
                for (int j = 0; j < high; j++)
                    for (int i = 0; i < wide; i++) {
                        double d = Math.hypot((i + 0.5 - half) / stretch, j + 0.5 - Radial.RING);
                        boolean drawn = ring[j * wide + i] >= 0;
                        if (d > Radial.RING || d < Radial.RING_IN)
                            assertFalse(drawn, "nothing outside the ring or in its hole");
                        else if (n == 1) assertTrue(drawn, "one wedge fills the ring");
                        if (!drawn) continue;
                        lo[0] = Math.min(lo[0], i);
                        hi[0] = Math.max(hi[0], i);
                        lo[1] = Math.min(lo[1], j);
                        hi[1] = Math.max(hi[1], j);
                    }
                assertTrue(
                        lo[0] <= 1 && hi[0] >= wide - 2,
                        screen[0] + " wide, " + n + " wedges: it reaches its box's sides");
                assertArrayEquals(new int[] {0, high - 1}, new int[] {lo[1], hi[1]}, "and its top and bottom");
            }
        }
    }

    @Test
    void theStretchedRingShowsTheWedgeTheCursorPicksInEvenSlices() {
        int high = 2 * Radial.RING;
        for (int[] screen : SCREENS) {
            int[] r = Radial.radii(screen[0], screen[1]);
            double stretch = Radial.stretch(r[0], r[1]);
            int half = Radial.ringHalf(stretch, false), wide = 2 * half;
            for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
                byte[] ring = Radial.ring(n, stretch, false);
                int[] pixels = new int[n];
                for (int j = 0; j < high; j++)
                    for (int i = 0; i < wide; i++) {
                        int w = ring[j * wide + i];
                        if (w < 0) continue;
                        pixels[w]++;
                        for (double[] in :
                                new double[][] {{0.5, 0.5}, {0.25, 0.25}, {0.75, 0.25}, {0.25, 0.75}, {0.75, 0.75}})
                            assertEquals(
                                    w,
                                    Radial.wedgeAt(i + in[0] - half, j + in[1] - Radial.RING, n, 0, stretch, false),
                                    screen[0] + " wide, " + n + " wedges: pixel " + i + ", " + j);
                        assertEquals(
                                w,
                                Radial.wedgeAt(
                                        i + 0.5 - half, j + 0.5 - Radial.RING, n, Radial.RING_IN, stretch, false));
                    }
                int least = Integer.MAX_VALUE, most = 0;
                for (int k = 0; k < n; k++) {
                    least = Math.min(least, pixels[k]);
                    most = Math.max(most, pixels[k]);
                }
                assertTrue(least >= 20, screen[0] + " wide, " + n + " wedges: every wedge has a slice to show");
                assertTrue(
                        most - least <= 0.15 * most,
                        screen[0] + " wide, " + n + " wedges: slices of " + least + " to " + most + " pixels are even");
                int[][] at = Radial.labels(n, 0, 0, r[0], r[1]);
                for (int k = 0; k < n; k++) {
                    double lx = (at[k][0] + Radial.LABEL_W / 2.0) / stretch,
                            ly = at[k][1] + Radial.LABEL_H / 2.0,
                            far = Math.hypot(lx, ly);
                    double px = lx / far * (Radial.RING + Radial.RING_IN) / 2.0 * stretch,
                            py = ly / far * (Radial.RING + Radial.RING_IN) / 2.0;
                    assertEquals(
                            k,
                            ring[(int) Math.floor(py + Radial.RING) * wide + (int) Math.floor(px + half)],
                            screen[0] + " wide, " + n + " wedges: the ring towards label " + k);
                }
            }
        }
    }

    @Test
    void theStretchedRingPicksFromTheMiddleOfTheScreenAsItDid() {
        assertEquals(213.5, Radial.centre(427, false));
        assertEquals(213, Radial.centre(427, true));
        assertEquals(120, Radial.centre(240, false));
        assertEquals(120, Radial.centre(240, true));
        int[] r = Radial.radii(427, 240);
        double stretch = Radial.stretch(r[0], r[1]);
        assertEquals(
                0,
                Radial.wedgeAt(
                        247 - Radial.centre(427, false),
                        103 - Radial.centre(240, false),
                        4,
                        Radial.RING_IN,
                        stretch,
                        false));
        assertEquals(
                -1,
                Radial.wedgeAt(
                        231 - Radial.centre(427, false),
                        120 - Radial.centre(240, false),
                        4,
                        Radial.RING_IN,
                        stretch,
                        false));
    }

    @Test
    void theRoundRingKeepsAGuiPixelBetweenWedgesAtEveryScale() {
        for (int scale = 1; scale <= 4; scale++)
            for (int n = 2; n <= Radial.MAX_WEDGES; n++) {
                int radius = Radial.ringMax(n), size = 2 * radius * scale;
                byte[] ring = Radial.ring(n, 1.4, true, scale, radius);
                for (int j = 0; j < size; j++)
                    for (int i = 0; i < size; i++) {
                        int w = ring[j * size + i];
                        if (w < 0) continue;
                        for (int dj = -scale; dj <= scale; dj++)
                            for (int di = -scale; di <= scale; di++) {
                                int x = i + di, y = j + dj;
                                if (x < 0 || y < 0 || x >= size || y >= size) continue;
                                int other = ring[y * size + x];
                                if (other >= 0 && other != w)
                                    fail("scale " + scale + ", " + n + " wedges: wedges " + w + " and " + other
                                            + " touch at " + i + ", " + j);
                            }
                    }
            }
    }

    @Test
    void onlyTheRoundRingsSlicesAreUneven() {
        int[] r = Radial.radii(427, 240);
        byte[] ring = Radial.ring(4, Radial.stretch(r[0], r[1]), true);
        int[] pixels = new int[4];
        for (byte w : ring) if (w >= 0) pixels[w]++;
        assertTrue(
                pixels[0] > 1.5 * pixels[1],
                "the top slice of " + pixels[0] + " pixels is wider than the side one of " + pixels[1]);
    }

    @Test
    void theStretchedRingIsAsItWas() {
        int pixels = 0;
        long picks = 0;
        for (int[] screen : SCREENS) {
            int[] r = Radial.radii(screen[0], screen[1]);
            double stretch = Radial.stretch(r[0], r[1]);
            for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
                pixels = 31 * pixels + java.util.Arrays.hashCode(Radial.ring(n, stretch, false));
                for (double y = -40; y <= 40; y += 0.25)
                    for (double x = -120; x <= 120; x += 0.25)
                        picks = 31 * picks + Radial.wedgeAt(x, y, n, Radial.RING_IN, stretch, false);
            }
        }
        assertEquals(-183004949, pixels);
        assertEquals(-5764657773536170802L, picks);
    }

    @Test
    void everyDirectionBelongsToOneWedgeAndTheyGoClockwise() {
        for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
            int last = 0, turns = 0;
            for (int step = 0; step < 720; step++) {
                double a = Math.toRadians(step / 2.0);
                int w = Radial.wedgeAt(100 * Math.sin(a), -100 * Math.cos(a), n, 9, 1, true);
                assertTrue(w >= 0 && w < n);
                if (w != last) {
                    assertEquals((last + 1) % n, w);
                    turns++;
                }
                last = w;
            }
            assertEquals(n == 1 ? 0 : n, turns, "once round passes every wedge once");
        }
    }

    @Test
    void labelsFitTheSmallestScreenWithoutOverlapping() {
        int width = 427, height = 240, ring = Radial.RING;
        int[] r = Radial.radii(width, height);
        for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
            int[][] at = Radial.labels(n, width / 2, height / 2, r[0], r[1]);
            for (int a = 0; a < n; a++) {
                int x = at[a][0], y = at[a][1];
                assertTrue(
                        x >= 0 && x + Radial.LABEL_W <= width && y >= 0,
                        n + " wedges: label " + a + " is on the screen");
                assertTrue(
                        y + Radial.LABEL_H <= height - Radial.FOOT,
                        n + " wedges: label " + a + " is clear of the text at the bottom");
                for (boolean round : new boolean[] {false, true}) {
                    int ringW = Radial.ringHalf(Radial.stretch(r[0], r[1]), round);
                    assertFalse(
                            overlap(
                                    x,
                                    y,
                                    Radial.LABEL_W,
                                    Radial.LABEL_H,
                                    width / 2 - ringW,
                                    height / 2 - ring,
                                    2 * ringW,
                                    2 * ring),
                            n + " wedges: label " + a + " is clear of the " + (round ? "round" : "stretched")
                                    + " ring");
                }
                for (int b = a + 1; b < n; b++)
                    assertFalse(
                            overlap(
                                    x,
                                    y,
                                    Radial.LABEL_W,
                                    Radial.LABEL_H,
                                    at[b][0],
                                    at[b][1],
                                    Radial.LABEL_W,
                                    Radial.LABEL_H),
                            n + " wedges: labels " + a + " and " + b + " overlap");
            }
        }
    }

    private static boolean overlap(int ax, int ay, int aw, int ah, int bx, int by, int bw, int bh) {
        return ax < bx + bw && bx < ax + aw && ay < by + bh && by < ay + ah;
    }

    @Test
    void aMenuIsAsRoundAsItsLabelsAllowAndTheyStayApart() {
        for (int[] screen : new int[][] {{427, 240}, {640, 360}, {960, 540}, {1920, 1080}}) {
            int[] r = Radial.radii(screen[0], screen[1]);
            for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
                int[] f = Radial.fit(n, r[0], r[1]);
                int gap = Arrays.equals(f, r) ? 0 : Radial.GAP;
                double stretch = Radial.stretch(f[0], f[1]);
                int half = Radial.ringHalf(stretch, false);
                String what = screen[0] + " wide, " + n + " wedges";
                assertTrue(f[0] <= r[0] && f[1] <= r[1], what + ": within the screen");
                assertTrue(stretch >= 0.99, what + ": never taller than wide");
                int[][] at = Radial.labels(n, 0, 0, f[0], f[1]);
                for (int a = 0; a < n; a++) {
                    assertTrue(
                            at[a][1] + Radial.LABEL_H <= screen[1] / 2 - Radial.FOOT,
                            what + ": label " + a + " is clear of the text at the bottom");
                    assertFalse(
                            overlap(
                                    at[a][0],
                                    at[a][1],
                                    Radial.LABEL_W,
                                    Radial.LABEL_H,
                                    -half - gap,
                                    -Radial.RING - gap,
                                    2 * (half + gap),
                                    2 * (Radial.RING + gap)),
                            what + ": label " + a + " is clear of the ring");
                    for (int b = a + 1; b < n; b++)
                        assertFalse(
                                overlap(
                                        at[a][0] - gap,
                                        at[a][1] - gap,
                                        Radial.LABEL_W + 2 * gap,
                                        Radial.LABEL_H + 2 * gap,
                                        at[b][0],
                                        at[b][1],
                                        Radial.LABEL_W,
                                        Radial.LABEL_H),
                                what + ": labels " + a + " and " + b + " are apart");
                }
            }
        }
        int[] r = Radial.radii(640, 360);
        for (int n : new int[] {3, 5, 7, 8})
            assertEquals(
                    1,
                    Radial.stretch(Radial.fit(n, r[0], r[1])[0], Radial.fit(n, r[0], r[1])[1]),
                    0.02,
                    n + " wedges make a circle");
        assertTrue(
                Radial.fit(5, r[0], r[1])[1] < Radial.fit(10, r[0], r[1])[1],
                "a short menu keeps its labels closer than a long one");
    }

    @Test
    void mirroredLabelsSitLevel() {
        for (int n = 2; n <= Radial.MAX_WEDGES; n++) {
            int[][] at = Radial.labels(n, 213, 120, 100, 70);
            for (int k = 1; k < n; k++) {
                assertEquals(at[k][1], at[n - k][1], n + " wedges: labels " + k + " and " + (n - k));
                assertEquals(
                        213 - (at[k][0] + Radial.LABEL_W - 213),
                        at[n - k][0],
                        n + " wedges: mirrored across the middle");
            }
        }
    }

    @Test
    void aLabelPicksItsOwnWedge() {
        for (int[] screen : new int[][] {{427, 240}, {640, 360}})
            for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
                int[][] at = Radial.layout(n, screen[0], screen[1]).at();
                for (int k = 0; k < n; k++) {
                    assertEquals(k, Radial.labelAt(at, at[k][0], at[k][1]));
                    assertEquals(
                            k, Radial.labelAt(at, at[k][0] + Radial.LABEL_W - 0.5, at[k][1] + Radial.LABEL_H - 0.5));
                }
                assertEquals(-1, Radial.labelAt(at, 0, 0));
            }
    }

    @Test
    void theFooterClearsTheLabelsAtBothLineCountsWithoutMovingItsBottom() {
        for (int[] screen : SCREENS) {
            int width = screen[0], height = screen[1];
            if (width < 427) continue;
            for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
                int[][] labels = Radial.layout(n, width, height).at();
                int low = Arrays.stream(labels)
                        .mapToInt(a -> height / 2 + a[1] + Radial.LABEL_H)
                        .max()
                        .orElseThrow();
                int bottom = Radial.footerBottom(height, labels);
                String where = width + " wide, " + n + " wedges";
                for (int lines : new int[] {1, 2}) {
                    int top = bottom - lines * 10 - 3;
                    assertTrue(top >= low + 2 && bottom + 1 < height, where);
                }
                assertEquals(height - (height - low >= 50 ? 25 : 2), bottom, where);
            }
        }
    }

    @Test
    void labelsSitEvenlyOutsideTheRingAndApart() {
        for (int[] screen : new int[][] {{427, 240}, {640, 360}, {960, 540}})
            for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
                Radial.Layout l = Radial.layout(n, screen[0], screen[1]);
                String where = screen[0] + " " + n;
                assertTrue(l.ring() >= Radial.RING && l.ring() <= Radial.ringMax(n), where);
                int[][] at = l.at();
                double lo = Double.MAX_VALUE, hi = 0;
                for (int k = 0; k < n; k++) {
                    double gx = Math.max(Math.abs(at[k][0] + Radial.LABEL_W / 2.0) - Radial.LABEL_W / 2.0, 0),
                            gy = Math.max(Math.abs(at[k][1] + Radial.LABEL_H / 2.0) - Radial.LABEL_H / 2.0, 0);
                    double gap = Math.hypot(gx / l.stretch(), gy) - l.ring();
                    lo = Math.min(lo, gap);
                    hi = Math.max(hi, gap);
                    assertTrue(at[k][0] >= -screen[0] / 2 + 4 && at[k][0] + Radial.LABEL_W <= screen[0] / 2 - 4, where);
                    assertTrue(
                            at[k][1] >= -screen[1] / 2 + Radial.FOOT
                                    && at[k][1] + Radial.LABEL_H <= screen[1] / 2 - Radial.FOOT,
                            where);
                    if (n > 1)
                        assertEquals(
                                k,
                                Radial.wedgeAt(
                                        at[k][0] + Radial.LABEL_W / 2.0,
                                        at[k][1] + Radial.LABEL_H / 2.0,
                                        n,
                                        0,
                                        l.stretch(),
                                        false),
                                where);
                    for (int j = k + 1; j < n; j++)
                        assertFalse(
                                at[k][0] < at[j][0] + Radial.LABEL_W
                                        && at[j][0] < at[k][0] + Radial.LABEL_W
                                        && at[k][1] < at[j][1] + Radial.LABEL_H
                                        && at[j][1] < at[k][1] + Radial.LABEL_H,
                                where);
                }
                assertTrue(lo >= Radial.SPOKE - 1.5 && hi - lo <= 1.5, where + " " + lo + ".." + hi);
            }
        for (int n = 1; n <= 8; n++) assertEquals(1, Radial.layout(n, 640, 360).stretch(), "" + n);
        assertTrue(Radial.layout(10, 640, 360).stretch() < 1.25);
        int[][] four = Radial.around(4, 40, 12, 1);
        assertEquals(-40 - 12 - Radial.LABEL_H, four[0][1]);
        assertEquals(40 + 12, four[1][0]);
    }

    @Test
    void theRingGrowsIntoRoomTheLabelsLeave() {
        for (int[] screen : new int[][] {{427, 240}, {640, 360}, {960, 540}})
            for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
                int[] r = Radial.radii(screen[0], screen[1]), f = Radial.fit(n, r[0], r[1]);
                int radius = Radial.ringFor(n, f[0], f[1]),
                        half = Radial.ringHalf(Radial.stretch(f[0], f[1]), false, 1, radius);
                assertTrue(radius >= Radial.RING && radius <= Radial.RING_MAX);
                if (Arrays.equals(f, r)) continue;
                for (int[] at : Radial.labels(n, 0, 0, f[0], f[1]))
                    assertFalse(
                            at[0] < half + Radial.GAP
                                    && at[0] + Radial.LABEL_W > -half - Radial.GAP
                                    && at[1] < radius + Radial.GAP
                                    && at[1] + Radial.LABEL_H > -radius - Radial.GAP,
                            screen[0] + " " + n);
            }
        int[] r = Radial.radii(640, 360), f = Radial.fit(10, r[0], r[1]);
        assertEquals(Radial.RING_MAX, Radial.ringFor(10, f[0], f[1]));
        assertArrayEquals(Radial.ring(4, 1.3, false, 2), Radial.ring(4, 1.3, false, 2, Radial.RING));
    }

    @Test
    void aSharperRingShowsTheSameWedges() {
        for (boolean round : new boolean[] {false, true})
            for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
                int scale = 3, half = Radial.ringHalf(1.6, round, scale), high = Radial.RING * scale;
                byte[] ring = Radial.ring(n, 1.6, round, scale);
                assertEquals(2 * half * 2 * high, ring.length);
                assertArrayEquals(Radial.ring(n, 1.6, round), Radial.ring(n, 1.6, round, 1));
                for (int j = 0; j < 2 * high; j++)
                    for (int i = 0; i < 2 * half; i++) {
                        int w = ring[j * 2 * half + i];
                        if (w >= 0)
                            assertEquals(
                                    w,
                                    Radial.wedgeAt(
                                            (i + 0.5 - half) / scale, (j + 0.5 - high) / scale, n, 0, 1.6, round));
                    }
            }
    }

    @Test
    void aLabelSitsInItsWedgesDirection() {
        int[] r = Radial.radii(427, 240);
        for (int n = 1; n <= Radial.MAX_WEDGES; n++) {
            int[][] at = Radial.labels(n, 213, 120, r[0], r[1]);
            for (int k = 0; k < n; k++)
                for (boolean round : new boolean[] {false, true})
                    assertEquals(
                            k,
                            Radial.wedgeAt(
                                    at[k][0] + Radial.LABEL_W / 2.0 - 213,
                                    at[k][1] + Radial.LABEL_H / 2.0 - 120,
                                    n,
                                    9,
                                    Radial.stretch(r[0], r[1]),
                                    round),
                            n + " wedges: pointing at label " + k + " picks its wedge");
        }
    }

    @Test
    void anEmptyOrderIsTheDefault() {
        assertEquals(Radial.EDIT, Radial.order(Radial.EDIT, List.of()));
        assertEquals(Radial.START, Radial.order(Radial.START, List.of()));
    }

    @Test
    void aSavedOrderKeepsItsOrderAndTheRestFollowTheirNeighbours() {
        assertEquals(
                List.of("options", "place", "cancel", "blocks", "paint", "presets", "export", "full"),
                Radial.order(Radial.EDIT, List.of("place", "blocks")));
        assertEquals(
                List.of("cancel", "place", "full", "export", "presets", "blocks", "paint", "options"),
                Radial.order(
                        Radial.EDIT, List.of("cancel", "place", "full", "export", "presets", "blocks", "options")));
        assertEquals(
                List.of("2d", "3d", "presets", "last", "capture"),
                Radial.order(Radial.START, List.of("nonsense", "place", "last", "last")));
    }

    @Test
    void bothMenusOrdersSurviveBeingSavedAsOneList() {
        List<String> start = new ArrayList<>(List.of("last", "capture", "presets", "3d", "2d"));
        List<String> edit =
                new ArrayList<>(List.of("cancel", "place", "full", "export", "presets", "paint", "blocks", "options"));
        List<String> saved = Radial.merge(start, edit);
        assertEquals(start, Radial.order(Radial.START, saved));
        assertEquals(edit, Radial.order(Radial.EDIT, saved));
        assertEquals(List.of(), Radial.merge(Radial.START, Radial.EDIT), "the default order is saved as nothing");
        start = List.of("presets", "2d", "capture", "3d", "last");
        edit = List.of("options", "paint", "blocks", "export", "full", "place", "cancel", "presets");
        saved = Radial.merge(start, edit);
        assertEquals(start, Radial.order(Radial.START, saved));
        assertEquals(edit, Radial.order(Radial.EDIT, saved));
    }

    @Test
    void everyWedgeHasAName() {
        for (String id : Radial.START) assertNotEquals(id, Radial.name(id));
        for (String id : Radial.EDIT) assertNotEquals(id, Radial.name(id));
    }

    private static Map<Integer, Integer> fontAdvances() throws Exception {
        Map<Integer, Integer> advance = new HashMap<>();
        advance.put((int) ' ', 4);
        JsonObject font;
        try (InputStream in = RadialTest.class.getResourceAsStream("/assets/minecraft/font/include/default.json")) {
            assertNotNull(in, "the game's font is on the test classpath");
            font = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                    .getAsJsonObject();
        }
        for (var e : font.getAsJsonArray("providers")) {
            JsonObject p = e.getAsJsonObject();
            if (!p.get("type").getAsString().equals("bitmap")) continue;
            String file = p.get("file").getAsString().replace("minecraft:", "");
            BufferedImage img;
            try (InputStream in = RadialTest.class.getResourceAsStream("/assets/minecraft/textures/" + file)) {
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
