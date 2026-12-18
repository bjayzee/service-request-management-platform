# Service Request Management Platform (SRMP)

Backend-only REST API that lets customers submit and track service requests, and lets administrators
assign, process and resolve them. Every status and assignment change is audited in append-only history tables.

There is no frontend: everything is exercised through the REST API and its Swagger UI.

| | |
|---|---|
| Service port | `8080` (`APP_PORT` on the host when using Docker Compose) |
| API base URL | `http://localhost:8080/api/v1` |
| Swagger UI | `http://localhost:8080/swagger-ui.html` |
| OpenAPI document | `http://localhost:8080/v3/api-docs` |
| Health | `http://localhost:8080/actuator/health` (liveness: `/actuator/health/liveness`, readiness: `/actuator/health/readiness`) |

## Deliverables

| Item | Where |
|---|---|
| Source code | This repository (GitHub link: *to be added once pushed*) |
| Deployed application | *To be added once deployed* (see [Deploying to Render](#deploying-to-render)) |
| Setup and installation | This README |
| Database schema and ERD | [docs/DATA_MODEL.md](docs/DATA_MODEL.md) (Mermaid ERD, tables, constraints, migrations) |
| API documentation | [docs/API.md](docs/API.md), [docs/openapi.json](docs/openapi.json), Swagger UI, and the [Postman collection](docs/postman/SRMP.postman_collection.json) |
| Testing documentation | [docs/TESTING.md](docs/TESTING.md) |
| Architecture and decisions | [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) |
| AI usage disclosure | [docs/AI_USAGE.md](docs/AI_USAGE.md) |

## Technology

Java 21 · Spring Boot 4.2 (Spring Security 7, Spring Data JPA / Hibernate 7) · PostgreSQL 16 · Flyway ·
springdoc-openapi · JUnit 5, Mockito, MockMvc, Testcontainers · JaCoCo · Maven · Docker Compose.

## Quick start (Docker Compose)

Prerequisites: Docker with Docker Compose.

```bash
cp .env.example .env
# Edit .env: set DB_PASSWORD, JWT_SECRET (openssl rand -base64 48) and ADMIN_BOOTSTRAP_PASSWORD.
docker compose up --build
```

On first start, Flyway creates the schema, seeds the request categories, and the bootstrap administrator
(`ADMIN_BOOTSTRAP_EMAIL` / `ADMIN_BOOTSTRAP_PASSWORD`) is created. Then open Swagger UI, call
`POST /api/v1/auth/login`, and paste the returned `accessToken` into **Authorize**.

If port 5432 is already used by a local PostgreSQL, set `DB_PORT` (for example `5433`) in `.env`.

## Running outside Docker

Prerequisites: Java 21 and a PostgreSQL 16 database (for example `docker compose up -d db`).

```bash
cp .env.example .env          # set DB_URL, DB_PASSWORD, JWT_SECRET, ADMIN_BOOTSTRAP_PASSWORD
./mvnw spring-boot:run
```

The application reads `.env` from the working directory when present; real environment variables take
precedence.

## Tests

```bash
./mvnw verify
```

Runs unit, web-slice (`@WebMvcTest`), persistence (`@DataJpaTest`) and full integration (`@SpringBootTest`)
tests. Persistence and integration tests run against PostgreSQL 16 in Testcontainers, so Docker must be running.
The JaCoCo coverage report is written to `target/site/jacoco/index.html`. See [docs/TESTING.md](docs/TESTING.md)
for the latest results, what is covered, and how to run the Postman collection with newman.

## Configuration

| Variable | Purpose | Default |
|---|---|---|
| `DB_URL` | PostgreSQL JDBC URL. When unset, it is built from `DB_HOST`, `DB_SERVER_PORT` and `DB_NAME` | `jdbc:postgresql://localhost:5432/srmp` |
| `DB_USERNAME` / `DB_PASSWORD` | Database credentials | `srmp` / *required* |
| `DB_POOL_SIZE` | HikariCP maximum pool size | `10` |
| `JWT_SECRET` | HS256 signing key, at least 32 bytes. Never commit a real value | *required* |
| `JWT_ACCESS_TTL` | Access-token lifetime | `15m` |
| `JWT_REFRESH_TTL` | Refresh-token lifetime | `7d` |
| `BCRYPT_STRENGTH` | BCrypt work factor | `12` |
| `LOGIN_RATE_LIMIT_PER_IP` | Login attempts per IP per window | `20` |
| `LOGIN_RATE_LIMIT_PER_ACCOUNT` | Failed logins per account per window | `5` |
| `LOGIN_RATE_LIMIT_WINDOW` | Rate-limit window | `15m` |
| `CORS_ALLOWED_ORIGINS` | Comma-separated allowed browser origins | `http://localhost:8080` |
| `ADMIN_BOOTSTRAP_EMAIL` / `ADMIN_BOOTSTRAP_PASSWORD` | Initial administrator, created at startup if absent | unset (skipped) |
| `ADMIN_BOOTSTRAP_FULL_NAME` | Display name of the initial administrator | `Platform Administrator` |
| `INVITATION_TTL` | Lifetime of administrator invitation tokens | `72h` |
| `FORWARD_HEADERS_STRATEGY` | Set to `native` behind a trusted reverse proxy so client IPs are correct | `none` |
| `SERVER_PORT` | HTTP port | `8080` |

The application refuses to start without `JWT_SECRET` and `DB_PASSWORD`, or with a JWT key shorter than 256 bits.

## Roles and workflow

* **CUSTOMER**: registers publicly, creates requests, and sees only their own requests and histories.
* **ADMIN**: sees and filters all requests, assigns and reassigns them to active administrators, changes
  status, reads the dashboard, and administers accounts. Admin accounts cannot be created by registration.

### Onboarding administrators

1. **The first administrator** comes from `ADMIN_BOOTSTRAP_EMAIL` / `ADMIN_BOOTSTRAP_PASSWORD` at startup.
2. **New people are invited.** An admin calls `POST /api/v1/admin/invitations` with the person's e-mail address
   and gets back a one-time `invitationToken`, shown only once. Share it over a trusted channel (e-mail delivery
   is out of scope for this release). The invitee calls `POST /api/v1/auth/invitations/accept` with the token,
   their name and their own password, then logs in. Tokens expire after `INVITATION_TTL` (72 hours by default)
   and can be revoked. Inviting the same address again replaces the earlier invitation.
3. **Existing accounts are promoted.** `PATCH /api/v1/admin/users/{id}/role` with `{"role": "ADMIN"}`. This
   also works the other way, to demote.
4. **Offboarding.** `PATCH /api/v1/admin/users/{id}/active` with `{"active": false}` takes effect immediately:
   access tokens stop working and all refresh tokens are revoked. History is kept, and the account can be
   reactivated.

Safeguards: admins cannot change their own role or deactivate themselves; the last active admin can never be
removed; and an admin with open assigned requests cannot be demoted until they are reassigned. Deactivation is
still allowed in that case, so access can always be removed at once. Every change is audited
(`GET /api/v1/admin/users/{id}/history`).

Lifecycle: `OPEN → ASSIGNED → IN_PROGRESS ⇄ ON_HOLD`, `IN_PROGRESS → RESOLVED → CLOSED`, `RESOLVED → IN_PROGRESS`
(reopen), and `OPEN|ASSIGNED → CANCELLED`. Any other transition returns `409 Conflict`. The first assignment
moves a request from `OPEN` to `ASSIGNED`.

See [docs/API.md](docs/API.md) for the endpoint reference and [docs/DATA_MODEL.md](docs/DATA_MODEL.md) for the
schema.

## Project layout

```
src/main/java/com/koonage/servicerequests/
├── auth/        registration, login, JWT access tokens, refresh-token rotation, login rate limiting
├── user/        user entity, roles, profile, admin listing, admin bootstrap
├── administration/  admin invitations, role changes, (de)activation, account audit trail
├── category/    request categories: create, rename, (de)activate, audit trail
├── request/     service requests, lifecycle, assignment, search; publishes change events
├── history/     append-only status and assignment audit records (written in the same transaction)
├── dashboard/   aggregate queries
└── common/      security configuration, error handling, tracing, pagination, OpenAPI
src/main/resources/db/migration/   Flyway migrations
```

## Deploying to Render

`render.yaml` is a Render Blueprint that creates a managed PostgreSQL 16 database and a Docker web service.

1. Push the repository to GitHub.
2. In Render, choose **New → Blueprint** and select the repository.
3. Enter `ADMIN_BOOTSTRAP_EMAIL` and `ADMIN_BOOTSTRAP_PASSWORD` when prompted. Render generates `JWT_SECRET` and
   wires up the database variables.
4. Once the health check passes, open `https://<service>.onrender.com/swagger-ui.html`.

On the free plan the service sleeps when idle, so the first request after a pause can take about a minute.
Any host that runs a Docker image and supplies the environment variables above works the same way.

## Operational notes

* **Statelessness.** Instances are stateless apart from the login rate limiter, which is in memory and per
  instance. Behind a load balancer, move it to a shared store (or the gateway) to keep limits global.
* **Token revocation.** Access tokens are short-lived JWTs. Each request also checks that the user is still
  active and loads the user's current role, so deactivation takes effect immediately. Refresh tokens are stored
  as SHA-256 hashes, rotated on every use, and a reused token revokes its whole session family.
* **Logs.** Every request gets an `X-Request-Id`, which is logged and returned as `traceId` in error responses.
  Docker Compose enables structured (ECS JSON) console logs. Passwords and tokens are never logged.
* **Production.** Use managed PostgreSQL with backups and point-in-time recovery, and test restores. Keep
  migrations backward compatible (expand/contract). Load-test and abuse-test before launch.
