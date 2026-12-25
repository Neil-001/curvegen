package dev.curvegen.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class CushionColumn {
    public static final int HEIGHT = 4;
    static final int UNHELD = -2;
    private static final int NONE = Integer.MIN_VALUE / 2;
    private final int[] best, top, lap;

    CushionColumn(int[] value, int[] sides, int cost, boolean overlap) {
        int n = value.length;
        int[] sum = new int[n + 1], ending = new int[n + 1];
        for (int y = 0; y < n; y++) sum[y + 1] = sum[y] + value[y];
        Arrays.fill(ending, NONE);
        best = new int[n + 1];
        top = new int[n + 1];
        lap = new int[n + 1];
        for (int e = 1; e <= n; e++) {
            best[e] = best[e - 1];
            top[e] = top[e - 1];
            int y = e - HEIGHT;
            if (y < 0 || sides[y] == UNHELD) continue;
            ending[e] = best[y] + sum[e] - sum[y] - cost;
            for (int d = 1; overlap && d < HEIGHT; d++) {
                int with = ending[e - d] + sum[e] - sum[e - d] - cost;
                if (with > ending[e]) {
                    ending[e] = with;
                    lap[e] = d;
                }
            }
            if (ending[e] > best[e]) {
                best[e] = ending[e];
                top[e] = e;
            }
        }
    }

    int total() {
        return best[best.length - 1];
    }

    List<Integer> bottoms() {
        List<Integer> out = new ArrayList<>();
        for (int e = top[top.length - 1]; e > 0; ) {
            out.add(e - HEIGHT);
            e = lap[e] > 0 ? e - lap[e] : top[e - HEIGHT];
        }
        return out.reversed();
    }
}
