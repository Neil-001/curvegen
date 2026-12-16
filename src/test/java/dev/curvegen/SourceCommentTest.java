package dev.curvegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SourceCommentTest {
    @Test
    void javaSourcesHaveNoComments() throws Exception {
        Path root = Path.of("..");
        List<String> found = new ArrayList<>();
        for (String dir : List.of("src", "fabric/src", "neoforge/src", "listing/art")) {
            try (var paths = Files.walk(root.resolve(dir))) {
                for (Path file : paths.filter(p -> p.toString().endsWith(".java")).sorted().toList())
                    for (int line : commentLines(Files.readString(file))) found.add(root.relativize(file) + ":" + line);
            }
        }
        assertTrue(found.isEmpty(), "Java sources take no comments, Javadoc included. Keep a reason the code cannot show in the package guide.\n"
                + String.join("\n", found));
    }

    @Test
    void findsCommentsOutsideLiterals() {
        String source = """
                /** Javadoc */
                class A {
                    String url = "https://example.com/*"; // trailing
                    char quote = '"', slash = '/', escaped = '\\'';
                    String block = \"""
                        // not a comment \\\"""
                        /* nor this */\""";
                    int half = 4 / 2; /* block
                    spanning */ int next;
                } // unterminated""";
        assertEquals(List.of(1, 3, 8, 10), commentLines(source));
    }

    private static List<Integer> commentLines(String source) {
        List<Integer> lines = new ArrayList<>();
        for (int i = 0; i < source.length(); ) {
            if (source.startsWith("//", i) || source.startsWith("/*", i)) {
                lines.add(1 + (int) source.substring(0, i).chars().filter(c -> c == '\n').count());
                i = skip(source, i + 2, source.charAt(i + 1) == '/' ? "\n" : "*/", false);
            } else if (source.startsWith("\"\"\"", i)) i = skip(source, i + 3, "\"\"\"", true);
            else if (source.charAt(i) == '"' || source.charAt(i) == '\'') i = skip(source, i + 1, source.substring(i, i + 1), true);
            else i++;
        }
        return lines;
    }

    private static int skip(String source, int from, String end, boolean escapes) {
        int i = from;
        while (i < source.length() && !source.startsWith(end, i)) i += escapes && source.charAt(i) == '\\' ? 2 : 1;
        return Math.min(i + end.length(), source.length());
    }
}
