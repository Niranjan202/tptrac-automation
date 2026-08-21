package com.framework.report;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The per-test detail behind {@link RunSummary}: which tests failed, why, and how long the run
 * took.
 *
 * RunSummary answers "how many". This answers "which ones and what happened", which is what the
 * report email needs to lead with — a reader wants the failures, not a list of 225 passes.
 *
 * Read from the same {@code testng-results.xml} as RunSummary and the PDF, so all three tell the
 * same story. Configuration methods ({@code is-config="true"}) are skipped: a full run holds 480
 * of them and none is a test case.
 */
public final class RunDetails {

    private static final Logger log = LoggerFactory.getLogger(RunDetails.class);

    private static final Path RESULTS_XML =
            Path.of("target", "surefire-reports", "testng-results.xml");

    /** One executed test case. */
    public record TestCase(String module, String title, String method, String status,
                           long durationMs, String failureType, String failureMessage) {

        /** "1m 12s" / "24s" — the form the report shows. */
        public String duration() {
            long seconds = Math.round(durationMs / 1000.0);
            return seconds >= 60
                    ? (seconds / 60) + "m " + (seconds % 60) + "s"
                    : seconds + "s";
        }
    }

    private final List<TestCase> tests;
    private final long durationMs;
    private final String startedAt;

    private RunDetails(List<TestCase> tests, long durationMs, String startedAt) {
        this.tests = tests;
        this.durationMs = durationMs;
        this.startedAt = startedAt;
    }

    /** Reads the detail, or an empty set when the file is missing or unreadable. */
    public static RunDetails load() {
        try {
            if (!Files.exists(RESULTS_XML)) {
                return new RunDetails(List.of(), 0, "");
            }

            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            Document doc = factory.newDocumentBuilder().parse(RESULTS_XML.toFile());

            long duration = 0;
            String started = "";
            NodeList suites = doc.getElementsByTagName("suite");
            if (suites.getLength() > 0) {
                Element suite = (Element) suites.item(0);
                duration = parseLong(suite.getAttribute("duration-ms"));
                started = suite.getAttribute("started-at");
            }

            List<TestCase> tests = new ArrayList<>();
            NodeList classes = doc.getElementsByTagName("class");
            for (int i = 0; i < classes.getLength(); i++) {
                Element clazz = (Element) classes.item(i);
                String module = simpleName(clazz.getAttribute("name"));

                NodeList children = clazz.getChildNodes();
                for (int j = 0; j < children.getLength(); j++) {
                    Node child = children.item(j);
                    if (child.getNodeType() != Node.ELEMENT_NODE
                            || !"test-method".equals(child.getNodeName())) {
                        continue;
                    }
                    Element method = (Element) child;
                    if ("true".equals(method.getAttribute("is-config"))) {
                        continue;
                    }
                    // A SUPERSEDED RETRY ATTEMPT, not a test case. When RetryAnalyzer re-runs a
                    // test, TestNG keeps the abandoned first attempt in the file marked
                    // retried="true" and status="SKIP", alongside the real result. Counting it
                    // put two rows in the report reading "Skipped - not run because a test it
                    // depends on failed", for two tests that had in fact passed on retry.
                    if ("true".equals(method.getAttribute("retried"))) {
                        continue;
                    }

                    String description = method.getAttribute("description");
                    String name = method.getAttribute("name");

                    // The title comes from the SOURCE, not from this file. testng-results.xml
                    // froze whatever the description said when the run started, so a report
                    // regenerated after the titles were rewritten would still show the old ones.
                    tests.add(new TestCase(
                            module,
                            TestTitles.label(
                                    TestTitles.of(name,
                                            description == null || description.isBlank()
                                                    ? name : description),
                                    argumentsOf(method)),
                            name,
                            method.getAttribute("status"),
                            parseLong(method.getAttribute("duration-ms")),
                            firstText(method, "exception", "class"),
                            firstChildText(method, "message")));
                }
            }
            return new RunDetails(tests, duration, started);

        } catch (Exception e) {
            log.warn("Could not read the run detail ({}); the email falls back to totals only.",
                    e.getMessage());
            return new RunDetails(List.of(), 0, "");
        }
    }

    /** Every executed test case, in the order the suite ran them. */
    public List<TestCase> all() {
        return tests;
    }

    public List<TestCase> failed() {
        return tests.stream().filter(t -> "FAIL".equals(t.status())).toList();
    }

    public List<TestCase> skipped() {
        return tests.stream().filter(t -> "SKIP".equals(t.status())).toList();
    }

    public String startedAt() {
        return startedAt;
    }

    /**
     * When the run started, as "19/08/2026, 17:34:02".
     *
     * TestNG writes an ISO timestamp ("2026-08-19T13:33:10 IST"), which reads like machine output
     * in a document meant for people. The raw value is returned unchanged if it is not in the
     * shape expected, rather than risking an exception over a cosmetic detail.
     */
    public String executedAt() {
        if (startedAt == null || startedAt.length() < 19 || startedAt.charAt(10) != 'T') {
            return startedAt == null || startedAt.isBlank() ? "-" : startedAt;
        }
        String date = startedAt.substring(0, 10);
        String time = startedAt.substring(11, 19);
        return date.substring(8, 10) + "/" + date.substring(5, 7) + "/" + date.substring(0, 4)
                + ", " + time;
    }

    /** "1 hour 6 minutes" / "5 minute(s)" — for the header line. */
    public String duration() {
        long minutes = Math.round(durationMs / 60000.0);
        if (minutes < 60) {
            return minutes + " minute(s)";
        }
        long hours = minutes / 60;
        long rest = minutes % 60;
        return hours + "h " + rest + "m";
    }

    // ------------------------------------------------------------------

    /**
     * The arguments a data-driven test ran with, in declaration order.
     *
     * TestNG writes them as {@code <params><param index="0"><value>}, wrapping each value in a
     * CDATA block laid out over several lines, so the text is trimmed. A null argument is written
     * as an empty element and comes back as null, which the labelling treats as "no label".
     */
    private static List<String> argumentsOf(Element method) {
        NodeList paramSets = method.getElementsByTagName("params");
        if (paramSets.getLength() == 0) {
            return List.of();
        }
        NodeList params = ((Element) paramSets.item(0)).getElementsByTagName("param");
        String[] byIndex = new String[params.getLength()];

        for (int i = 0; i < params.getLength(); i++) {
            Element param = (Element) params.item(i);
            int index = (int) parseLong(param.getAttribute("index"));
            if (index < 0 || index >= byIndex.length) {
                continue;
            }
            NodeList values = param.getElementsByTagName("value");
            String text = values.getLength() == 0 ? null : values.item(0).getTextContent();
            byIndex[index] = text == null ? null : text.trim();
        }
        return Arrays.asList(byIndex);
    }

    private static String simpleName(String className) {
        int dot = className.lastIndexOf('.');
        return dot < 0 ? className : className.substring(dot + 1);
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** An attribute of the first child element with the given tag, or "". */
    private static String firstText(Element parent, String tag, String attribute) {
        NodeList found = parent.getElementsByTagName(tag);
        return found.getLength() == 0 ? "" : ((Element) found.item(0)).getAttribute(attribute);
    }

    /**
     * The text of the first child element with the given tag, trimmed to one readable line.
     *
     * TestNG stores the assertion text in a CDATA block that can run to several paragraphs; the
     * email needs the first sentence of it, not a stack trace.
     */
    private static String firstChildText(Element parent, String tag) {
        NodeList found = parent.getElementsByTagName(tag);
        if (found.getLength() == 0) {
            return "";
        }
        String text = found.item(0).getTextContent();
        if (text == null) {
            return "";
        }
        String flat = text.replaceAll("\\s+", " ").trim();
        return flat.length() > 400 ? flat.substring(0, 400) + "..." : flat;
    }
}
