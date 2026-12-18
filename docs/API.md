# API reference

Three forms of the API documentation are available:

* **Swagger UI**: `http://localhost:8080/swagger-ui.html` (interactive; see "Authorizing in Swagger UI" below).
* **OpenAPI 3.1 document**: [`openapi.json`](openapi.json), exported from the running application. It is
  also served live at `/v3/api-docs`.
* **Postman collection**: [`postman/SRMP.postman_collection.json`](postman/SRMP.postman_collection.json),
  with the [local environment](postman/SRMP-local.postman_environment.json). Set `adminPassword` in the
  environment and run the collection in order. Its 44 requests walk through every feature, and 55 assertions
  check the expected responses. To run it from the command line:
  `npx newman run docs/postman/SRMP.postman_collection.json -e docs/postman/SRMP-local.postman_environment.json --env-var adminPassword=<password>`.

### Authorizing in Swagger UI

1. Call `POST /api/v1/auth/login` and copy the `accessToken` value (only the token, without quotes).
2. Click **Authorize**, paste it into `bearerAuth`, then click **Authorize** and **Close**. Swagger adds the
   `Bearer ` prefix itself.
3. Swagger does not check the token. If calls return 401, the token is wrong or has expired (after 15 minutes):
   log in again.

Base path: `/api/v1`. JSON request and response bodies. Except for registration, login and refresh, every endpoint
requires `Authorization: Bearer <accessToken>`. The interactive, authoritative contract is Swagger UI at
`/swagger-ui.html` (OpenAPI document at `/v3/api-docs`).

## Authentication and profile

| Method | Endpoint | Access | Purpose |
|---|---|---|---|
| POST | `/auth/register` | Public | Create a CUSTOMER account (201). Any `role` field is ignored. |
| POST | `/auth/login` | Public | Return an access token and a refresh token. 401 on bad credentials; 429 when rate-limited. |
| POST | `/auth/refresh` | Public (refresh token) | Rotate the refresh token and issue a new access token. |
| POST | `/auth/invitations/accept` | Public (invitation token) | Redeem an admin invitation: creates the ADMIN account (201). |
| POST | `/auth/logout` | Authenticated | Revoke the session (refresh-token family) of the given token (204). |
| GET | `/users/me` | Authenticated | Current user's profile. |

```http
POST /api/v1/auth/login
{"email": "jane.doe@example.com", "password": "Str0ngPassw0rd"}

200 OK
{"tokenType": "Bearer", "accessToken": "eyJ...", "accessTokenExpiresAt": "2026-12-17T10:15:00Z",
 "refreshToken": "3q2-...", "refreshTokenExpiresAt": "2026-12-24T10:00:00Z"}
```

Refresh and logout take `{"refreshToken": "..."}`. Refresh tokens are single-use. Presenting a used token again
is treated as theft: the whole session is revoked and the caller must log in again.

## Service requests

| Method | Endpoint | Access | Purpose |
|---|---|---|---|
| POST | `/requests` | CUSTOMER | Create a request (201 with `Location`). The owner is the authenticated user. |
| GET | `/requests` | CUSTOMER, ADMIN | List: customers see only their own, admins see all. |
| GET | `/requests/{id}` | Owner, ADMIN | Request details. Another customer's request returns 404. |
| GET | `/requests/{id}/history` | Owner, ADMIN | Status history, oldest first. |
| GET | `/requests/{id}/assignment-history` | Owner, ADMIN | Assignment history, oldest first. |
| PATCH | `/requests/{id}/assignment` | ADMIN | Assign or reassign to an active administrator. |
| PATCH | `/requests/{id}/status` | ADMIN | Change status, with an optional comment. |

```http
POST /api/v1/requests
{"title": "Router not connecting", "description": "Office router drops connection intermittently.",
 "categoryId": 3, "priority": "HIGH"}

PATCH /api/v1/requests/{id}/assignment
{"assigneeId": "<administrator uuid>", "comment": "Assigned to the network support administrator."}

PATCH /api/v1/requests/{id}/status
{"status": "IN_PROGRESS", "comment": "Investigation has started.", "expectedVersion": 1}
```

`expectedVersion` is optional on both PATCH operations. When it is sent and the request has changed since that
version was read, the change is rejected with 409. Every response includes the request's current `version`.
Concurrent writes are detected either way through optimistic locking.

### Lifecycle

| Current | Allowed next |
|---|---|
| OPEN | ASSIGNED (through `/assignment` only), CANCELLED |
| ASSIGNED | IN_PROGRESS, CANCELLED |
| IN_PROGRESS | ON_HOLD, RESOLVED |
| ON_HOLD | IN_PROGRESS |
| RESOLVED | IN_PROGRESS (reopen), CLOSED |
| CLOSED, CANCELLED | none (terminal) |

The first assignment moves OPEN to ASSIGNED and writes both an assignment-history and a status-history record.
Reassignment only changes the assignee and writes an assignment-history record. `resolvedAt` is set on
entering RESOLVED and cleared on reopening.

### List filters

`GET /requests?status=OPEN&categoryId=3&priority=HIGH&assigneeId={uuid}&q=printer&from=2026-12-01&to=2026-12-17&page=0&size=20&sort=createdAt,desc`

* Filters are optional and combine with AND. `from` and `to` are inclusive calendar dates in UTC.
* `q` is a PostgreSQL full-text search over title and description (English stemming, so `printers` matches
  `printer`).
* `page >= 0` and `1 <= size <= 100`; values outside these ranges return 400.
* `sort` is `field[,asc|desc]` with field one of `createdAt` (default, descending), `updatedAt`, `priority`,
  `status` or `title`.

Response envelope: `{"content": [...], "page": 0, "size": 20, "totalElements": 42, "totalPages": 3}`.

## Administration and reference data

| Method | Endpoint | Access | Purpose |
|---|---|---|---|
| GET | `/admin/users?role=ADMIN&active=true` | ADMIN | List accounts (paginated); this filter gives the eligible assignees. |
| GET | `/admin/dashboard` | ADMIN | Aggregates (below). |
| GET | `/categories` | Authenticated | Active request categories. |
| POST | `/categories` | ADMIN | `{"name": "Printing"}`: create an active category (201). Names are trimmed, 2–100 characters, unique regardless of case (409). |
| PATCH | `/categories/{id}` | ADMIN | `{"name": "..."}`: rename. The new name shows on existing requests too; changing only the letter case is allowed; another category's name returns 409. |
| PATCH | `/categories/{id}/active` | ADMIN | `{"active": false\|true}`: deactivate or reactivate. Inactive categories are hidden from `GET /categories` and rejected for new requests (400), but existing requests keep them and can still be filtered by them. |
| GET | `/admin/categories` | ADMIN | All categories, including inactive ones, with their `active` flag. |
| GET | `/admin/categories/{id}/history` | ADMIN | Category audit trail, oldest first (`CREATED`, `RENAMED`, `DEACTIVATED`, `REACTIVATED`), with actor and optional comment. Create, rename and active requests accept an optional `"comment"`. |

### Account administration and onboarding

| Method | Endpoint | Access | Purpose |
|---|---|---|---|
| PATCH | `/admin/users/{id}/role` | ADMIN | `{"role": "ADMIN"\|"CUSTOMER", "comment"}`: promote or demote. Takes effect on the user's next request. |
| PATCH | `/admin/users/{id}/active` | ADMIN | `{"active": false\|true, "comment"}`: deactivate (immediate lockout; refresh tokens revoked) or reactivate. |
| GET | `/admin/users/{id}/history` | ADMIN | Account audit trail, oldest first (`ROLE_CHANGED`, `DEACTIVATED`, `REACTIVATED`, `CREATED_BY_INVITATION`). |
| POST | `/admin/invitations` | ADMIN | `{"email"}`: invite an administrator (201). The response holds the one-time `invitationToken`. |
| GET | `/admin/invitations?status=PENDING` | ADMIN | List invitations (status: PENDING, ACCEPTED, REVOKED, EXPIRED), newest first. Tokens are never listed. |
| POST | `/admin/invitations/{id}/revoke` | ADMIN | Revoke an open invitation. |

```http
POST /api/v1/admin/invitations
{"email": "new.admin@koonage.com"}

201 Created
{"invitation": {"id": "...", "email": "new.admin@koonage.com", "status": "PENDING", "invitedBy": {...},
                "createdAt": "...", "expiresAt": "..."},
 "invitationToken": "Vb9...one-time-secret"}

POST /api/v1/auth/invitations/accept
{"invitationToken": "Vb9...", "fullName": "Alex Admin", "password": "Str0ngPassw0rd"}
```

Rules:
* Setting the current role or state is a no-op (200), and nothing is audited.
* 409 when the target is your own account, is the last active administrator, or (for demotion) still has open
  assigned requests (ASSIGNED, IN_PROGRESS, ON_HOLD or RESOLVED).
* Inviting an address that already has an account returns 409; promote it instead. Inviting an address that
  has an open invitation revokes the old one.
* Accepting returns 400 (`errors[0].field = invitationToken`) for an unknown, expired, revoked or used token, or
  if the inviting administrator is no longer active.

```json
{"totalRequests": 120,
 "countsByStatus": {"OPEN": 10, "ASSIGNED": 8, "IN_PROGRESS": 20, "ON_HOLD": 2, "RESOLVED": 30, "CLOSED": 45, "CANCELLED": 5},
 "pendingTotal": 40, "resolvedTotal": 75, "cancelledTotal": 5,
 "countsByPriority": {"LOW": 30, "MEDIUM": 50, "HIGH": 30, "CRITICAL": 10},
 "countsByCategory": [{"categoryId": 3, "categoryName": "Network & Connectivity", "total": 25}]}
```

Pending is OPEN + ASSIGNED + IN_PROGRESS + ON_HOLD, resolved is RESOLVED + CLOSED, and cancelled is CANCELLED.
These groups don't overlap and always add up to `totalRequests`, because all counts are read from one database
snapshot.

## Errors

Every error is an RFC 9457 problem (`application/problem+json`) with a `traceId`, which is also returned in the
`X-Request-Id` header:

```json
{"type": "about:blank", "title": "Bad Request", "status": 400, "detail": "Request validation failed",
 "instance": "/api/v1/requests", "traceId": "3f1c2a9e-...",
 "errors": [{"field": "title", "message": "size must be between 5 and 150"}]}
```

| Situation | Status |
|---|---|
| Malformed JSON or validation failure | 400 |
| Missing, invalid or expired access token; bad credentials; invalid refresh token | 401 |
| Authenticated user lacks the required role | 403 |
| Request does not exist or belongs to another customer | 404 |
| Invalid status transition, duplicate e-mail, same assignee, or concurrent modification | 409 |
| Too many login attempts (`Retry-After` header) | 429 |
| Unexpected server failure (details are logged, never returned) | 500 |

## Validation rules

| Field | Rule |
|---|---|
| title | Required, trimmed, 5–150 characters |
| description | Required, trimmed, 10–5,000 characters |
| categoryId | Must reference an existing active category |
| priority | LOW, MEDIUM, HIGH or CRITICAL |
| email | Valid format, normalised to lower case, unique |
| password | 8–72 characters (at most 72 bytes in UTF-8), with at least one letter and one digit |
| comment | Optional, at most 1,000 characters |
