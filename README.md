# Playwright Java Test Automation Framework

A Maven-based Playwright + TestNG framework using the Page Object Model,
with ready-to-use GitHub Actions and Jenkins pipelines.

## Folder Structure

```
playwright-java-framework/
├── src/
│   ├── main/java/com/framework/
│   │   ├── base/BrowserFactory.java     # Playwright/Browser/Context lifecycle
│   │   ├── pages/                       # Page Object Model
│   │   │   ├── BasePage.java
│   │   │   ├── LoginPage.java
│   │   │   └── DashboardPage.java
│   │   └── utils/                       # Config, constants, test-data reader
│   │       ├── ConfigReader.java
│   │       ├── Constants.java
│   │       └── TestDataReader.java
│   └── test/
│       ├── java/com/framework/
│       │   ├── base/BaseTest.java       # TestNG setUp/tearDown + screenshots
│       │   └── tests/                   # Test specs
│       │       ├── LoginTest.java
│       │       └── ExampleTest.java
│       └── resources/
│           ├── config.properties
│           ├── testng.xml
│           └── test-data/               # JSON test data
├── test-output/       (generated)  TestNG/Surefire HTML + XML reports
├── screenshots/       (generated)  Captured on test failure
├── videos/            (generated)  Recorded on every run
├── .github/workflows/playwright.yml     GitHub Actions pipeline
├── Jenkinsfile                          Jenkins declarative pipeline
├── pom.xml
├── .gitignore
└── README.md
```

## Prerequisites

- Java 17+
- Maven 3.8+

## Setup

```bash
mvn clean install -DskipTests
mvn exec:java -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install --with-deps"
```

## Running Tests

```bash
# Default (qa, chromium, headless)
mvn test

# Override environment / browser / headless mode
mvn test -Denv=staging -Dbrowser=firefox -Dheadless=false
```

Reports are generated at `test-output/` (TestNG HTML report) and
`target/surefire-reports/` (JUnit-style XML, used by CI).

## Adding a New Test

1. Add locators/actions to a page object in `src/main/java/com/framework/pages/`
   (extend `BasePage`).
2. Put any test data in `src/test/resources/test-data/*.json`.
3. Write the test in `src/test/java/com/framework/tests/`, extending `BaseTest`.
4. Register the class in `src/test/resources/testng.xml`.

## Allure Reports

Test results are written to `target/allure-results` automatically (via the
`AllureTestNg` listener registered in `testng.xml`). Failure screenshots are
attached directly to the failed step.

```bash
mvn test
mvn allure:report   # generates target/site/allure-maven-plugin
mvn allure:serve     # builds + opens the report in your browser
```

Locally you also need the Allure CLI on your PATH for `allure:serve`
(`brew install allure` / `scoop install allure`, or download from the
[Allure releases page](https://github.com/allure-framework/allure2/releases)).

## Slack Notifications

**GitHub Actions:** add a repo secret named `SLACK_WEBHOOK_URL`
(Settings → Secrets and variables → Actions) pointing to an
[Incoming Webhook](https://api.slack.com/messaging/webhooks) for your
Slack channel. The workflow posts on failure only.

**Jenkins:** install the **Slack Notification** plugin, then configure your
Slack workspace/app under *Manage Jenkins → System → Slack*. Update the
`channel:` name in the `Jenkinsfile`'s `post` block to match your channel.
Posts on both failure and success.

## CI/CD

### GitHub Actions
Runs automatically on push/PR to `main`/`develop`, and can be triggered
manually (`workflow_dispatch`) with custom `env`/`browser` inputs.
Also builds the Allure report, publishes it to GitHub Pages (`gh-pages`
branch, on `main` only), and notifies Slack on failure.
See `.github/workflows/playwright.yml`.

> Publishing to GitHub Pages requires enabling Pages for the repo
> (Settings → Pages → Source: `gh-pages` branch) the first time.

### Jenkins
Declarative pipeline with parameters for `ENV`, `BROWSER`, `HEADLESS`.
Requires:
- **JDK17** and **Maven3** tools configured in *Manage Jenkins → Tools*
- **JUnit** and **Maven Integration** plugins (test result parsing)
- **Allure Jenkins Plugin** (report rendered at `<job>/allure/`)
- **Slack Notification** plugin (see above)

See `Jenkinsfile`.

Both pipelines: install dependencies → install Playwright browsers →
run tests → publish TestNG/Surefire + Allure reports → archive
screenshots/videos on failure → notify Slack.

## Using with VS Code

This is a standard Maven project, so it opens in VS Code like any other:

1. Install the **Extension Pack for Java** and **Maven for Java** extensions
   (both from Microsoft, via the Extensions panel).
2. `File → Open Folder…` → select `playwright-java-framework/`.
   VS Code will detect `pom.xml` and resolve dependencies automatically
   (watch the bottom-right progress notification on first open).
3. The **Test Explorer** (flask icon in the sidebar) will pick up the
   TestNG tests once the Java extension finishes indexing — you can run/debug
   individual tests from there, or use `mvn test` in the integrated terminal.
4. Optional: the **Playwright Test for VSCode** extension is built for the
   JS/TS Playwright bindings and won't detect these Java tests — skip it for
   this project; the Java + Maven extensions above are what you actually need.

From there it's normal Java development: edit page objects in
`src/main/java`, add tests in `src/test/java`, and Maven/TestNG handle the
rest.
