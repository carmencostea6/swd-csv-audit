# Continuous Integration Report 

## 1. Overview
This report documents the Continuous Integration (CI) pipeline implemented in `.github/workflows/ci.yml` (**CI - Automated Tests**) for **swd-csv-audit**, a Java 21 / Spring Boot 3.3.13 application built with Maven. The pipeline automates compilation and unit test execution on every change targeting `main`.

---

## 2. Pipeline Stages (`.github/workflows/ci.yml`)

### 2.1 Triggers, Permissions & Runner
* **Triggers:** Runs automatically on `push` and `pull_request` events targeting the `main` branch.
* **Least-Privilege Permissions:** Restricts the workflow token to `permissions: contents: read`, ensuring the CI job cannot modify repository contents.
* **Job & Runner:** Executes a single job (`test`, named `Run Maven Tests (Java 21)`) on an ephemeral GitHub-hosted `ubuntu-24.04` runner.

### 2.2 Stage 1 — Checkout Code (`actions/checkout@v4`)
* Clones the exact commit snapshot that triggered the workflow into the clean runner workspace.

### 2.3 Stage 2 — Set up JDK 21 (`actions/setup-java@v4`)
* Installs **Java 21** using the **Eclipse Temurin** distribution (`distribution: 'temurin'`), matching `<java.version>21</java.version>` in `pom.xml`.
* Enables built-in Maven dependency caching (`cache: 'maven'`) to speed up subsequent runs while keeping dependency resolution consistent.

### 2.4 Stage 3 — Run Unit Tests (`mvn -B test`)
* Executes Maven in non-interactive batch mode (`-B`), compiling application and test sources and running the JUnit 5 test suite via Maven Surefire.
* Any compilation error or failed assertion exits with a non-zero status code and marks the commit or Pull Request as failed.

---

## 3. Guaranteeing Build Reproducibility
* **Clean-Room Execution:** Running on a fresh `ubuntu-24.04` runner for every workflow run eliminates "works on my machine" issues caused by local IDE settings, cached artifacts, or host environment variables.
* **Pinned Toolchain & Dependencies:** The runner OS (`ubuntu-24.04`), JDK (`Temurin 21`), parent POM (`spring-boot-starter-parent:3.3.13`), and library versions (`commons-csv:1.14.1`) are explicitly pinned in `ci.yml` and `pom.xml`.
* **Self-Contained Tests:** All unit tests run purely in memory using `ByteArrayInputStream`, without relying on external files, network access, or external services.

---

## 4. Guaranteeing Code Quality
The `mvn -B test` phase runs **4 automated JUnit 5 unit tests** in `CsvAnalyzerServiceTest`, validating core CSV parsing and error handling on every commit and Pull Request:
* `parsesValidCsv`: verifies header extraction, row count, empty cell count, and validity flag.
* `countsEmptyCells`: verifies accurate counting of missing fields across rows.
* `rejectsEmptyCsv`: asserts that empty input throws `IllegalArgumentException`.
* `rejectsMalformedCsvWithInconsistentColumnCount`: asserts that rows with mismatched column counts throw `IllegalArgumentException`.

Every push and Pull Request receives fast automated pass/fail status checks in GitHub Actions, catching compilation errors and regressions before changes are integrated into `main`.
