# Running the TPTrac suite in Jenkins

What has to exist on the Jenkins side before [`Jenkinsfile`](../Jenkinsfile) will run, and the
handful of things about this suite that will bite you if nobody tells you about them.

---

## Before anything else: the project needs to be in source control

There is no `.git` directory in this project today. Jenkins checks out from SCM, so a repository
has to exist first:

```bash
git init
git add .
git commit -m "TPTrac Playwright automation framework"
git remote add origin <your-repo-url>
git push -u origin main
```

`.gitignore` is already correct and, importantly, already excludes
`src/test/resources/config-local.properties` — the file holding every password. Check that it
really is excluded before the first push:

```bash
git status --porcelain | grep config-local
```

That must print nothing. If it prints the file, stop and fix `.gitignore`; a password in git
history is not something you can quietly undo.

---

## 1. Agent requirements

The agent must have:

| Need | Why |
|---|---|
| JDK 17, named `JDK17` in Jenkins tools | The pom targets 17 |
| Maven 3, named `Maven3` in Jenkins tools | Referenced by the `tools` block |
| ~4 GB free disk | Playwright browsers, plus recordings during the run |
| **Network access to the QA network** | See below — this is the one that usually blocks people |

**Network access is not optional.** The suite talks to three things that are not on the public
internet:

- the applications: `setptracqa.secureyes.net` and `setptracvendorqa.secureyes.net`
- the database: `10.0.1.28:1433` — a private address, used by the cleanup layer
- the SMTP relay that sends the report

An agent outside that network fails at cleanup, before a single test runs. If your Jenkins
controller lives elsewhere, run the job on an agent inside the network rather than moving the
controller.

---

## 2. Plugins

| Plugin | Used for | Required? |
|---|---|---|
| Pipeline | the Jenkinsfile itself | yes |
| Credentials Binding | `withCredentials` in the test stage | yes |
| JUnit | turning failed tests into a failed build | yes |
| Allure Jenkins Plugin | the report view and cross-build trend | recommended |

If you skip the Allure plugin, delete the `allure` step from the `post` block — the emailed
single-file report and the PDF are produced regardless, so you lose the Jenkins-side view and
nothing else.

---

## 3. Credentials

Create four **Username with password** credentials. The IDs are referenced by name in the
Jenkinsfile, so they must match exactly:

| Credential ID | Username | Password |
|---|---|---|
| `tptrac-auditor` | auditor account (e.g. `secureyesdev\tptrac`) | its password |
| `tptrac-vendor` | vendor account (e.g. `mo_bank_30@secureyesdev.com`) | its password |
| `tptrac-db` | the SQL Server login used for test-data cleanup | its password |
| `tptrac-smtp` | mail account used to send the report | its password |

Take the values from your local `src/test/resources/config-local.properties`.

**Why credentials and not `-D` properties:** anything passed as `-Dpassword=...` appears in the
build log in plain text, for everyone with read access to the job. `withCredentials` binds them
as environment variables and masks them in the log. `ConfigReader` reads settings in the order
`-D` → environment → `config-local.properties` → `config-<env>.properties`, and since
`config-local.properties` is gitignored it does not exist on an agent — the environment is
exactly the layer intended for this.

### Non-secret settings

URLs, recipients and the SMTP host are not secrets and live in `config-qa.properties`, already in
the repo. To point a job at a different environment, add a `config-<env>.properties` and pass
`-Denv=<env>` — do not edit the Jenkinsfile.

---

## 4. Create the job

**New Item → Pipeline**, then:

- **Pipeline script from SCM** → Git → your repo → `Jenkinsfile`
- Build triggers: see below

The parameters (`ENV`, `BROWSER`, `HEADLESS`, `SEND_EMAIL`, `RUN_CLEANUP`) appear after the first
build — Jenkins only learns about them by running the pipeline once.

### Triggers

The suite takes about 70 minutes and deletes its test data, so **do not trigger it per commit.**
A nightly run is the right default:

```groovy
triggers { cron('H 2 * * 1-5') }   // weeknights, ~2am
```

Add that to the Jenkinsfile if you want it scheduled. `H` lets Jenkins spread load rather than
having every job fire at exactly 02:00.

---

## 5. Four things about this suite that will surprise you

### It deletes data

The cleanup layer removes the vendor, its assessments, templates, users and observations at the
start of every run, so the chain can rebuild them from nothing. That is what makes the suite
repeatable — and what makes it unsafe anywhere real data lives. `ENV` deliberately offers no
`prod` choice.

### It cannot run twice at once

Every build drives the same auditor and vendor accounts and the same database rows. A second
concurrent build deletes the first one's data mid-run. Worse, the vendor account **locks for
thirty minutes after two failed sign-ins**, so a collision can take the next several builds down
with it. `disableConcurrentBuilds()` in the Jenkinsfile is a correctness requirement, not
tidiness — if you add a second job against the same environment, they must share a lock.

### Test failures do not fail the Maven build

The pom sets `testFailureIgnore` so that the report and the email are still produced when tests
fail. The `junit` step in `post` is what marks the build failed. Removing it as "duplication"
would give you a permanently green job.

### The chain is ordered and cannot be parallelised

Later modules consume what earlier ones produce: an assessment is created, answered, reviewed,
responded to, then approved and closed. Several steps are one-way — a submitted assessment cannot
be unsubmitted, an approved observation cannot be un-approved. Splitting the suite across agents,
or running a module on its own without the cleanup, produces failures that look like defects and
are not.

---

## 6. What you get from a run

| Artifact | Where |
|---|---|
| `index.html` — full interactive report | build artifacts, and emailed |
| `TPTrac-Test-Summary.pdf` — totals and every case by module | build artifacts, and emailed |
| Allure trend across builds | Jenkins → the job → Allure Report |
| Failure screenshots | archived only when the build is unsuccessful |
| Failure recordings | `videos/failed/`, archived only when unsuccessful |

**Note what is not archived: the full `videos/` folder.** Playwright records one file per test
class and it reaches several gigabytes; archiving it would flood the controller. The framework
copies the recordings of failed tests into `videos/failed/`, and those are the ones kept.

The trend is preserved between builds by copying `.allure-history/` to
`$JENKINS_HOME/tptrac-allure-history/<job>` after each run and restoring it before the next. It
has to live outside the workspace because the pipeline cleans the workspace at the end — a 5 GB
`videos/` folder left behind fills the agent disk within a few builds.

---

## 7. First run

Run it manually with the defaults (`qa`, `chrome`, headless, email on, cleanup on) and expect:

- ~70 minutes
- 241 tests, all passing
- an email with the report and PDF attached

If it fails at the cleanup stage, it is almost always the agent's network access to
`10.0.1.28:1433` rather than anything in the tests.
