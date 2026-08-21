package com.framework.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Attaches failure evidence to the Allure results, and refreshes the test titles, before the
 * report is generated.
 *
 * WHY THIS IS NOT DONE IN THE TEST ITSELF: Allure closes a test case as soon as the test method
 * returns, which is BEFORE TestNG runs {@code @AfterMethod}. So the screenshot the framework
 * captures there is written to disk but never reaches the report — every one of a 225-test run's
 * results carried {@code "attachments":[]} while the PNGs sat in screenshots/.
 *
 * Enriching the results afterwards side-steps that: by this point every screenshot is on disk.
 * Only screenshots are attached; see {@link #attachEvidence} for why video was dropped.
 *
 * TITLES are refreshed from {@link TestTitles} for the same reason — the results carry whatever
 * the @Test description said when the run started, so a report regenerated after the titles were
 * rewritten would otherwise still show the old ones.
 */
public final class AllureResultsEnhancer {

    private static final Logger log = LoggerFactory.getLogger(AllureResultsEnhancer.class);

    private static final Path RESULTS = Path.of("target", "allure-results");
    private static final Path SCREENSHOTS = Path.of("screenshots");
    private static final Path VIDEOS = Path.of("videos");
    /** Where a failed test's recording is kept, named for the test. */
    private static final Path FAILED_VIDEOS = Path.of("videos", "failed");
    private static final Path TEST_SOURCES = Path.of("src", "test", "java");

    private static final ObjectMapper JSON = new ObjectMapper();

    private AllureResultsEnhancer() {
    }

    /** Enriches the results in place. Never throws: a plain report beats no report. */
    public static void enhance() {
        try {
            if (!Files.isDirectory(RESULTS)) {
                return;
            }
            Map<String, String> titles = TestTitles.byMethod();
            int relabelled = 0;
            int attached = 0;
            int stripped = 0;

            try (Stream<Path> files = Files.list(RESULTS)) {
                for (Path file : files.filter(p -> p.getFileName().toString().endsWith("-result.json"))
                        .toList()) {
                    ObjectNode result = (ObjectNode) JSON.readTree(file.toFile());

                    String method = methodName(result);
                    if (method == null) {
                        continue;
                    }

                    String title = titles.get(method);
                    if (title != null) {
                        title = TestTitles.label(title, argumentsOf(result));
                        if (!title.equals(result.path("name").asText())) {
                            result.put("name", title);
                            relabelled++;
                        }
                    }

                    stripped += stripVideos(result);

                    if (isFailure(result.path("status").asText())) {
                        attached += attachEvidence(result, method);
                    }

                    Files.writeString(file, JSON.writerWithDefaultPrettyPrinter()
                            .writeValueAsString(result), StandardCharsets.UTF_8);
                }
            }
            log.info("Allure results enhanced: {} title(s) refreshed, {} screenshot(s) attached,"
                    + " {} video(s) removed.", relabelled, attached, stripped);

        } catch (Exception e) {
            log.warn("Could not enhance the Allure results ({}); the report is generated as-is.",
                    e.getMessage());
        }
    }

    // ------------------------------------------------------------------

    /**
     * The test method's arguments, in declaration order.
     *
     * Allure records them as {@code arg0..argN} but does NOT keep them in order in the file, so
     * they are sorted by that trailing number rather than taken as they come — otherwise a
     * data-driven case would be labelled with whichever argument happened to be written first.
     */
    private static List<String> argumentsOf(JsonNode result) {
        JsonNode parameters = result.path("parameters");
        if (!parameters.isArray()) {
            return List.of();
        }
        List<JsonNode> ordered = new ArrayList<>();
        parameters.forEach(ordered::add);
        ordered.sort(Comparator.comparingInt(p -> argumentIndex(p.path("name").asText(""))));

        return ordered.stream().map(p -> p.path("value").asText("")).toList();
    }

    /** "arg3" -> 3; anything unrecognised sorts last so it cannot claim the label slot. */
    private static int argumentIndex(String name) {
        try {
            return name.startsWith("arg") ? Integer.parseInt(name.substring(3)) : Integer.MAX_VALUE;
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    private static boolean isFailure(String status) {
        return "failed".equals(status) || "broken".equals(status);
    }

    /** The test method name, taken from fullName ("com.x.Class.method") or the historyId. */
    private static String methodName(JsonNode result) {
        String fullName = result.path("fullName").asText("");
        int dot = fullName.lastIndexOf('.');
        return dot < 0 || dot == fullName.length() - 1 ? null : fullName.substring(dot + 1);
    }

    /**
     * Copies the screenshot for a failed test into the results and references it from that test.
     *
     * SCREENSHOT ONLY, BY DECISION. Video was attached here too, and it worked, but a recording
     * covers a whole browser context - one per test CLASS - so a long class produced a 26 MB
     * .webm. Inlined into the single-file report that pushed it to 44 MB, past the 25 MB most
     * mail servers accept, which risks the whole report failing to arrive. A screenshot of the
     * moment of failure is ~100 KB and answers the same question.
     *
     * @return how many files were attached
     */
    private static int attachEvidence(ObjectNode result, String method) throws IOException {
        ArrayNode attachments = result.has("attachments") && result.get("attachments").isArray()
                ? (ArrayNode) result.get("attachments")
                : result.putArray("attachments");

        // Before the guard below, deliberately. Keeping the recording is not conditional on the
        // report needing a new screenshot: a result enriched by an earlier pass already has its
        // screenshot and would return early, and the recording would never be kept at all.
        // saveFailureVideo does not overwrite, so repeated passes cost nothing.
        saveFailureVideo(result, method);

        // Idempotent: the results are enriched in place every time a report is generated, and
        // regenerating without re-running the suite is normal (a changed title, a resent email).
        // Without this guard the same failure would collect a fresh screenshot on each pass
        // until the test showed a dozen identical attachments.
        if (!attachments.isEmpty()) {
            return 0;
        }

        Path screenshot = newestMatching(SCREENSHOTS, method + "_", ".png");
        if (screenshot == null) {
            return 0;
        }
        attachments.add(copyIn(screenshot, "Failure screenshot", "image/png", "png"));
        return 1;
    }

    /**
     * Keeps the recording of a failed test in the project, under a name that says what it is.
     *
     * NOT attached to the report — see {@link #attachEvidence} — but kept, because a recording
     * shows the steps that led to a failure in a way a single screenshot cannot. Playwright names
     * its files by hash and drops them all in one directory, so the recording of a specific
     * failure is unfindable among thousands; this copies it to {@code videos/failed/} named for
     * the test, leaving Playwright's original untouched.
     *
     * The right recording is identified by TIME. A video is written out when its browser context
     * closes, which happens once per test CLASS, so the one covering this test is the first
     * finalised after the test stopped. It therefore covers the whole class, not the single test.
     */
    private static void saveFailureVideo(ObjectNode result, String method) {
        try {
            Path video = firstFinalisedAfter(result.path("stop").asLong());
            if (video == null) {
                return;
            }
            Files.createDirectories(FAILED_VIDEOS);

            Path target = FAILED_VIDEOS.resolve(
                    className(result) + "." + method + "-" + result.path("stop").asLong() + ".webm");

            if (!Files.exists(target)) {
                Files.copy(video, target, StandardCopyOption.REPLACE_EXISTING);
                log.info("Failure recording kept: {}", target);
            }
        } catch (IOException e) {
            // Evidence is worth having, never worth losing a report over.
            log.warn("Could not keep the recording for {}: {}", method, e.getMessage());
        }
    }

    /** "VendorObservationResponse" from "com.framework.tests.vendor.VendorObservationResponse.x". */
    private static String className(JsonNode result) {
        String fullName = result.path("fullName").asText("");
        int lastDot = fullName.lastIndexOf('.');
        if (lastDot < 0) {
            return "UnknownClass";
        }
        String withoutMethod = fullName.substring(0, lastDot);
        int classDot = withoutMethod.lastIndexOf('.');
        return classDot < 0 ? withoutMethod : withoutMethod.substring(classDot + 1);
    }

    /**
     * The first video finalised at or after the given epoch millisecond.
     *
     * Falls back to the newest when nothing was written afterwards, which happens when the
     * failure was in the last class of the run and the file system stamped the close a moment
     * early.
     */
    private static Path firstFinalisedAfter(long stoppedAt) throws IOException {
        if (!Files.isDirectory(VIDEOS)) {
            return null;
        }
        try (Stream<Path> files = Files.list(VIDEOS)) {
            List<Path> videos = files
                    .filter(p -> p.getFileName().toString().endsWith(".webm"))
                    .sorted(Comparator.comparingLong(p -> p.toFile().lastModified()))
                    .toList();

            return videos.stream()
                    .filter(p -> p.toFile().lastModified() >= stoppedAt)
                    .findFirst()
                    .orElse(videos.isEmpty() ? null : videos.get(videos.size() - 1));
        }
    }

    /**
     * Removes any video already referenced by a result, and deletes the copy from the results.
     *
     * Needed because results are enriched in place: a run recorded before videos were dropped
     * still carries one, and the idempotence guard above would leave it there forever. This
     * clears them out so regenerating an old run's report produces the same screenshot-only
     * evidence as a new one.
     *
     * @return how many video references were removed
     */
    private static int stripVideos(ObjectNode result) {
        JsonNode existing = result.path("attachments");
        if (!existing.isArray() || existing.isEmpty()) {
            return 0;
        }
        ArrayNode kept = JSON.createArrayNode();
        int removed = 0;

        for (JsonNode attachment : existing) {
            if (attachment.path("type").asText("").startsWith("video/")) {
                removed++;
                String source = attachment.path("source").asText("");
                if (!source.isBlank()) {
                    // The embedded copy, not the original in videos/ - that is left alone.
                    try {
                        Files.deleteIfExists(RESULTS.resolve(source));
                    } catch (IOException e) {
                        // A leftover file wastes disk; it does not affect the report.
                    }
                }
                continue;
            }
            kept.add(attachment);
        }
        if (removed > 0) {
            result.set("attachments", kept);
        }
        return removed;
    }

    /** Copies a file into allure-results under the name the report expects, and describes it. */
    private static ObjectNode copyIn(Path source, String name, String type, String extension)
            throws IOException {
        String target = UUID.randomUUID() + "-attachment." + extension;
        Files.copy(source, RESULTS.resolve(target), StandardCopyOption.REPLACE_EXISTING);

        ObjectNode node = JSON.createObjectNode();
        node.put("name", name);
        node.put("source", target);
        node.put("type", type);
        return node;
    }

    private static Path newestMatching(Path dir, String prefix, String suffix) throws IOException {
        if (!Files.isDirectory(dir)) {
            return null;
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files
                    .filter(p -> p.getFileName().toString().startsWith(prefix)
                            && p.getFileName().toString().endsWith(suffix))
                    .max(Comparator.comparingLong(p -> p.toFile().lastModified()))
                    .orElse(null);
        }
    }

}
