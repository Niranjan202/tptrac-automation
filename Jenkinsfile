// TPTrac automation — Jenkins pipeline.
//
// Runs the full regression chain (241 tests, ~70 minutes) against a TPTrac environment and
// publishes the report. Read the four notes below before changing anything: each one is a
// property of THIS suite, not a stylistic preference, and each has a cost attached.
//
// 1. IT DELETES DATA. The suite's cleanup layer removes the vendor, assessments, templates,
//    users and observations it works with, so every run starts from a known state. That makes it
//    safe to repeat and completely unsafe to point at an environment holding data anyone cares
//    about. ENV therefore offers test environments only — there is deliberately no "prod".
//
// 2. IT CANNOT RUN TWICE AT ONCE. Every build drives the SAME auditor and vendor accounts and
//    the SAME database rows. A second concurrent build deletes the first one's data mid-run, and
//    the vendor account locks for thirty minutes after two failed sign-ins. disableConcurrentBuilds
//    is what prevents a green suite from being destroyed by a colleague pressing Build.
//
// 3. THE CHAIN IS ORDERED. Later modules consume what earlier ones produce — an assessment is
//    created, answered, reviewed, responded to, then approved and closed. Tests cannot be split
//    across agents or run in parallel, and a module run alone will fail at its first assertion.
//
// 4. TEST FAILURES DO NOT FAIL THE MAVEN BUILD, by design: the pom sets testFailureIgnore so the
//    report and the email are still produced when tests fail. The junit step below is what turns
//    a failed test into a failed BUILD, so do not remove it thinking it is duplication.

pipeline {

    agent any

    // THE NAMES ARE THIS SERVER'S, not conventional ones — they are looked up literally, and a
    // build fails at startup with "No tool named ... found" if they do not match Manage Jenkins →
    // Tools exactly. This Jenkins registers its JDK as "JAVA_HOME" and its Maven as "MVN_HOME".
    //
    // The JDK there is Zulu 21 while the project targets Java 17. That combination is fine and
    // deliberate rather than overlooked: maven.compiler.target=17 in pom.xml makes javac emit
    // 17-compatible bytecode, and a 21 runtime executes it. Changing the target to match the
    // server would be the wrong fix — it would tie the project to whatever JDK this one machine
    // happens to have.
    tools {
        jdk 'JAVA_HOME'
        maven 'MVN_HOME'
    }

    options {
        // See note 2. Everything else here is a guard rail, this one is a correctness requirement.
        disableConcurrentBuilds()
        // The suite takes ~70 minutes. This is a ceiling for a hung browser, not a target.
        timeout(time: 3, unit: 'HOURS')
        buildDiscarder(logRotator(numToKeepStr: '30', artifactNumToKeepStr: '10'))
        timestamps()
    }

    parameters {
        // No "prod". See note 1 — this suite deletes what it finds.
        choice(name: 'ENV', choices: ['qa', 'staging'],
               description: 'Environment to test. The suite DELETES its own test data here.')
        choice(name: 'BROWSER', choices: ['chrome', 'chromium', 'firefox', 'webkit'],
               description: 'Browser to drive.')
        booleanParam(name: 'HEADLESS', defaultValue: true,
               description: 'Headless. Leave on: a CI agent has no display, and the framework ' +
                            'sizes the window to 1920x1080 only in headless mode.')
        booleanParam(name: 'SEND_EMAIL', defaultValue: true,
               description: 'Email the report when the run finishes.')
        booleanParam(name: 'RUN_CLEANUP', defaultValue: true,
               description: 'Delete the previous run\'s test data first. Turning this OFF makes ' +
                            'the chain fail: several modules are one-way and need fresh data.')
    }

    environment {
        MAVEN_OPTS = '-Xmx1536m'

        // Allure's trend is built from the PREVIOUS run's history. It lives outside the
        // workspace on purpose: a workspace clean would wipe it and every report would then show
        // a single point with no line through it.
        HISTORY_DIR = "${JENKINS_HOME}/tptrac-allure-history/${JOB_NAME}"

        // CREDENTIALS ARE NOT DECLARED HERE. The obvious form —
        //     AUDITOR = credentials('tptrac-auditor')
        //     AUDITOR_USERNAME = "${AUDITOR_USR}"
        // — reads well and is unreliable: credentials() names its variables by appending _USR and
        // _PSW to the block variable, so the exact names this framework needs
        // (AUDITOR_USERNAME / AUDITOR_PASSWORD) can only be produced by re-assigning them inside
        // the same environment block, which depends on evaluation order Jenkins does not
        // guarantee. withCredentials in the test stage binds the exact names directly, and keeps
        // the secrets out of the environment of every other stage.
    }

    stages {

        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Restore Allure history') {
            steps {
                // Copied in before the run so the generated report can plot a trend. Missing
                // history is normal on a first build and must not fail it.
                script {
                    if (isUnix()) {
                        sh """
                            mkdir -p '${HISTORY_DIR}'
                            mkdir -p .allure-history
                            cp -r '${HISTORY_DIR}'/. .allure-history/ 2>/dev/null || true
                        """
                    } else {
                        bat """
                            if not exist "${HISTORY_DIR}" mkdir "${HISTORY_DIR}"
                            if not exist ".allure-history" mkdir ".allure-history"
                            xcopy /E /I /Y "${HISTORY_DIR}\\*" ".allure-history\\" || exit /b 0
                        """
                    }
                }
            }
        }

        stage('Build') {
            steps {
                script { mvn 'clean test-compile -DskipTests' }
            }
        }

        stage('Install Playwright browsers') {
            steps {
                // The browsers are a separate download from the Java library, and the agent will
                // not have them on a fresh workspace. classpathScope=test because the Playwright
                // dependency is test-scoped here.
                script {
                    mvn 'exec:java -Dexec.mainClass=com.microsoft.playwright.CLI ' +
                        '-Dexec.classpathScope=test -Dexec.args="install --with-deps"'
                }
            }
        }

        stage('Run regression suite') {
            steps {
                // Bound to the EXACT variable names ConfigReader looks for. It reads settings in
                // the order -D, then environment, then config-local.properties, then
                // config-<env>.properties — and config-local.properties is gitignored, so on an
                // agent it does not exist and the environment is what supplies the credentials.
                //
                // Passing them as -D instead would put every password in the build log.
                withCredentials([
                    usernamePassword(credentialsId: 'tptrac-auditor',
                            usernameVariable: 'AUDITOR_USERNAME',
                            passwordVariable: 'AUDITOR_PASSWORD'),
                    usernamePassword(credentialsId: 'tptrac-vendor',
                            usernameVariable: 'VENDOR_USERNAME',
                            passwordVariable: 'VENDOR_PASSWORD'),
                    usernamePassword(credentialsId: 'tptrac-db',
                            usernameVariable: 'DB_USERNAME',
                            passwordVariable: 'DB_PASSWORD'),
                    usernamePassword(credentialsId: 'tptrac-smtp',
                            usernameVariable: 'EMAIL_USERNAME',
                            passwordVariable: 'EMAIL_PASSWORD')
                ]) {
                    script {
                        mvn "test " +
                            "-Denv=${params.ENV} " +
                            "-Dbrowser=${params.BROWSER} " +
                            "-Dheadless=${params.HEADLESS} " +
                            "-Dcleanup.enabled=${params.RUN_CLEANUP} " +
                            "-Demail.enabled=${params.SEND_EMAIL} " +
                            "-Dslowmo=0"
                    }
                }
            }
        }
    }

    post {

        always {
            // THIS is what makes a failed test fail the build — the Maven run itself exits 0 even
            // when tests fail, so that the report and email are still produced. See note 4.
            junit allowEmptyResults: true, testResults: 'target/surefire-reports/*.xml'

            // The deliverables, in the order a human wants them.
            archiveArtifacts artifacts: 'target/allure-single/index.html, ' +
                                        'target/TPTrac-Test-Summary.pdf',
                             allowEmptyArchive: true, fingerprint: false

            // NO "allure" STEP HERE, deliberately. The Allure Jenkins plugin is not installed on
            // this controller, and calling a step that does not exist does not degrade gracefully
            // — it throws NoSuchMethodError, which aborts the whole post block. That is what
            // failed the first real build: the tests, the report and the artifacts were all fine,
            // and the build still went red because a reporting nicety was missing. Worse, it
            // aborted before the history was carried out below, so the next run would have had no
            // trend either.
            //
            // Nothing is lost that matters: the interactive HTML report is archived above and
            // emailed, and its TREND panel is built from the history this stage preserves — that
            // does not depend on the plugin. If the plugin is installed later, add back:
            //     allure includeProperties: false, jdk: '', results: [[path: 'target/allure-results']]

            // Carried out of the workspace so the next build has a trend to plot.
            script {
                if (isUnix()) {
                    sh "mkdir -p '${HISTORY_DIR}' && cp -r .allure-history/. '${HISTORY_DIR}'/ 2>/dev/null || true"
                } else {
                    bat """
                        if not exist "${HISTORY_DIR}" mkdir "${HISTORY_DIR}"
                        xcopy /E /I /Y ".allure-history\\*" "${HISTORY_DIR}\\" || exit /b 0
                    """
                }
            }
        }

        unsuccessful {
            // FAILURE EVIDENCE ONLY. Note what is NOT here: videos/. Playwright records one file
            // per test class and the folder reaches several GB, which would flood the Jenkins
            // controller. The framework copies just the recordings of FAILED tests into
            // videos/failed/, and those are what get archived.
            archiveArtifacts artifacts: 'screenshots/**, videos/failed/**',
                             allowEmptyArchive: true
        }

        cleanup {
            // deleteDirs excludes nothing by default, and .allure-history has already been copied
            // out above, so this is safe. Kept because a 5 GB videos/ folder left on the agent
            // fills the disk within a few builds.
            cleanWs(deleteDirs: true, notFailBuild: true)
        }
    }
}

/**
 * Runs Maven with the right shell for the agent.
 *
 * The template this replaced used sh unconditionally, which fails outright on a Windows agent —
 * and this project is developed on Windows, so that is the likely agent. isUnix() picks at
 * runtime rather than committing the pipeline to one operating system.
 */
def mvn(String args) {
    if (isUnix()) {
        sh "mvn -B ${args}"
    } else {
        bat "mvn -B ${args}"
    }
}
