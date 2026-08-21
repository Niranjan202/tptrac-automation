package com.framework.report;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Produces a single self-contained {@code index.html} Allure report.
 *
 * WHY THIS EXISTS: the normal Allure report is a directory whose index.html fetches its data
 * from sibling JSON files over XHR. Browsers block those requests on {@code file://} URLs, so
 * an emailed report opens completely blank — the data is present but unreachable. Allure's
 * {@code --single-file} mode inlines everything into one HTML file, which opens correctly
 * straight from an email attachment with no web server involved.
 *
 * The allure-maven plugin (2.12.0) has no equivalent option, but it does download the Allure
 * command line into {@code .allure/}. This drives that CLI directly.
 */
public final class AllureSingleFileGenerator {

    private static final Logger log = LoggerFactory.getLogger(AllureSingleFileGenerator.class);

    private static final Path ALLURE_HOME = Path.of(".allure");
    private static final Path RESULTS_DIR = Path.of("target", "allure-results");
    private static final Path OUTPUT_DIR = Path.of("target", "allure-single");

    private static final int TIMEOUT_SECONDS = 180;

    private AllureSingleFileGenerator() {
    }

    /**
     * Generates the single-file report.
     *
     * @return the generated index.html, or null when it could not be produced — the caller
     *         falls back to zipping the directory report rather than sending nothing.
     */
    public static Path generate() {
        // Evidence and titles are attached to the results BEFORE the CLI reads them; doing it
        // afterwards would mean editing an 8 MB base64 bundle.
        AllureResultsEnhancer.enhance();

        Path cli = findCli();
        if (cli == null) {
            log.warn("Allure CLI not found under {}. Run 'mvn allure:report' once so the plugin "
                    + "downloads it. Falling back to the zipped directory report.", ALLURE_HOME);
            return null;
        }
        if (!Files.isDirectory(RESULTS_DIR)) {
            log.warn("No Allure results at {} — nothing to generate.", RESULTS_DIR);
            return null;
        }

        List<String> command = new ArrayList<>(List.of(
                cli.toAbsolutePath().toString(),
                "generate", RESULTS_DIR.toString(),
                "-o", OUTPUT_DIR.toString(),
                "--single-file",
                "--clean"));

        try {
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .start();

            String output = new String(process.getInputStream().readAllBytes());

            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                log.warn("Allure report generation timed out after {}s.", TIMEOUT_SECONDS);
                return null;
            }
            if (process.exitValue() != 0) {
                log.warn("Allure CLI exited with {}: {}", process.exitValue(), output.trim());
                return null;
            }

            Path report = OUTPUT_DIR.resolve("index.html");
            if (!Files.exists(report)) {
                log.warn("Allure CLI reported success but {} does not exist.", report);
                return null;
            }
            rebrand(report);

            log.info("Single-file report generated: {} ({} KB)",
                    report, Files.size(report) / 1024);
            return report;

        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("Could not run the Allure CLI: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Locates the CLI launcher inside {@code .allure/allure-*\/bin}.
     *
     * The version directory is discovered rather than hardcoded, so bumping
     * {@code allure.version} in pom.xml does not silently break the email attachment.
     */
    private static Path findCli() {
        if (!Files.isDirectory(ALLURE_HOME)) {
            return null;
        }
        boolean windows = System.getProperty("os.name", "")
                .toLowerCase(Locale.ROOT).contains("win");
        String launcher = windows ? "allure.bat" : "allure";

        try (Stream<Path> installs = Files.list(ALLURE_HOME)) {
            return installs
                    .filter(Files::isDirectory)
                    .map(dir -> dir.resolve("bin").resolve(launcher))
                    .filter(Files::isRegularFile)
                    .findFirst()
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    /** What the report calls itself once it has been rebranded. */
    private static final String REPORT_NAME = "TPTrac Test Report";

    /** The product logo shown in place of Allure's, packaged with the framework. */
    private static final String LOGO_RESOURCE = "/report/tptrac-logo.png";

    /**
     * Puts the TPTrac logo in the top-left of the report, where Allure draws its own.
     *
     * The logo is EMBEDDED as a data URI rather than linked. The report is a single file sent as
     * an email attachment and opened from disk, so any external reference — including one to the
     * application's own asset URL — would resolve to nothing for a reader outside the network,
     * leaving an empty corner.
     *
     * It is kept as a resource file, not pasted into this class as base64, so replacing the logo
     * means dropping in a new PNG and nothing else.
     *
     * Returns an empty string if the resource is missing: the report keeps Allure's own logo,
     * which is a far better outcome than failing to produce a report over branding.
     */
    private static String logoStyle() {
        byte[] logo;
        try (var in = AllureSingleFileGenerator.class.getResourceAsStream(LOGO_RESOURCE)) {
            if (in == null) {
                log.warn("Logo {} not on the classpath; the report keeps the default branding.",
                        LOGO_RESOURCE);
                return "";
            }
            logo = in.readAllBytes();
        } catch (IOException e) {
            log.warn("Could not read the logo ({}); the report keeps the default branding.",
                    e.getMessage());
            return "";
        }

        String dataUri = "data:image/png;base64,"
                + java.util.Base64.getEncoder().encodeToString(logo);

        return """
                <style>
                /* Allure's circular logo. It is NOT an <img> or an <svg> element — it is a
                   background-image on the brand link itself, an inline SVG data URI. Hiding
                   svg/img therefore did nothing and the circle kept rendering under the new
                   logo; only clearing the background removes it. */
                .side-nav__brand {
                  background-image: none !important;
                }
                .side-nav__brand svg,
                .side-nav__brand img {
                  display: none !important;
                }
                /* The logo is painted as a background on a generated box, because the brand area
                   is Allure's markup and inserting an <img> into it would be undone on the next
                   re-render. A background survives that. */
                .side-nav__brand::before {
                  content: "" !important;
                  display: block !important;
                  /* Sized to fill the width of the navigation rail. The logo is wide and short,
                     so height follows from its aspect ratio via background-size: contain. */
                  width: 176px !important;
                  height: 62px !important;
                  background-image: url("%s") !important;
                  background-repeat: no-repeat !important;
                  background-position: left center !important;
                  background-size: contain !important;
                }
                /* Logo above, title below, both starting at the same left edge. */
                .side-nav__brand {
                  flex-direction: column !important;
                  align-items: flex-start !important;
                  justify-content: flex-start !important;
                  gap: 8px !important;
                  padding: 14px 12px !important;
                  text-align: left !important;
                }
                /* Clears the offset that was there to dodge Allure's painted logo. That logo is
                   gone now, so the text sits directly under the new one. */
                .side-nav__brand-text {
                  margin-left: 0 !important;
                }
                </style>
                """.formatted(dataUri);
    }

    /**
     * Replaces the tool's own branding in the generated report with the product's.
     *
     * ONLY THE TITLE CAN BE CHANGED HERE, and it is worth knowing why. The single-file report
     * is an 8 MB shell whose JavaScript bundle AND whose test data are both embedded as
     * base64 {@code data:} URIs. Searching the file confirms it: "Allure Report" appears
     * exactly once — in the {@code <title>} — while the sidebar branding and every class name
     * shown in the Suites tree appear zero times, because they live inside those encoded blobs.
     *
     * So a text replacement can rebrand the browser tab and nothing else. Decoding, rewriting
     * and re-encoding the bundle would be fragile and would break on the next Allure upgrade;
     * the sidebar logo is Allure's own product branding. Changing the class names shown in the
     * report is a different job entirely — they are the Java package names, and renaming the
     * packages is what actually changes them.
     *
     * Failure here is logged, never fatal: a report branded with the wrong name is still a
     * perfectly good report, and losing it over cosmetics would be a poor trade.
     */
    private static void rebrand(Path report) {
        try {
            String html = Files.readString(report);
            String rebranded = html.replace("</body>", logoStyle() + REBRAND_SCRIPT + "</body>");

            if (rebranded.equals(html)) {
                log.warn("Could not rebrand the report: no </body> to attach to.");
                return;
            }
            Files.writeString(report, rebranded);

        } catch (IOException e) {
            log.warn("Could not rebrand the report at {} ({}); it keeps the default branding.",
                    report, e.getMessage());
        }
    }

    /**
     * Rewrites the branding in the rendered page, after the report has drawn itself.
     *
     * Editing the HTML text cannot do this. The single-file report is a shell whose JavaScript
     * bundle and whose test data are both embedded as base64 {@code data:} URIs, so the only
     * plain-text occurrence of "Allure Report" is the {@code <title>} — and the bundle sets
     * {@code document.title} itself once it boots, overwriting any static change. The sidebar
     * wordmark and every class name in the Suites tree never appear as text at all.
     *
     * So the rebrand runs in the browser instead, against the DOM the report has produced:
     *
     *   - the tab title, reapplied because the app overwrites it;
     *   - the "Allure" wordmark and the "ALLURE REPORT" heading;
     *   - the {@code com.framework.tests} package prefix shown against every suite, rewritten
     *     to {@code com.tptrac.tests}.
     *
     * A MutationObserver keeps it applied: the report is a single-page application that
     * re-renders as the reader moves between Overview, Suites and Graphs, and a one-shot pass
     * would be undone the moment they clicked anything. The observer is disconnected while this
     * makes its own edits, or it would retrigger itself endlessly.
     */
    private static final String REBRAND_SCRIPT = """
            <style>
            /* The sidebar brand is sized for the single word "Allure". The replacement is three
               words, so it wrapped onto three lines and pushed the logo out of place. These
               rules lay it out along the top-left instead: the logo and the text on one row,
               the text left-aligned and allowed to wrap only between words, at a size that
               fits the rail. Scoped to the brand element alone so nothing else shifts. */
            .side-nav__brand {
              display: flex !important;
              align-items: center !important;
              justify-content: flex-start !important;
              gap: 8px !important;
              padding: 12px 10px !important;
              text-align: left !important;
            }
            .side-nav__brand-text {
              text-align: left !important;
              font-size: 14px !important;
              line-height: 1.2 !important;
              white-space: normal !important;
              word-break: keep-all !important;
              max-width: 150px !important;
              /* No left offset. There used to be one here to clear Allure's painted logo, but
                 that logo is removed now and the product logo sits ABOVE the text rather than
                 beside it — so any indent just knocked the text out of line with the logo. */
              margin-left: 0 !important;
            }
            .side-nav__brand svg,
            .side-nav__brand img {
              flex: 0 0 auto !important;
            }

            /* Failure evidence. Allure sizes an attached video and screenshot to a small inline
               preview, which is useless for reading an error message or seeing which control was
               clicked — the whole reason the evidence is there. These give the media the full
               width of the attachment panel, capped so a tall screenshot still fits on screen.
               The video keeps its controls, so the reader can still go true full-screen from the
               player itself. */
            .attachment__media,
            .attachment video,
            .attachment-row video {
              width: 100% !important;
              height: auto !important;
              max-height: 80vh !important;
              display: block !important;
              background: #000 !important;
            }

            /* Screenshots fit DOWN to the panel but are never stretched UP. A capture from a
               1920x1080 run is larger than the panel and scales to fit; forcing width:100% on
               an older, smaller capture would only blow it up into a blurry mess without
               revealing a single extra pixel. */
            .attachment img,
            .attachment-row img {
              max-width: 100% !important;
              height: auto !important;
              max-height: 80vh !important;
              display: block !important;
            }

            /* The "#16", "#1", "#3" badge in front of every test in the Suites tree. It is the
               order the test RAN in, not its TC number, so it reads as a broken sequence when
               the two differ — and it tells a report reader nothing they want to know. Hidden
               rather than renumbered: the value is Allure's own and cannot be set from here. */
            .node__order {
              display: none !important;
            }
            </style>
            <script>
            (function () {
              var NAME = "TPTrac Test Report";
              var RULES = [
                [/Allure Report/gi, NAME],
                [/\\bAllure\\b/g, NAME],
                [/com\\.framework\\.tests/g, "com.tptrac.tests"]
              ];

              function rewrite(root) {
                var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null);
                var node, changed = [];
                while ((node = walker.nextNode())) {
                  var text = node.nodeValue;
                  if (!text || !text.trim()) continue;
                  var next = text;
                  for (var i = 0; i < RULES.length; i++) {
                    next = next.replace(RULES[i][0], RULES[i][1]);
                  }
                  if (next !== text) changed.push([node, next]);
                }
                for (var j = 0; j < changed.length; j++) {
                  changed[j][0].nodeValue = changed[j][1];
                }
                return changed.length;
              }

              var observer = new MutationObserver(function () { apply(); });

              function apply() {
                // Disconnected while editing: our own writes are mutations too, and observing
                // them would loop forever.
                observer.disconnect();
                try {
                  if (document.title !== NAME) document.title = NAME;
                  rewrite(document.body);
                } finally {
                  observer.observe(document.body, {
                    childList: true, subtree: true, characterData: true
                  });
                }
              }

              function start() {
                apply();
                // The report renders asynchronously after load; a few early passes catch the
                // first paint without waiting on the observer alone.
                var tries = 0;
                var timer = setInterval(function () {
                  apply();
                  if (++tries > 20) clearInterval(timer);
                }, 250);
              }

              if (document.readyState === "loading") {
                document.addEventListener("DOMContentLoaded", start);
              } else {
                start();
              }
            })();
            </script>
            """;
}
