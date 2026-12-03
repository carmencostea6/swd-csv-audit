Here will be the raport for Lab 2.a

# Containerization, CI/CD & Self-Audit Report

## 1. Reference Project Audit: `SorrentoMarina`

An empirical audit was conducted on the `SorrentoMarina` reference repository by inspecting its `Dockerfile`, `docker-compose.yml`, and `.github/workflows/docker-build.yml`, as well as building and running the application locally.

### 1.1 `Dockerfile` & Container Runtime Audit
* **Base Image:** Uses `tomcat:jre25-temurin-noble`, which pins an explicit version instead of `:latest`.
* **Host-Dependent Build (Anti-Pattern):** The `Dockerfile` copies a pre-built artifact (`COPY target/SorrentoMarina-1.0.war /usr/local/tomcat/webapps/ROOT.war`). Running `docker build` on a fresh clone fails immediately until `mvn clean package -DskipTests` is executed on the host. This breaks build reproducibility across different machines.
* **Privilege Escalation Risk:** Inspecting the running container via `docker inspect sorrento-app` revealed `"User": ""` in the container configuration, meaning Tomcat executes as `root` rather than a dedicated non-root user.

### 1.2 `docker-compose.yml` & Fault Resilience Audit
* **Single-Service Architecture:** Unlike a multi-tier setup (`web` + `db`), `SorrentoMarina` defines only a single service (`sorrentomarina-app`) configured with `DB_TYPE=sqlite`. Running `docker compose stop db` or `docker compose logs web` fails with `no such service`.
* **Missing Dependability Controls:** The compose file omits `healthcheck`, `restart` policies, and `depends_on` ordering.
* **Fragile Bind Mount & Manual DB Initialization:** Persistence relies on a host bind mount (`/tmp/sorrentodb.sqlite:/tmp/sorrentodb.sqlite`). When the file does not exist on the host prior to `docker compose up -d`, Docker creates a **directory** at that path, causing the application to crash with HTTP `500`. Even after replacing it with an empty file, the app failed with `SQLException: no such table: LIDO`, requiring manual schema import (`sqlite3 /tmp/sorrentodb.sqlite < schema.sql`) before the site became operational.

### 1.3 Reference CI/CD Workflow Audit (`.github/workflows/docker-build.yml`)
1. **Trigger Mechanism:** Triggered by `workflow_run` when `"CI/CD Pipeline"` completes on `main`, gated by `if: github.event.workflow_run.conclusion == 'success'`.
   * *Defect Found:* Although `workflow_dispatch:` is declared for manual runs, `github.event.workflow_run.conclusion` evaluates to null during manual triggers, causing the job to be silently skipped.
2. **Secrets Management:** Credentials are injected dynamically via GitHub Encrypted Secrets (`${{ secrets.DOCKER_USERNAME }}` and `${{ secrets.DOCKER_PASSWORD }}`) into `docker/login-action@v3`, with no hardcoded credentials.
3. **Multi-Platform Support:** Uses `docker/setup-buildx-action@v3` to build for `linux/amd64,linux/arm64`, ensuring portability across x86_64 servers and ARM64 hosts (e.g., Apple Silicon, AWS Graviton).
4. **Caching:** Implements two-layer caching: Maven dependencies (`~/.m2` via `actions/cache@v4` keyed on `pom.xml`) and Docker layers via GitHub Actions cache (`cache-from: type=gha`, `cache-to: type=gha,mode=max`).
5. **Metadata Handling:** Uses `docker/metadata-action@v5` to generate tags and OCI labels.
   * *Defect Found:* Only mutable static tags (`latest` and `jakarta-ee10`) are configured. Every push overwrites both tags, preventing deterministic rollbacks to a specific commit.

---

## 2. Project Containerization & Self-Audit: `swd-csv-audit`

To address the weaknesses identified in the reference project, **swd-csv-audit** (a Java 21 / Spring Boot 3 CSV auditing application) was containerized with full build isolation, multi-container orchestration, real database persistence, and automated multi-arch CI/CD.

### 2.1 Multi-Stage `Dockerfile` & Build Hygiene
The custom `Dockerfile` separates compilation from runtime:
* **Builder Stage (`FROM --platform=$BUILDPLATFORM maven:3.9.9-eclipse-temurin-21-alpine AS builder`):** Compiles the `.jar` natively on the runner's architecture, avoiding slow QEMU emulation during Maven builds and eliminating any host-machine dependency.
* **Runtime Stage (`FROM eclipse-temurin:21-jre-alpine`):** Copies only the compiled `.jar` from the builder stage into a minimal JRE Alpine image, drastically reducing image size and attack surface.
* **Least Privilege:** Creates and switches to a dedicated non-root user (`appuser` / `appgroup`) before launching the JVM.
* **Graceful Shutdown:** Uses exec-form `ENTRYPOINT ["java", "-jar", "app.jar"]` so the JVM runs as `PID 1` and receives `SIGTERM` directly on `docker stop`.
* **Context Hygiene:** A `.dockerignore` file excludes `.git`, `.github`, `target/`, `*.md`, and `.env` from the build context.

### 2.2 Multi-Container Orchestration (`docker-compose.yml`) & Persistence
The stack orchestrates two isolated services over a private Docker network:
* **`db` (`postgres:16-alpine`):** Configured with `restart: on-failure`, a Docker-managed named volume (`pg_data:/var/lib/postgresql/data`), and a native `pg_isready` health check.
* **`web` (`swd-csv-audit`):** Configured with `restart: on-failure`, `depends_on: db` with `condition: service_healthy` (preventing startup race conditions), and an HTTP health check using BusyBox `wget --spider http://localhost:8080/`.
* **Secrets Management:** Database credentials are externalized into a local `.env` file (excluded via `.gitignore`), with a sanitized `.env.example` committed for onboarding.
* **Application-Level Persistence:** Integrated Spring Data JPA and the PostgreSQL JDBC driver (`AuditRecord` entity + `GET /api/audits` endpoint) with Hibernate automatic schema management (`ddl-auto=update`). Automated tests (`mvn test`) remain isolated in CI using an in-memory H2 database (`<scope>test</scope>`).

### 2.3 Fault Resilience & Persistence Verification
* Running `docker compose up -d --build` confirmed that `csv-audit-db` reached `(healthy)` before `csv-audit-web` started, with both services reporting `healthy` in `docker compose ps`.
* Uploading CSV files persisted `AuditRecord` entries to PostgreSQL (verified via `GET /api/audits`).
* Stopping/restarting `db` (`docker compose stop db` / `start db`) and tearing down the entire stack (`docker compose down` followed by `docker compose up -d`) confirmed that `swd-csv-audit_pg_data` persisted on disk and all previous audit records remained intact.

### 2.4 Anti-Patterns Avoided
* **No `:latest` base images:** All base images are pinned (`maven:3.9.9-eclipse-temurin-21-alpine`, `eclipse-temurin:21-jre-alpine`, `postgres:16-alpine`).
* **No `root` execution:** Application runs strictly as `appuser`.
* **No hardcoded secrets:** Zero credentials committed to `Dockerfile`, `docker-compose.yml`, or workflow files.
* **No `ADD` for local files:** `COPY` is used exclusively.
* **No fragile bind mounts:** Replaced host path mounts with the `pg_data` named volume.

---

## 3. Automated CI/CD Integration (DockerHub)

The workflow `.github/workflows/docker-build.yml` automates multi-architecture image delivery while fixing the defects found in `SorrentoMarina`:
* **Gated & Manual Triggers:** Triggered on `workflow_run` when `"CI - Automated Tests"` completes on `main`, and supports `workflow_dispatch` using the corrected condition `if: github.event_name == 'workflow_dispatch' || github.event.workflow_run.conclusion == 'success'`.
* **Least-Privilege Permissions:** Explicitly sets `permissions: contents: read`.
* **Multi-Arch & Caching:** Configures `docker/setup-qemu-action@v3` and `docker/setup-buildx-action@v3` to build and push `linux/amd64,linux/arm64` images with GitHub Actions layer caching (`type=gha,mode=max`).
* **Immutable Tagging:** Publishes both `latest` and commit-traceable `sha-<commit>` tags to DockerHub (`carmencostea6/swd-csv-audit`).
* **End-to-End Verification:** Both workflows (`CI - Automated Tests` and `Docker Build & Push`) passed on GitHub Actions, and the published image was verified locally via `docker pull carmencostea6/swd-csv-audit:latest`.