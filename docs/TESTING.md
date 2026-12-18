# Testing

## Running the tests

Prerequisites: Java 21, plus Docker running locally (Testcontainers starts PostgreSQL 16 for the persistence and
integration tests).

```bash
./mvnw verify                                   # every test, plus the JaCoCo coverage report
./mvnw test -Dtest='RequestStatusTest'          # a single class
./mvnw test -Dtest='*IntegrationTest'           # integration tests only
```

* Coverage report: `target/site/jacoco/index.html`.
* Test reports: `target/surefire-reports/`.
* Tests use the `test` profile (`src/test/resources/application-test.properties`), which sets a test-only JWT
  key, BCrypt strength 4 for speed, and a bootstrap admin `admin@koonage.test`.
* The database is created from empty by the real Flyway migrations, so every run also checks that the schema
  builds cleanly.
* CI (`.github/workflows/ci.yml`) runs `./mvnw -B verify` on every push and pull request, uploads the coverage
  report, and builds the Docker image.

## Latest results

From `./mvnw verify` on 2026-12-18: **146 tests, 0 failures, 0 errors, 0 skipped.**

| Coverage (JaCoCo) | Covered |
|---|---|
| Lines | 1,044 / 1,096 (95.3%) |
| Branches | 244 / 315 (77.5%) |
| Instructions | 5,434 / 5,824 (93.3%) |

The tests aim at the business rules, security boundaries and database behaviour rather than a headline
percentage. The uncovered lines are mostly defensive branches (such as unexpected-error handling) and
`toString()` redaction overrides.

## Test layers

| Layer | Tools | Classes (tests) |
|---|---|---|
| Unit | JUnit 5, Mockito, AssertJ | `RequestStatusTest` (51), `ServiceRequestTest` (4), `ServiceRequestServiceTest` (9), `RefreshTokenServiceTest` (5), `LoginRateLimiterTest` (3), `SortParserTest` (7), `UserAdministrationServiceTest` (6), `InvitationServiceTest` (6) |
| Web slice | `@WebMvcTest`, MockMvc, Spring Security Test | `ServiceRequestControllerWebTest` (7) |
| Persistence | `@DataJpaTest`, Testcontainers PostgreSQL 16 | `ServiceRequestRepositoryTest` (13) |
| Integration and security | `@SpringBootTest`, MockMvc, Testcontainers | `ApiIntegrationTest` (18), `AdminOnboardingIntegrationTest` (9), `CategoryIntegrationTest` (8) |

### What is covered

**Lifecycle and workflow**
* All 49 status pairs checked against the specification's transition table, written out independently of the
  implementation. Every allowed transition succeeds and every other one returns 409.
* Full flow: register → login → create → assign → IN_PROGRESS → ON_HOLD → IN_PROGRESS → RESOLVED → reopen →
  RESOLVED → CLOSED, with the complete status and assignment history in order.
* The first assignment moves OPEN to ASSIGNED; reassignment keeps the status and records the previous assignee.
  Assigning a customer, an inactive admin or an unknown user is rejected.
* `resolvedAt` is set on RESOLVED, cleared on reopen, and kept on CLOSED.

**Authorization and data isolation**
* A customer gets 404 for another customer's request, history and assignment history. Customer searches never
  return other customers' requests, whatever the filters (checked both at repository level and through the API).
* Customers get 403 on every admin operation, and admins get 403 when creating requests.
* Missing, malformed, expired, wrong-issuer and wrong-key tokens return 401.
* Deactivated users are locked out immediately; demotion and promotion take effect on the next request.

**Tokens and login**
* Refresh tokens rotate; reusing a rotated token revokes the whole family; logout revokes the session.
* Login is rate-limited (429 with `Retry-After`); unknown accounts and wrong passwords get the same response.
* Registration cannot create an ADMIN, even when the body says `"role": "ADMIN"`.

**Administration**
* Invitations: created, accepted, single-use; revoked or replaced tokens rejected; an invitation stops working
  if the inviter is no longer an active admin; existing accounts must be promoted, not invited.
* Self-changes are refused. The last active admin is protected, including against two admins removing each
  other concurrently. Demotion is blocked while the admin has open assigned work.
* Categories: create, rename (shown on existing requests), deactivate (hidden from customers and blocked for new
  requests, kept on existing ones), reactivate; names unique ignoring case; every change audited with its actor.

**Concurrency, data integrity and search**
* A stale `expectedVersion` returns 409. A real optimistic-lock conflict between two transactions is detected
  rather than silently overwritten.
* Database constraints reject upper-case e-mails, unknown status values, working statuses without an assignee,
  and duplicate category names in another case.
* Every history table rejects UPDATE and DELETE (trigger).
* Full-text search uses stemming (`printers` matches `printer`), and `EXPLAIN` confirms the GIN index is used.

**Dashboard, validation and documentation**
* Dashboard totals reconcile with the stored requests, and the groups don't overlap.
* Validation and error format: field-level errors, malformed JSON, unknown enum values, out-of-range pagination,
  non-allow-listed sort fields, and the problem-details format with `traceId` and `instance`.
* The OpenAPI document and health endpoint are served.

## API-level checks (Postman / newman)

`docs/postman/SRMP.postman_collection.json` is a runnable walkthrough of the API: 44 requests with 55
assertions. Against the Docker Compose stack:

```bash
docker compose up -d --build
npx newman run docs/postman/SRMP.postman_collection.json \
  -e docs/postman/SRMP-local.postman_environment.json \
  --env-var adminEmail=<ADMIN_BOOTSTRAP_EMAIL> --env-var adminPassword=<ADMIN_BOOTSTRAP_PASSWORD>
```

Latest run (2026-12-18): 44/44 requests and 55/55 assertions passed.

## Manual testing with Swagger UI

Open `http://localhost:8080/swagger-ui.html`, log in with `POST /api/v1/auth/login`, and paste the
`accessToken` into **Authorize** (see [API.md](API.md#authorizing-in-swagger-ui)).
