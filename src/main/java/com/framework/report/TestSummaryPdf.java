package com.framework.report;

import com.framework.utils.ConfigReader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Color;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The run as a printable PDF, attached to the report email beside the HTML report.
 *
 * WHY IT EXISTS: the Allure report is ~12 MB of interactive detail — the right thing for
 * investigating a failure, the wrong thing for answering "did it pass?" on a phone or forwarding
 * to someone who will not install anything. This is a document that opens anywhere and prints.
 *
 * It follows the agreed house layout: a title banner, a run strip, the headline table, then every
 * executed test case with what it checked and how the application behaved.
 *
 * FIGURES COME FROM testng-results.xml via {@link RunSummary} and {@link RunDetails}, the same
 * source the email body and the HTML report use, so the three can never disagree. Configuration
 * methods are excluded there — a full run holds 480 of them and none is a test case.
 */
public final class TestSummaryPdf {

    private static final Logger log = LoggerFactory.getLogger(TestSummaryPdf.class);

    private static final Path OUTPUT = Path.of("target", "TPTrac-Test-Summary.pdf");

    private static final String APP = "TPTrac";

    // House colours, matching the email banner.
    private static final Color NAVY = new Color(0x1F, 0x4E, 0x79);
    private static final Color GREEN = new Color(0x1A, 0x7F, 0x37);
    private static final Color RED = new Color(0xB4, 0x23, 0x18);
    private static final Color AMBER = new Color(0xB5, 0x47, 0x08);
    private static final Color GREY_TEXT = new Color(0x44, 0x4D, 0x56);
    private static final Color RULE = new Color(0xD6, 0xDD, 0xE6);
    private static final Color STRIP = new Color(0xF2, 0xF5, 0xF9);
    private static final Color ALERT = new Color(0xFD, 0xEC, 0xEA);
    private static final Color BAND = new Color(0xE8, 0xEE, 0xF5);

    private static final float MARGIN = 40;
    private static final float PAGE_W = PDRectangle.A4.getWidth();
    private static final float PAGE_H = PDRectangle.A4.getHeight();
    private static final float CONTENT_W = PAGE_W - MARGIN * 2;

    /** Test Case Name | What Was Checked | Result | Application Behaviour. */
    private static final float[] COLS = {58, 232, 52, CONTENT_W - 58 - 232 - 52};

    private TestSummaryPdf() {
    }

    /** One module's figures — a test class, as the suite is organised. */
    public record Module(String name, int total, int passed, int failed, int skipped) {
    }

    /**
     * Writes the PDF and returns it, or null if it could not be produced.
     *
     * Never throws: a missing PDF must not cost the recipient the HTML report or the email.
     */
    public static Path generate(RunSummary summary, RunDetails details) {
        try {
            return new Writer(summary, details).write();
        } catch (Exception e) {
            log.warn("Could not build the PDF summary ({}); the email goes out without it.",
                    e.getMessage());
            return null;
        }
    }

    // ------------------------------------------------------------------

    /**
     * Draws the document.
     *
     * A small class rather than a pile of static methods because laying out a paginated PDF is
     * inherently stateful — the current page, the current stream and the current y all move
     * together, and a new page has to be opened from the middle of a table without the caller
     * having to think about it.
     */
    private static final class Writer {

        private final RunSummary summary;
        private final RunDetails details;

        private PDDocument doc;
        private PDPageContentStream out;
        private float y;

        Writer(RunSummary summary, RunDetails details) {
            this.summary = summary;
            this.details = details;
        }

        Path write() throws IOException {
            try (PDDocument document = new PDDocument()) {
                doc = document;
                newPage();

                banner();
                runStrip();
                summarySection();
                executionSection();

                out.close();
                if (OUTPUT.getParent() != null) {
                    Files.createDirectories(OUTPUT.getParent());
                }
                doc.save(OUTPUT.toFile());
                log.info("PDF written: {} ({} test case(s), {} page(s))",
                        OUTPUT, details.all().size(), doc.getNumberOfPages());
                return OUTPUT;
            }
        }

        // -------------------------------------------------------------- page 1

        /** The title banner: white on navy, full content width. */
        private void banner() throws IOException {
            float height = 58;
            fill(MARGIN, y - height, CONTENT_W, height, NAVY);
            write(MARGIN + 16, y - 24, PDType1Font.HELVETICA_BOLD, 17, Color.WHITE,
                    APP + " Test Execution Report");
            write(MARGIN + 16, y - 42, PDType1Font.HELVETICA, 9.5f, new Color(0xD5, 0xE2, 0xF0),
                    "Application health and test execution summary");
            y -= height;
        }

        /** Environment / executed / duration, on a tinted strip under the banner. */
        private void runStrip() throws IOException {
            float height = 24;
            fill(MARGIN, y - height, CONTENT_W, height, STRIP);

            float x = MARGIN + 16;
            x = pair(x, y - 16, "Environment: ", ConfigReader.getEnv().toUpperCase());
            x = pair(x, y - 16, "   .   Executed: ", details.executedAt());
            pair(x, y - 16, "   .   Duration: ", details.duration());

            y -= height + 22;
        }

        /** Bold label followed by its value; returns the x to carry on from. */
        private float pair(float x, float baseline, String label, String value)
                throws IOException {
            write(x, baseline, PDType1Font.HELVETICA_BOLD, 9, GREY_TEXT, label);
            x += width(PDType1Font.HELVETICA_BOLD, 9, label);
            write(x, baseline, PDType1Font.HELVETICA, 9, GREY_TEXT, value);
            return x + width(PDType1Font.HELVETICA, 9, value);
        }

        /** "1. TPTrac Application Test Summary" — the headline figures. */
        private void summarySection() throws IOException {
            sectionHeading("1. " + APP + " Application Test Summary");

            float valueX = MARGIN + CONTENT_W - 12;
            tableHeader(APP + " Application Test Summary", "Result");

            figure("Total Test Cases", String.valueOf(summary.total()), Color.BLACK, valueX);
            figure("Passed", String.valueOf(summary.passed()), GREEN, valueX);
            figure("Failed", String.valueOf(summary.failed()),
                    summary.failed() > 0 ? RED : Color.BLACK, valueX);
            figure("Skipped", String.valueOf(summary.skipped()),
                    summary.skipped() > 0 ? AMBER : Color.BLACK, valueX);
            figure("Pass Percentage", passRate(), Color.BLACK, valueX);

            // The verdict row, tinted when there is something to answer for.
            float height = 22;
            boolean clean = summary.isSuccessful();
            fill(MARGIN, y - height, CONTENT_W, height, clean ? STRIP : ALERT);
            write(MARGIN + 12, y - 15, PDType1Font.HELVETICA_BOLD, 10, Color.BLACK,
                    "Overall Application Status");
            writeRight(valueX, y - 15, PDType1Font.HELVETICA_BOLD, 10,
                    clean ? GREEN : RED,
                    clean ? "All Tests Passed" : "Has Critical Issues");
            y -= height;

            y -= 14;
            write(MARGIN, y, PDType1Font.HELVETICA_OBLIQUE, 9, GREY_TEXT, verdictNote());
            y -= 24;
        }

        private String verdictNote() {
            if (summary.failed() > 0) {
                return "Core functionality failed. This needs attention before release.";
            }
            if (summary.skipped() > 0) {
                return "No failures, but some test cases did not run and remain unverified.";
            }
            return "All test cases passed. No issues were found in this run.";
        }

        /** The navy header bar of the headline table: a caption on the left, "Result" right. */
        private void tableHeader(String caption, String rightHeading) throws IOException {
            float height = 22;
            fill(MARGIN, y - height, CONTENT_W, height, NAVY);
            write(MARGIN + 12, y - 15, PDType1Font.HELVETICA_BOLD, 10, Color.WHITE, caption);
            writeRight(MARGIN + CONTENT_W - 12, y - 15, PDType1Font.HELVETICA_BOLD, 10,
                    Color.WHITE, rightHeading);
            y -= height;
        }

        /** One label/value line of the headline table. */
        private void figure(String label, String value, Color colour, float valueX)
                throws IOException {
            float height = 20;
            rule(y - height);
            write(MARGIN + 12, y - 14, PDType1Font.HELVETICA, 10, Color.BLACK, label);
            writeRight(valueX, y - 14, PDType1Font.HELVETICA_BOLD, 10, colour, value);
            y -= height;
        }

        // -------------------------------------------------------------- page 2+

        /**
         * "2. Test Case Execution Results" — every executed case, grouped by module.
         *
         * ALL of them, passed and failed alike. The email deliberately shows failures only, to
         * keep it short; this document is the full record behind it, so a reader can confirm
         * what was covered rather than only what went wrong.
         */
        private void executionSection() throws IOException {
            List<RunDetails.TestCase> tests = details.all();
            if (tests.isEmpty()) {
                return;
            }

            space(80);
            sectionHeading("2. Test Case Execution Results");
            write(MARGIN, y, PDType1Font.HELVETICA, 9, GREY_TEXT,
                    "What was tested, what the application did, and whether it worked.");
            y -= 18;
            resultsHeader();

            for (Map.Entry<String, List<RunDetails.TestCase>> module : byModule(tests).entrySet()) {
                space(46);
                moduleBand(module.getKey(), module.getValue());
                for (RunDetails.TestCase test : module.getValue()) {
                    resultRow(test);
                }
            }
        }

        /** Module name plus its tally, as a band across the table. */
        private void moduleBand(String module, List<RunDetails.TestCase> tests) throws IOException {
            long passed = tests.stream().filter(t -> "PASS".equals(t.status())).count();
            long failed = tests.stream().filter(t -> "FAIL".equals(t.status())).count();
            long skipped = tests.stream().filter(t -> "SKIP".equals(t.status())).count();

            float height = 18;
            fill(MARGIN, y - height, CONTENT_W, height, BAND);
            write(MARGIN + 8, y - 13, PDType1Font.HELVETICA_BOLD, 9.5f, NAVY, module);
            writeRight(MARGIN + CONTENT_W - 8, y - 13, PDType1Font.HELVETICA, 8.5f, GREY_TEXT,
                    tests.size() + " test case(s)   .   " + passed + " passed   .   "
                            + failed + " failed   .   " + skipped + " skipped");
            y -= height;
        }

        /** One test case: id, what it checked, result, and how the application behaved. */
        private void resultRow(RunDetails.TestCase test) throws IOException {
            String id = testId(test.title());
            List<String> checked = wrap(withoutId(test.title()), PDType1Font.HELVETICA, 8.5f,
                    COLS[1] - 10);
            List<String> behaviour = wrap(behaviourOf(test), PDType1Font.HELVETICA, 8.5f,
                    COLS[3] - 10);

            float height = Math.max(18, Math.max(checked.size(), behaviour.size()) * 10.5f + 8);
            space(height + 4);

            float top = y;
            float x = MARGIN;
            write(x + 6, top - 13, PDType1Font.HELVETICA_BOLD, 8.5f, Color.BLACK, id);

            x += COLS[0];
            lines(x + 5, top - 13, checked, PDType1Font.HELVETICA, 8.5f, Color.BLACK);

            x += COLS[1];
            write(x + 5, top - 13, PDType1Font.HELVETICA_BOLD, 8.5f, resultColour(test.status()),
                    resultWord(test.status()));

            x += COLS[2];
            lines(x + 5, top - 13, behaviour, PDType1Font.HELVETICA, 8.5f, GREY_TEXT);

            y -= height;
            rule(y);
        }

        /**
         * What the application did, in the reader's terms.
         *
         * A passing test gets a plain statement rather than the assertion text — the interesting
         * case is the failure, and that gets the actual message, trimmed to fit.
         */
        private String behaviourOf(RunDetails.TestCase test) {
            return switch (test.status()) {
                case "PASS" -> "Behaved as expected. Took " + test.duration() + ".";
                case "SKIP" -> "Not run. A test case it depends on did not pass.";
                default -> {
                    String why = test.failureMessage().isBlank()
                            ? test.failureType() : test.failureMessage();
                    yield why.isBlank() ? "Failed without a reported reason." : trim(why, 260);
                }
            };
        }

        private String resultWord(String status) {
            return switch (status) {
                case "PASS" -> "Passed";
                case "FAIL" -> "Failed";
                case "SKIP" -> "Skipped";
                default -> status;
            };
        }

        private Color resultColour(String status) {
            return switch (status) {
                case "PASS" -> GREEN;
                case "FAIL" -> RED;
                case "SKIP" -> AMBER;
                default -> Color.BLACK;
            };
        }

        private void resultsHeader() throws IOException {
            float height = 20;
            fill(MARGIN, y - height, CONTENT_W, height, NAVY);
            float x = MARGIN;
            String[] heads = {"Test Case", "What Was Checked", "Result", "Application Behaviour"};
            for (int i = 0; i < heads.length; i++) {
                write(x + (i == 0 ? 6 : 5), y - 14, PDType1Font.HELVETICA_BOLD, 9,
                        Color.WHITE, heads[i]);
                x += COLS[i];
            }
            y -= height;
        }

        /** Groups the run by module, keeping the order the suite ran them in. */
        private Map<String, List<RunDetails.TestCase>> byModule(List<RunDetails.TestCase> tests) {
            Map<String, List<RunDetails.TestCase>> grouped = new LinkedHashMap<>();
            for (RunDetails.TestCase test : tests) {
                grouped.computeIfAbsent(test.module(), k -> new ArrayList<>()).add(test);
            }
            return grouped;
        }

        // -------------------------------------------------------------- drawing

        private void sectionHeading(String title) throws IOException {
            write(MARGIN, y, PDType1Font.HELVETICA_BOLD, 13, NAVY, title);
            y -= 6;
            fill(MARGIN, y, CONTENT_W, 1.6f, NAVY);
            y -= 16;
        }

        /** Starts a new page when the next block will not fit on this one. */
        private void space(float needed) throws IOException {
            if (y - needed < MARGIN + 24) {
                out.close();
                newPage();
                resultsHeader();
            }
        }

        private void newPage() throws IOException {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            out = new PDPageContentStream(doc, page);
            y = PAGE_H - MARGIN;
        }

        private void fill(float x, float bottom, float w, float h, Color colour)
                throws IOException {
            out.setNonStrokingColor(colour);
            out.addRect(x, bottom, w, h);
            out.fill();
            out.setNonStrokingColor(Color.BLACK);
        }

        private void rule(float atY) throws IOException {
            fill(MARGIN, atY, CONTENT_W, 0.5f, RULE);
        }

        private void write(float x, float baseline, PDType1Font font, float size, Color colour,
                           String value) throws IOException {
            out.beginText();
            out.setFont(font, size);
            out.setNonStrokingColor(colour);
            out.newLineAtOffset(x, baseline);
            out.showText(sanitise(value));
            out.endText();
            out.setNonStrokingColor(Color.BLACK);
        }

        private void writeRight(float rightEdge, float baseline, PDType1Font font, float size,
                                Color colour, String value) throws IOException {
            write(rightEdge - width(font, size, sanitise(value)), baseline, font, size,
                    colour, value);
        }

        private void lines(float x, float baseline, List<String> values, PDType1Font font,
                           float size, Color colour) throws IOException {
            float at = baseline;
            for (String value : values) {
                write(x, at, font, size, colour, value);
                at -= 10.5f;
            }
        }

        // -------------------------------------------------------------- text

        /** Splits text to fit a column, breaking on spaces. */
        private List<String> wrap(String value, PDType1Font font, float size, float maxWidth) {
            List<String> lines = new ArrayList<>();
            String clean = sanitise(value).replaceAll("\\s+", " ").trim();
            if (clean.isEmpty()) {
                return List.of("");
            }
            StringBuilder line = new StringBuilder();
            for (String word : clean.split(" ")) {
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (width(font, size, candidate) <= maxWidth) {
                    line = new StringBuilder(candidate);
                    continue;
                }
                if (!line.isEmpty()) {
                    lines.add(line.toString());
                }
                // A single word too wide for the column (a URL, a long identifier) is cut
                // rather than allowed to run past the column and over its neighbour.
                line = new StringBuilder(width(font, size, word) > maxWidth
                        ? cutToWidth(word, font, size, maxWidth) : word);
            }
            if (!line.isEmpty()) {
                lines.add(line.toString());
            }
            return lines;
        }

        private String cutToWidth(String word, PDType1Font font, float size, float maxWidth) {
            String cut = word;
            while (cut.length() > 1 && width(font, size, cut) > maxWidth) {
                cut = cut.substring(0, cut.length() - 1);
            }
            return cut;
        }

        /** "99.56%" — one figure, so the email and the PDF quote the same number. */
        private String passRate() {
            return summary.total() == 0
                    ? "-"
                    : String.format("%.2f%%", (summary.passed() * 100.0) / summary.total());
        }

        private float width(PDType1Font font, float size, String value) {
            try {
                return font.getStringWidth(sanitise(value)) / 1000 * size;
            } catch (IOException e) {
                return value.length() * size * 0.5f;
            }
        }
    }

    // ------------------------------------------------------------------

    /** "TC10" from "TC10 - Verify that ...", or "-" when the title carries no id. */
    private static String testId(String title) {
        int dash = title.indexOf(" - ");
        return dash > 0 && dash <= 8 ? title.substring(0, dash) : "-";
    }

    /** The title without its "TCnn - " prefix; the id has its own column. */
    private static String withoutId(String title) {
        int dash = title.indexOf(" - ");
        return dash > 0 && dash <= 8 ? title.substring(dash + 3) : title;
    }

    private static String trim(String value, int max) {
        String flat = value.replaceAll("\\s+", " ").trim();
        return flat.length() <= max ? flat : flat.substring(0, max - 3) + "...";
    }

    /**
     * Drops anything the standard PDF fonts cannot draw.
     *
     * PDFBox throws on an unencodable character rather than substituting one, so a single stray
     * symbol in a failure message would lose the whole attachment. Losing one glyph is the
     * better trade.
     */
    private static String sanitise(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("[^\\x20-\\x7E]", "");
    }
}
