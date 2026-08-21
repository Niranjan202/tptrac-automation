package com.framework.report;

import com.framework.utils.ConfigReader;
import jakarta.activation.DataHandler;
import jakarta.activation.FileDataSource;
import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Properties;

/**
 * Emails the Allure report once a run has finished.
 *
 * Invoked from {@link #main} so it runs as a build step AFTER the Allure HTML has been
 * generated — a TestNG listener would fire while the report directory is still empty.
 *
 * Failure to send never fails the build. A delivery problem is an infrastructure issue and
 * must not turn a green test run red, or a broken relay would look like a product defect.
 * Problems are logged loudly instead.
 */
public final class EmailReportSender {

    private static final Logger log = LoggerFactory.getLogger(EmailReportSender.class);

    /** Where allure-maven writes the generated HTML report. */
    private static final Path REPORT_DIR = Path.of("target", "site", "allure-maven-plugin");
    private static final Path ZIP_OUTPUT = Path.of("target", "allure-report.zip");

    private EmailReportSender() {
    }

    /** Build-step entry point. Always exits 0 so a mail failure cannot break the build. */
    public static void main(String[] args) {
        // Runs after allure:report, which is the only moment the new history exists.
        // Carrying it outside target/ is what gives the next run a trend to plot.
        AllureHistory.save();
        try {
            send();
        } catch (RuntimeException e) {
            log.error("Could not email the Allure report. The test results themselves are "
                    + "unaffected — see target/site/allure-maven-plugin. Cause: {}", e.getMessage(), e);
        }
    }

    public static void send() {
        if (!ConfigReader.isEmailEnabled()) {
            log.info("Report email is disabled (email.enabled=false). "
                    + "Set email.enabled=true plus the email.smtp.* settings to turn it on.");
            return;
        }

        RunSummary summary = RunSummary.load();
        Path attachment = packageReport();
        // The one-page summary. Built before the message so a failure here costs the attachment
        // and nothing else — the HTML report and the email itself still go out.
        RunDetails details = RunDetails.load();
        Path pdfSummary = TestSummaryPdf.generate(summary, details);

        try {
            Session session = createSession();
            MimeMessage message = new MimeMessage(session);

            message.setFrom(new InternetAddress(ConfigReader.getEmailFrom()));
            message.setRecipients(Message.RecipientType.TO,
                    InternetAddress.parse(ConfigReader.getEmailTo()));

            String cc = ConfigReader.getEmailCc();
            if (cc != null && !cc.isBlank()) {
                message.setRecipients(Message.RecipientType.CC, InternetAddress.parse(cc));
            }

            message.setSubject(buildSubject(summary));

            MimeMultipart body = new MimeMultipart();
            body.addBodyPart(htmlPart(summary, details));
            // The PDF goes first: it is the page most recipients actually need, and the 8 MB
            // HTML report below it is for whoever is investigating a failure.
            if (pdfSummary != null) {
                body.addBodyPart(pdfPart(pdfSummary));
            }
            if (attachment != null) {
                body.addBodyPart(attachmentPart(attachment));
            }
            message.setContent(body);

            Transport.send(message);

            log.info("Allure report emailed to {}{}", ConfigReader.getEmailTo(),
                    cc.isBlank() ? "" : " (cc " + cc + ")");
        } catch (Exception e) {
            throw new IllegalStateException("Sending the report email failed: " + e.getMessage(), e);
        }
    }

    private static Session createSession() {
        Properties props = new Properties();
        props.put("mail.smtp.host", ConfigReader.getSmtpHost());
        props.put("mail.smtp.port", String.valueOf(ConfigReader.getSmtpPort()));
        props.put("mail.smtp.auth", String.valueOf(ConfigReader.isSmtpAuthEnabled()));
        props.put("mail.smtp.starttls.enable", String.valueOf(ConfigReader.isSmtpStartTlsEnabled()));
        // Port 465 is implicit TLS rather than STARTTLS.
        if (ConfigReader.getSmtpPort() == 465) {
            props.put("mail.smtp.ssl.enable", "true");
        }

        if (!ConfigReader.isSmtpAuthEnabled()) {
            return Session.getInstance(props);
        }
        return Session.getInstance(props, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(
                        ConfigReader.getEmailUsername(), ConfigReader.getEmailPassword());
            }
        });
    }

    /**
     * "TPTrac Test Execution Report - QA - 224/225 passed, 1 failed - Has Critical Issues".
     *
     * The outcome is in the subject line on purpose: most recipients decide whether to open the
     * mail at all from this, and a timestamp alone tells them nothing.
     */
    private static String buildSubject(RunSummary summary) {
        String outcome = summary.failed() > 0
                ? ", " + summary.failed() + " failed - Has Critical Issues"
                : " - All Passed";
        return "%s - %s - %d/%d passed%s".formatted(
                ConfigReader.getEmailSubjectPrefix(),
                ConfigReader.getEnv().toUpperCase(java.util.Locale.ROOT),
                summary.passed(),
                summary.total(),
                outcome);
    }

    /**
     * The report email body.
     *
     * Laid out the way a reader consumes it: the verdict first, then the numbers, then the
     * failures in detail. It deliberately does NOT list the passing tests — a full run has more
     * than two hundred, and a wall of green buries the one thing the reader needs. The attached
     * HTML report carries every test for whoever is investigating.
     *
     * Inline styles throughout, because mail clients strip &lt;style&gt; blocks.
     */
    private static MimeBodyPart htmlPart(RunSummary summary, RunDetails details) throws Exception {
        MimeBodyPart part = new MimeBodyPart();

        boolean healthy = summary.failed() == 0;
        String verdict = healthy ? "All Tests Passed" : "Has Critical Issues";
        String verdictColour = healthy ? "#1a7f37" : "#b42318";
        String note = healthy
                ? "All test cases passed. No action required."
                : "Core functionality failed. This needs attention before release.";

        String executed = details.startedAt().isBlank()
                ? LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy, HH:mm:ss"))
                : details.executedAt();

        String html = """
                <div style="font-family:Segoe UI,Arial,sans-serif;font-size:14px;color:#222">

                  <div style="background:#1f4e79;color:#fff;padding:18px 22px">
                    <div style="font-size:22px;font-weight:600">TPTrac Test Execution Report</div>
                    <div style="font-size:13px;opacity:.85;margin-top:4px">
                      Application health and test execution summary</div>
                  </div>

                  <div style="background:#eef2f7;padding:10px 22px;font-size:13px">
                    <b>Environment:</b> %s &nbsp;&middot;&nbsp;
                    <b>Browser:</b> %s &nbsp;&middot;&nbsp;
                    <b>Executed:</b> %s &nbsp;&middot;&nbsp;
                    <b>Duration:</b> %s
                  </div>

                  <h3 style="border-bottom:2px solid #1f4e79;padding-bottom:6px;margin-top:26px">
                    1. TPTrac Application Test Summary</h3>
                  <table cellspacing="0" cellpadding="9" style="border-collapse:collapse;min-width:420px">
                    <tr style="background:#1f4e79;color:#fff">
                      <th align="left">TPTrac Application Test Summary</th><th align="right">Result</th>
                    </tr>
                    %s
                  </table>
                  <p style="color:#555;margin-top:10px">%s</p>

                  %s

                  <h3 style="border-bottom:2px solid #1f4e79;padding-bottom:6px;margin-top:26px">
                    3. Attachments</h3>
                  <ul>
                    <li><b>PDF summary</b> - totals and a per-module breakdown on one page.</li>
                    <li><b>TPTrac Test Report (HTML)</b> - the full interactive report, including
                        every passing test. Save it and open it in any browser.</li>
                  </ul>

                  <p style="color:#888;font-size:12px;margin-top:22px">Sent automatically by the
                     TPTrac automation framework. Please do not reply.</p>
                </div>
                """.formatted(
                ConfigReader.getEnv().toUpperCase(java.util.Locale.ROOT),
                ConfigReader.getBrowser(),
                executed,
                details.duration(),
                summaryRows(summary, verdict, verdictColour),
                note,
                issuesSection(details));

        part.setContent(html, "text/html; charset=utf-8");
        return part;
    }

    /** The rows of the summary table, ending with the overall verdict. */
    private static String summaryRows(RunSummary summary, String verdict, String verdictColour) {
        String passRate = summary.total() == 0 ? "-"
                : Math.round((summary.passed() * 100.0) / summary.total()) + "%";
        return row("Total Test Cases", String.valueOf(summary.total()), "#222")
                + row("Passed", String.valueOf(summary.passed()), "#1a7f37")
                + row("Failed", String.valueOf(summary.failed()),
                        summary.failed() > 0 ? "#b42318" : "#222")
                + row("Skipped", String.valueOf(summary.skipped()),
                        summary.skipped() > 0 ? "#b54708" : "#222")
                + row("Pass Percentage", passRate, "#222")
                + "<tr style=\"background:#fbeaea\">"
                + "<td style=\"border:1px solid #d6dde6\"><b>Overall Application Status</b></td>"
                + "<td align=\"right\" style=\"border:1px solid #d6dde6;color:" + verdictColour
                + "\"><b>" + verdict + "</b></td></tr>";
    }

    private static String row(String label, String value, String colour) {
        return "<tr><td style=\"border:1px solid #d6dde6\">" + label + "</td>"
                + "<td align=\"right\" style=\"border:1px solid #d6dde6;color:" + colour
                + "\"><b>" + value + "</b></td></tr>";
    }

    /**
     * The failures, each with what it was checking and what the application actually did.
     *
     * ONLY FAILURES AND SKIPS APPEAR HERE, which is the point: the execution detail table lists
     * the failing cases alone rather than all 225, so nothing has to be scrolled past to find
     * what went wrong.
     */
    private static String issuesSection(RunDetails details) {
        List<RunDetails.TestCase> failed = details.failed();
        List<RunDetails.TestCase> skipped = details.skipped();

        String header = "<h3 style=\"border-bottom:2px solid #1f4e79;padding-bottom:6px;"
                + "margin-top:26px\">2. Issues Identified</h3>";

        if (failed.isEmpty() && skipped.isEmpty()) {
            return header + "<p style=\"color:#1a7f37\"><b>None.</b> Every test case passed.</p>";
        }

        StringBuilder out = new StringBuilder(header);

        for (RunDetails.TestCase test : failed) {
            out.append("<div style=\"background:#b42318;color:#fff;padding:10px 14px;")
                    .append("margin-top:16px;font-weight:600\">FAILED &middot; ")
                    .append(escape(test.module())).append("</div>")
                    .append("<table cellspacing=\"0\" cellpadding=\"9\" ")
                    .append("style=\"border-collapse:collapse;width:100%\">")
                    .append(detailRow("What was being checked", escape(test.title())))
                    .append(detailRow("What happened", escape(
                            test.failureMessage().isBlank()
                                    ? test.failureType() : test.failureMessage())))
                    .append(detailRow("Time taken", test.duration()))
                    .append(detailRow("Status",
                            "<span style=\"color:#b54708\"><b>Requires Investigation</b></span>"))
                    // Points the reader at the evidence. It is attached to this test case in the
                    // HTML report rather than to the email, because a screenshot and a browser
                    // recording per failure would push the message past the size a mail server
                    // will accept.
                    .append(detailRow("Evidence",
                            "Screenshot and session recording are attached to this test case "
                                    + "in the TPTrac Test Report (open the test, then the "
                                    + "<b>Attachments</b> section)."))
                    .append("</table>");
        }

        if (!skipped.isEmpty()) {
            out.append("<p style=\"margin-top:18px\"><b>Skipped (").append(skipped.size())
                    .append(")</b> - not run because a test they depend on failed:</p><ul>");
            for (RunDetails.TestCase test : skipped) {
                out.append("<li>").append(escape(test.module())).append(" - ")
                        .append(escape(test.title())).append("</li>");
            }
            out.append("</ul>");
        }

        out.append("<h4 style=\"margin-top:22px\">Execution detail (failures only):</h4>")
                .append("<table cellspacing=\"0\" cellpadding=\"9\" ")
                .append("style=\"border-collapse:collapse;width:100%\">")
                .append("<tr style=\"background:#1f4e79;color:#fff\">")
                .append("<th align=\"left\">Test Case</th><th align=\"left\">Result</th>")
                .append("<th align=\"right\">Time Taken</th></tr>");

        for (RunDetails.TestCase test : failed) {
            out.append(executionRow(test, "FAILED", "#b42318"));
        }
        for (RunDetails.TestCase test : skipped) {
            out.append(executionRow(test, "SKIPPED", "#b54708"));
        }
        return out.append("</table>").toString();
    }

    private static String executionRow(RunDetails.TestCase test, String label, String colour) {
        return "<tr><td style=\"border:1px solid #d6dde6\">" + escape(test.title()) + "</td>"
                + "<td style=\"border:1px solid #d6dde6;color:" + colour + "\"><b>" + label
                + "</b></td><td align=\"right\" style=\"border:1px solid #d6dde6\">"
                + test.duration() + "</td></tr>";
    }

    private static String detailRow(String label, String value) {
        return "<tr><td style=\"border:1px solid #d6dde6;background:#f5f7fa;width:190px;"
                + "vertical-align:top\">" + label + "</td>"
                + "<td style=\"border:1px solid #d6dde6\">" + value + "</td></tr>";
    }

    /** Keeps an assertion message containing angle brackets from breaking the layout. */
    private static String escape(String value) {
        return value == null ? ""
                : value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** The one-page PDF summary, named and dated like the HTML report beside it. */
    private static MimeBodyPart pdfPart(Path file) throws Exception {
        MimeBodyPart part = new MimeBodyPart();
        part.setDataHandler(new DataHandler(new FileDataSource(file.toFile())));
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"));
        part.setFileName("TPTrac-Test-Summary-" + stamp + ".pdf");
        return part;
    }

    private static MimeBodyPart attachmentPart(Path file) throws Exception {
        MimeBodyPart part = new MimeBodyPart();
        part.setDataHandler(new DataHandler(new FileDataSource(file.toFile())));
        // "index.html" is meaningless in a mailbox, and a recipient who saves two runs would
        // overwrite the first. Name it for what it is, and date it.
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"));
        String extension = file.getFileName().toString().endsWith(".zip") ? "zip" : "html";
        part.setFileName("TPTrac-Automation-Report-" + stamp + "." + extension);
        return part;
    }

    /**
     * Produces the report attachment.
     *
     * Prefers the single-file report: one self-contained index.html that opens correctly
     * straight from the email. The zipped directory report is only a fallback, because its
     * index.html loads data over XHR and browsers block that on file:// — it opens blank.
     *
     * @return the file to attach, or null when no report could be produced — the email still
     *         goes out with the summary, since "the run finished, here are the numbers" beats
     *         no email at all.
     */
    private static Path packageReport() {
        Path singleFile = AllureSingleFileGenerator.generate();
        if (singleFile != null) {
            return singleFile;
        }

        log.warn("Falling back to the zipped directory report. Note it will not render from "
                + "file:// — the recipient must serve it over HTTP, e.g. 'mvn allure:serve'.");
        try {
            return ReportArchiver.zipDirectory(REPORT_DIR, ZIP_OUTPUT);
        } catch (IOException e) {
            log.warn("Could not zip the Allure report at {} ({}). "
                    + "Sending the summary without an attachment.", REPORT_DIR, e.getMessage());
            return null;
        }
    }
}
