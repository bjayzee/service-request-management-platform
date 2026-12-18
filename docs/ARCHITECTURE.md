# Technical architecture and decisions

## Overview

SRMP is a **modular monolith**: one stateless Spring Boot application backed by PostgreSQL, and organised by
business feature. It is backend-only; clients use the REST API, and Swagger UI provides interactive
exploration.

```mermaid
flowchart LR
    client["API client / Swagger UI"] -->|HTTPS, JSON, Bearer JWT| app
    subgraph app["SRMP (Spring Boot 4.2, Java 21)"]
        direction TB
        filters["TraceIdFilter → Spring Security filter chain<br/>(JWT validation, role rules)"]
        web["Controllers (DTOs, validation)"]
        svc["Services (business rules, transactions,<br/>method security)"]
        repo["Repositories (JPA, ownership-scoped queries)"]
        filters --> web --> svc --> repo
    end
    repo -->|JDBC, HikariCP| db[("PostgreSQL 16<br/>Flyway-managed schema")]
```

## Modules

```mermaid
flowchart TD
    auth --> user
    auth --> common
    administration --> user
    administration --> request
    administration --> common
    history --> request
    history --> user
    dashboard --> request
    request --> user
    request --> category
    request --> common
    category --> user
    category --> common
    user --> common
    auth -. "listens: UserDeactivatedEvent" .-> user
    history -. "listens: status / assignment events" .-> request
```

| Package | Responsibility |
|---|---|
| `auth` | Registration, login, JWT access tokens, refresh-token rotation and reuse detection, login rate limiting, session revocation |
| `user` | User entity and roles, profile, admin listing, initial administrator bootstrap |
| `administration` | Admin invitations, role changes, (de)activation, account audit trail |
| `category` | Category reference data: create, rename, (de)activate, category audit trail |
| `request` | Service requests: lifecycle state machine, assignment, search, filters; publishes change events |
| `history` | Append-only status and assignment history, written by in-transaction event listeners |
| `dashboard` | Aggregate queries over requests |
| `common` | Security configuration, JWT, error handling (RFC 9457), trace IDs, pagination, OpenAPI |

The package graph has no cycles. Where a lower module must react to a higher one (history recording request
changes, auth revoking sessions when a user is deactivated), the higher module publishes an event and the lower
one listens. The publisher never depends on the listener.

Within each module the layering is strict. Controllers handle HTTP, the authentication context and DTO
validation. Services own business rules and transaction boundaries. Repositories own persistence. JPA entities
are never serialised; every response is an explicit DTO record.

## Key flows

**Authenticated request.**
1. `TraceIdFilter` assigns an `X-Request-Id`.
2. Spring Security validates the JWT's signature (HS256), expiry and issuer.
3. `ActiveUserJwtAuthenticationConverter` loads the user's **current** role and active flag from the database
   (a primary-key lookup).
4. URL rules check the role.
5. The service method re-checks the role with `@PreAuthorize`.
6. The repository query scopes results to the owner for customers.

**Status change.**
1. The service loads the request, checks the optional `expectedVersion`, and applies the state machine
   (`RequestStatus` transition table).
2. It publishes `RequestStatusChangedEvent`.
3. The history listener inserts the audit row.
4. The `@Version` optimistic lock is checked on flush.

All of this happens in one transaction, so a change and its audit record are committed or rolled back together.

**Refresh-token rotation.** The token row is locked (`SELECT … FOR UPDATE`), revoked and replaced in the same
family. Presenting an already-revoked token revokes the whole family. That revocation commits even though the
call fails (`noRollbackFor`).

## Decisions and trade-offs

| Decision | Reason | Trade-off accepted |
|---|---|---|
| Modular monolith, feature packages | Simple deployment and testing; clear boundaries keep later extraction possible | One deployable; module boundaries enforced by convention, not the build |
| PostgreSQL + Flyway; Hibernate `ddl-auto=validate` | Relational integrity and transactions fit ownership, assignment and audit; migrations are reviewable and repeatable | Schema changes need a migration |
| Business invariants also enforced in the database | CHECK constraints (status/priority/role values, `resolved_at` ⇔ RESOLVED/CLOSED, OPEN ⇔ unassigned), FKs `ON DELETE RESTRICT`, case-insensitive unique names | Some rules exist twice (Java and SQL) |
| Append-only audit tables | `@Immutable` entities, insert/read-only repositories, plus `BEFORE UPDATE OR DELETE` triggers | More storage; corrections are new entries, not edits |
| Audit written by synchronous in-transaction event listeners | Keeps `request` and `category` free of dependencies on `history`; atomic with the change | The listener must stay synchronous (documented in code) |
| Explicit state machine (`RequestStatus`) | Easy to reason about and test exhaustively (49 transition pairs) | Less flexible; new workflows need code changes |
| Optimistic locking (`@Version`) + optional `expectedVersion` | Detects concurrent writes and lost updates across read-modify-write cycles | Clients must retry on 409 |
| JWT access tokens (15 min) + opaque rotating refresh tokens (7 days, hashed) | Stateless API instances; theft of a refresh token is detected on reuse | Access tokens cannot be revoked individually, which is why they are short-lived |
| Role and active flag reloaded from the database on every request | Deactivation and demotion take effect immediately, not when the token expires | One indexed lookup per request |
| Ownership enforced in repository queries | `findByIdAndCustomerId`, customer search always ANDs `customer_id`; another customer's request returns 404 | None significant |
| PostgreSQL full-text search (GIN expression index, inlined SQL function) | Meets keyword-search needs without extra infrastructure; index use verified by a test | English stemming only; no ranking |
| Offset pagination with allow-listed sorting | Simple; safe against injection | Deep pages slow down at very large volumes (keyset pagination is the upgrade path) |
| Two roles only; admins onboarded by invitation or promotion | Matches scope; the invitee chooses their own password | No email delivery: the one-time invitation token is shared out of band |
| In-memory login rate limiter | No extra infrastructure for the first release | Per instance: needs a shared store behind a load balancer |
| Spring Boot 4.2 (the brief said 3.x) | The project was generated on 4.2; 3.x is past open-source support | Boot 4 changes package names (Jackson 3, modular test starters) |
| Plain mapping methods instead of MapStruct | Few, simple DTOs; no extra annotation processor alongside Lombok | Mapping code is hand-written |
| Backend only | Effort stays on API correctness, security and tests | Swagger UI is the only UI |

## Security summary

* BCrypt (work factor 12, configurable) for passwords; SHA-256 hashes for refresh and invitation tokens.
* The JWT signing key comes from the environment (`JWT_SECRET`), and startup fails if it is shorter than 256 bits.
* Roles and identities come only from the validated token and the database; client-supplied roles or IDs are
  ignored.
* Role checks happen at the URL level and again in method security; ownership checks happen in queries.
* Login is rate-limited per IP and per account. Unknown accounts and wrong passwords get the same response and
  similar timing (a dummy BCrypt comparison).
* RFC 9457 errors with a trace ID; stack traces, SQL and exception messages are never returned.
* Stateless sessions, CSRF disabled (no cookies), CORS restricted to configured origins, and default security
  headers plus `Referrer-Policy: no-referrer`.
* DTO `toString()` methods redact passwords and tokens, so they never reach logs.

## Scalability path

The target workload (100,000 users, thousands of requests a day) fits one well-indexed PostgreSQL instance and
a few stateless application instances. Scale-up options, to adopt only when measurements call for them: more
instances behind a load balancer (and a shared rate-limit store); query and pool tuning, then PgBouncer or read
replicas; a short-lived cache for the dashboard; keyset pagination; OpenSearch if search needs outgrow
PostgreSQL; and a transactional outbox with a queue once notifications are in scope.

## Known risks and mitigations

| Risk | Mitigation |
|---|---|
| Leaked JWT secret | Secret only in the environment or a secrets manager; rotation invalidates all access tokens within 15 minutes |
| Cross-customer data exposure | Repository-level ownership filters; negative integration tests |
| Audit inconsistency | Single transaction for change and audit; append-only tables with triggers |
| Concurrent admin updates | Optimistic locking (409); pessimistic locks for token rotation and last-admin protection |
| Losing every administrator | Self-changes refused; the last active admin cannot be demoted or deactivated (serialised by row locks) |
| Login abuse | Rate limiting with `Retry-After`; uniform failure responses |
| Sensitive data in logs | Redacted `toString()`; no SQL or parameter logging; structured logs with trace IDs |
