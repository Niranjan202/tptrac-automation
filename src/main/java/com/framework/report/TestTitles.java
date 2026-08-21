package com.framework.report;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The business-readable title of every test, read from the {@code @Test(description = ...)}
 * annotations in the test sources.
 *
 * WHY NOT JUST READ THE RUN OUTPUT: both testng-results.xml and the Allure results record the
 * title as it stood WHEN THE RUN STARTED. Rewrite the titles afterwards and every report
 * regenerated from that run still shows the old ones. Reading them from source instead means the
 * annotation is the single place a title lives — change it in the class and the email, the PDF
 * and the HTML report all follow.
 *
 * Keyed by method name, which is unique across the suite and is what every report format carries.
 */
final class TestTitles {

    /** {@code description = "..."} (optionally "..." + "...") followed by {@code public void m(} */
    private static final Pattern IN_SOURCE = Pattern.compile(
            "description\\s*=\\s*\"((?:[^\"\\\\]|\\\\.)*)\""
                    + "(?:\\s*\\+\\s*\"((?:[^\"\\\\]|\\\\.)*)\")?"
                    + "[\\s\\S]{0,600}?public\\s+void\\s+(\\w+)\\s*\\(");

    private static final Path TEST_SOURCES = Path.of("src", "test", "java");

    /** Parsed once: the sources cannot change while a report is being produced. */
    private static Map<String, String> cached;

    private TestTitles() {
    }

    /** Method name to title. Empty when the sources are not on hand (e.g. a packaged run). */
    static synchronized Map<String, String> byMethod() {
        if (cached == null) {
            cached = read();
        }
        return cached;
    }

    /** The title for a method, or the fallback when the sources do not describe it. */
    static String of(String method, String fallback) {
        String title = byMethod().get(method);
        return title == null || title.isBlank() ? fallback : title;
    }

    /**
     * Distinguishes one run of a data-driven test from the next.
     *
     * A method with a @DataProvider runs once per row but every row reports the SAME title, so a
     * full run showed "Verify that every mandatory field is enforced when left empty" seven times
     * over with nothing to say which field each one covered — seven identical rows a reader
     * cannot act on. Twenty-one of the 225 executed cases were duplicates of this kind.
     *
     * The providers here all put a descriptive label in the first column ("First Name", "a
     * duplicate name", "Section Code"), so that value names the case. Where the first column is
     * an index instead, the second is added, since "1" alone identifies nothing.
     *
     * @param params the parameter values in declaration order
     */
    static String label(String title, List<String> params) {
        String first = valueOrNull(params, 0);
        if (first == null) {
            return title;
        }
        if (first.matches("\\d+")) {
            String second = valueOrNull(params, 1);
            return second == null
                    ? title + " (" + first + ")"
                    : title + " (" + first + " - " + shorten(second) + ")";
        }
        return title + " (" + shorten(first) + ")";
    }

    /** A usable parameter value, or null when absent, empty, or a null argument. */
    private static String valueOrNull(List<String> params, int index) {
        if (params == null || params.size() <= index) {
            return null;
        }
        String value = params.get(index);
        if (value == null) {
            return null;
        }
        value = value.trim();
        return value.isEmpty() || "null".equals(value) ? null : value;
    }

    /**
     * Keeps a title to one readable line — a question body can run to a paragraph.
     *
     * Plain "..." rather than the single-character ellipsis: these titles are also drawn into the
     * PDF, and PDFBox's standard WinAnsi fonts cannot encode U+2026 — it throws rather than
     * substituting, which would take down the whole attachment over one character.
     */
    private static String shorten(String value) {
        String flat = value.replaceAll("\\s+", " ").trim();
        return flat.length() <= 45 ? flat : flat.substring(0, 42) + "...";
    }

    private static Map<String, String> read() {
        Map<String, String> titles = new HashMap<>();
        if (!Files.isDirectory(TEST_SOURCES)) {
            return titles;
        }
        try {
            List<Path> sources = new ArrayList<>();
            try (Stream<Path> walk = Files.walk(TEST_SOURCES)) {
                walk.filter(p -> p.getFileName().toString().endsWith(".java")).forEach(sources::add);
            }
            for (Path source : sources) {
                Matcher m = IN_SOURCE.matcher(Files.readString(source, StandardCharsets.UTF_8));
                while (m.find()) {
                    titles.put(m.group(3), m.group(1) + (m.group(2) == null ? "" : m.group(2)));
                }
            }
        } catch (IOException e) {
            // Reports fall back to the recorded titles; losing a report over this would be worse.
        }
        return titles;
    }
}
