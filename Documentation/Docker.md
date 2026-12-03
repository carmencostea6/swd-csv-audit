# Containerization, CI/CD & Self-Audit Report

## 1. Reference Project Audit: `SorrentoMarina`

### 1.1 `Dockerfile` & Runtime
* **Base Image:** Uses pinned `tomcat:jre25-temurin-noble` (avoids `:latest`).
* **Host-Dependent Build:** Copies a pre-built WAR (`COPY target/SorrentoMarina-1.0.war ...`). Running `docker build` on a fresh clone fails unless `mvn package` is run locally first, breaking reproducibility.
* **Root Execution:** `docker inspect` showed `"User": ""`, meaning Tomcat runs as `root` instead of a non-root user.

### 1.2 `docker-compose.yml` & Resilience
* **Single Service:** Defines only `sorrentomarina-app` with `DB_TYPE=sqlite`. Running `docker compose stop db` or `logs web` fails with `no such service`.
* **Missing Controls:** No `healthcheck`, `restart` policy, or `depends_on` ordering.
* **Fragile Bind Mount:** Uses `/tmp/sorrentodb.sqlite:/tmp/sorrentodb.sqlite`. If absent on the host, Docker creates a directory, causing HTTP `500`. Even with an empty file, the app failed (`SQLException: no such table: LIDO`), requiring manual schema import (`sqlite3 /tmp/sorrentodb.sqlite < schema.sql`).

### 1.3 Reference CI/CD Workflow (`.github/workflows/docker-build.yml`)
1. **Trigger:** Runs on `workflow_run` after `"CI/CD Pipeline"` on `main`, gated by `conclusion == 'success'`. *Defect:* `workflow_dispatch` is silently skipped because `workflow_run.conclusion` is null on manual runs.
2. **Secrets:** Injects `DOCKER_USERNAME` and `DOCKER_PASSWORD` via GitHub Secrets into `docker/login-action@v3` (no hardcoded credentials).
3. **Multi-Platform:** Uses `docker/setup-buildx-action@v3` for `linux/amd64,linux/arm64`.
4. **Caching:** Caches Maven (`~/.m2` via `actions/cache@v4`) and Docker layers (`type=gha,mode=max`).
5. **Metadata:** Uses `docker/metadata-action@v5`. *Defect:* Publishes only mutable tags (`latest`, `jakarta-ee10`), preventing commit-level rollbacks.

---

## 2. Project Containerization & Self-Audit: `swd-csv-audit`

### 2.1 Multi-Stage `Dockerfile`
* **Builder Stage:** `FROM --platform=$BUILDPLATFORM maven:3.9.9-eclipse-temurin-21-alpine AS builder` compiles the JAR natively inside Docker (no host dependency, no slow QEMU emulation for Maven).
* **Runtime Stage:** `FROM eclipse-temurin:21-jre-alpine` copies only the JAR into a minimal JRE image.
* **Security & Hygiene:** Runs as non-root `appuser`, uses exec-form `ENTRYPOINT ["java", "-jar", "app.jar"]` for `SIGTERM` handling, and excludes `.git`, `target/`, `*.md`, and `.env` via `.dockerignore`.

### 2.2 Orchestration (`docker-compose.yml`) & Persistence
* **`db` (`postgres:16-alpine`):** Configured with `restart: on-failure`, named volume `pg_data`, and a `pg_isready` healthcheck.
* **`web` (`swd-csv-audit`):** Uses `restart: on-failure`, `depends_on: db` (`condition: service_healthy`), and a `wget --spider` healthcheck.
* **Secrets:** Credentials live in a gitignored `.env` file, documented via `.env.example`.
* **Real Persistence:** Integrated Spring Data JPA + PostgreSQL (`AuditRecord`, `GET /api/audits`, `ddl-auto=update`), while `mvn test` uses in-memory H2 (`<scope>test</scope>`) to keep CI isolated.

### 2.3 Verification & Anti-Patterns Avoided
* `docker compose up -d --build` confirmed `db` became `(healthy)` before `web` started; both reported `(healthy)`.
* Stopping/restarting `db` and running `docker compose down` / `up -d` confirmed `AuditRecord` entries persisted in `pg_data`.
* **Avoided:** `:latest` base images, `root` execution, hardcoded secrets, `ADD` for local files, host-dependent builds, and host bind mounts for DB storage.

---

## 3. Automated CI/CD Integration (DockerHub)

`.github/workflows/docker-build.yml` fixes all reference workflow defects:
* **Triggers:** Chains after `"CI - Automated Tests"` (`workflow_run`) and supports `workflow_dispatch` via `if: github.event_name == 'workflow_dispatch' || github.event.workflow_run.conclusion == 'success'`.
* **Security & Build:** Sets `permissions: contents: read`, uses QEMU + Buildx (`linux/amd64,linux/arm64`), and GHA layer caching (`type=gha,mode=max`).
* **Immutable Tagging & Verification:** Pushes both `latest` and `sha-<commit>` tags to `carmencostea6/swd-csv-audit`. Both workflows passed on GitHub Actions, verified locally via `docker pull carmencostea6/swd-csv-audit:latest`.
