# Data model

PostgreSQL 16, managed by Flyway (`src/main/resources/db/migration`). Hibernate only validates the schema
(`ddl-auto=validate`) and never changes it. Timestamps are `TIMESTAMPTZ` in UTC. Foreign keys are
`ON DELETE RESTRICT`: users are deactivated, never deleted, so their history is preserved.

## Entity relationship diagram

```mermaid
erDiagram
    users ||--o{ service_requests : "creates (customer_id)"
    users |o--o{ service_requests : "is assigned (assignee_id)"
    categories ||--o{ service_requests : categorises
    service_requests ||--o{ request_status_history : "status changes"
    service_requests ||--o{ request_assignment_history : "assignment changes"
    users ||--o{ request_status_history : "changed_by"
    users ||--o{ request_assignment_history : "assigned_by / previous / new assignee"
    users ||--o{ refresh_tokens : sessions
    users ||--o{ admin_invitations : "invited_by / accepted_user / revoked_by"
    users ||--o{ user_account_history : "subject / changed_by"
    categories ||--o{ category_history : "changes"
    users ||--o{ category_history : "changed_by"

    users {
        uuid id PK
        varchar email UK "lower case"
        varchar password_hash "BCrypt"
        varchar full_name
        varchar role "CUSTOMER | ADMIN"
        boolean active
        timestamptz created_at
        timestamptz updated_at
    }
    categories {
        bigint id PK
        varchar name UK "unique ignoring case"
        boolean active
        timestamptz created_at
    }
    service_requests {
        uuid id PK
        varchar title
        varchar description
        bigint category_id FK
        varchar priority "LOW..CRITICAL"
        varchar status "OPEN..CANCELLED"
        uuid customer_id FK
        uuid assignee_id FK "nullable"
        bigint version "optimistic lock"
        timestamptz created_at
        timestamptz updated_at
        timestamptz resolved_at "nullable"
    }
    request_status_history {
        bigint id PK
        uuid request_id FK
        varchar from_status "null for initial OPEN"
        varchar to_status
        uuid changed_by FK
        varchar comment
        timestamptz changed_at
    }
    request_assignment_history {
        bigint id PK
        uuid request_id FK
        uuid previous_assignee_id FK
        uuid new_assignee_id FK
        uuid assigned_by FK
        varchar comment
        timestamptz assigned_at
    }
    refresh_tokens {
        uuid id PK
        uuid user_id FK
        varchar token_hash UK "SHA-256"
        uuid family_id
        timestamptz expires_at
        timestamptz revoked_at
        timestamptz created_at
    }
    admin_invitations {
        uuid id PK
        varchar email
        varchar token_hash UK "SHA-256"
        uuid invited_by FK
        timestamptz expires_at
        timestamptz accepted_at
        uuid accepted_user_id FK
        timestamptz revoked_at
        uuid revoked_by FK
    }
    user_account_history {
        bigint id PK
        uuid user_id FK
        varchar action
        varchar from_value
        varchar to_value
        uuid changed_by FK
        varchar comment
        timestamptz changed_at
    }
    category_history {
        bigint id PK
        bigint category_id FK
        varchar action
        varchar from_value
        varchar to_value
        uuid changed_by FK
        varchar comment
        timestamptz changed_at
    }
```

The four `*_history` tables are append-only (see below).

## Tables

### users
| Column | Type | Notes |
|---|---|---|
| id | UUID PK | |
| email | VARCHAR(254) | Unique; `CHECK (email = lower(email))` |
| password_hash | VARCHAR(100) | BCrypt |
| full_name | VARCHAR(120) | |
| role | VARCHAR(20) | `CHECK IN ('CUSTOMER','ADMIN')` |
| active | BOOLEAN | Inactive users cannot authenticate or be assigned |
| created_at, updated_at | TIMESTAMPTZ | |

### refresh_tokens
| Column | Type | Notes |
|---|---|---|
| id | UUID PK | |
| user_id | UUID FK → users | |
| token_hash | VARCHAR(64) | SHA-256 of the token, unique; the token itself is never stored |
| family_id | UUID | Shared by all tokens rotated from one login; revoked together on reuse or logout |
| expires_at, revoked_at, created_at | TIMESTAMPTZ | |

### categories
| Column | Type | Notes |
|---|---|---|
| id | BIGINT identity PK | |
| name | VARCHAR(100) | Unique regardless of case (`uk_categories_name_ci` on `lower(name)`). Seeded by V2; admins add more with `POST /api/v1/categories` |
| active | BOOLEAN | Only active categories accept new requests. Categories are deactivated (`PATCH /api/v1/categories/{id}/active`), never deleted |
| created_at | TIMESTAMPTZ | |

### service_requests
| Column | Type | Notes |
|---|---|---|
| id | UUID PK | |
| title | VARCHAR(150) | |
| description | VARCHAR(5000) | |
| category_id | BIGINT FK → categories | |
| priority | VARCHAR(20) | `CHECK IN ('LOW','MEDIUM','HIGH','CRITICAL')` |
| status | VARCHAR(20) | `CHECK IN (...)` all seven statuses |
| customer_id | UUID FK → users | Owner; never changes |
| assignee_id | UUID FK → users | Nullable |
| version | BIGINT | Optimistic lock |
| created_at, updated_at | TIMESTAMPTZ | |
| resolved_at | TIMESTAMPTZ | Nullable |

The database also enforces these lifecycle invariants:
* `resolved_at` is set exactly when the status is RESOLVED or CLOSED;
* an OPEN request has no assignee;
* every status other than OPEN or CANCELLED has an assignee.

### request_status_history (append-only)
| Column | Type | Notes |
|---|---|---|
| id | BIGINT identity PK | Insertion order breaks timestamp ties |
| request_id | UUID FK → service_requests | |
| from_status | VARCHAR(20) | NULL for the initial OPEN entry |
| to_status | VARCHAR(20) | |
| changed_by | UUID FK → users | The authenticated actor |
| comment | VARCHAR(1000) | |
| changed_at | TIMESTAMPTZ | |

### request_assignment_history (append-only)
| Column | Type | Notes |
|---|---|---|
| id | BIGINT identity PK | |
| request_id | UUID FK → service_requests | |
| previous_assignee_id | UUID FK → users | NULL for the first assignment |
| new_assignee_id | UUID FK → users | |
| assigned_by | UUID FK → users | The authenticated actor |
| comment | VARCHAR(1000) | |
| assigned_at | TIMESTAMPTZ | |

Both history tables are protected by a `BEFORE UPDATE OR DELETE` trigger that raises an error. The application
maps them as Hibernate `@Immutable` entities, and their repositories expose only `save` and find methods. History
rows are written by a synchronous listener inside the same transaction as the change they record, so a change
and its audit record are committed or rolled back together.

### admin_invitations
| Column | Type | Notes |
|---|---|---|
| id | UUID PK | |
| email | VARCHAR(254) | Lower case; at most one open invitation per address (partial unique index) |
| token_hash | VARCHAR(64) | SHA-256 of the one-time token, unique; the token itself is never stored |
| invited_by | UUID FK → users | |
| created_at, expires_at | TIMESTAMPTZ | |
| accepted_at, accepted_user_id | TIMESTAMPTZ, UUID FK → users | Set together on acceptance |
| revoked_at, revoked_by | TIMESTAMPTZ, UUID FK → users | An invitation is either accepted or revoked, never both |

### user_account_history (append-only)
| Column | Type | Notes |
|---|---|---|
| id | BIGINT identity PK | |
| user_id | UUID FK → users | The account that changed |
| action | VARCHAR(30) | `ROLE_CHANGED`, `DEACTIVATED`, `REACTIVATED`, `CREATED_BY_INVITATION` |
| from_value, to_value | VARCHAR(20) | For example `CUSTOMER` → `ADMIN`, or `ACTIVE` → `INACTIVE` |
| changed_by | UUID FK → users | The acting administrator (the inviter, for invitations) |
| comment | VARCHAR(1000) | |
| changed_at | TIMESTAMPTZ | |

Protected by the same append-only trigger as the request history tables.

### category_history (append-only)
| Column | Type | Notes |
|---|---|---|
| id | BIGINT identity PK | |
| category_id | BIGINT FK → categories | |
| action | VARCHAR(20) | `CREATED`, `RENAMED`, `DEACTIVATED`, `REACTIVATED` |
| from_value, to_value | VARCHAR(100) | Old and new name for renames; `ACTIVE`/`INACTIVE` for state changes |
| changed_by | UUID FK → users | The acting administrator |
| comment | VARCHAR(1000) | |
| changed_at | TIMESTAMPTZ | |

Categories seeded by V2 predate this table, so they have no `CREATED` entry.

## Indexes

| Index | Purpose |
|---|---|
| `uk_users_email` (unique) | Login lookup and uniqueness |
| `idx_sr_customer_created (customer_id, created_at DESC)` | Customer request list |
| `idx_sr_created (created_at DESC)` | Administrator list with the default sort |
| `idx_sr_status (status)` | Status filters and dashboard counts |
| `idx_sr_assignee_status (assignee_id, status)` | Administrator work queue |
| `idx_sr_category (category_id)` | Category filtering |
| `idx_sr_fulltext` GIN on `to_tsvector('english', title \|\| ' ' \|\| description)` | Keyword search |
| `idx_rsh_request_changed (request_id, changed_at)` | Status timeline |
| `idx_rah_request_assigned (request_id, assigned_at)` | Assignment timeline |
| `uk_refresh_tokens_hash`, `idx_refresh_tokens_family`, `idx_refresh_tokens_user` | Token lookup and family revocation |

Keyword search calls `sr_search_matches(title, description, query)`, a simple SQL function that PostgreSQL inlines
so the planner can use `idx_sr_fulltext`. A persistence test checks this with `EXPLAIN`.

## Migrations

| Version | Content |
|---|---|
| V1 | Tables, constraints, indexes, search function and append-only triggers |
| V2 | Seed categories |
| V3 | Administrator invitations and account history |
| V4 | Case-insensitive unique category names |
| V5 | Category history |

Add new changes as new versioned migrations; never edit an applied one. Keep migrations backward compatible
(expand, migrate, contract) so rolling deployments remain safe.
