# Permissions

Internal service that stores per-snippet permissions (who owns / can read which snippet) and searches users to share with. Its only client is the Snippets service.

## Internal only

The service does **not** validate JWTs. It is protected by the private network (nginx does not expose it and only Snippets reaches it, `PERMISSION_SERVICE_URL` on the Snippets side; never publish its port) and by a shared service token.

### Internal token

Every request must carry the header `X-Internal-Token` with the value of `INTERNAL_API_TOKEN` (the same value Snippets sends). The comparison is constant time. A missing or wrong token gets `401 {"error":"UNAUTHORIZED","message":"Missing or invalid internal token","details":[]}` and a `WARN` log line with the method and path (never the received value). Only `/actuator/health` and `/actuator/health/**` are exempt.

| Variable | Default | Description |
|---|---|---|
| `INTERNAL_API_TOKEN` | (none) | Shared secret, at least 32 random characters (a shorter one starts but logs a warning), e.g. `openssl rand -hex 32`. Never logged. |
| `INTERNAL_AUTH_ENABLED` | `true` | `false` turns the check off and logs one `WARN` at startup. Only for tests and local development. |

With `INTERNAL_AUTH_ENABLED=true` (the default) and a blank `INTERNAL_API_TOKEN` the service **refuses to start**. A value that is not a boolean (`true/false`, `on/off`, `yes/no`, `1/0`) also stops the startup instead of turning the check off.

## Health

Spring Boot Actuator exposes only `health`, on the application port and without the internal token:

| Path | Meaning |
|---|---|
| `GET /actuator/health/liveness` | The process is up (`livenessState`). Used by the Swarm healthcheck. |
| `GET /actuator/health/readiness` | Ready for traffic: `readinessState` plus its own PostgreSQL (`db`). Auth0 is deliberately not part of it. |
| `GET /actuator/health` | Overall status. |

Responses only carry `{"status": "UP"}` (or `DOWN` with `503`); details and components are hidden.

## Roles and actions

| Role | Meaning |
|---|---|
| `OWNER` | Creator of the snippet. Allowed for `READ`, `WRITE` and `SHARE`. |
| `READ` | Shared with the user. Allowed for `READ` only. |

A user has at most one permission per snippet (unique `userId` + `snippetId`).

## Endpoints

All JSON. `snippetId` is a UUID, `userId` is an opaque string (Auth0 `sub`, e.g. `auth0|123`).

### `/permissions`

| Method and path | Description |
|---|---|
| `POST /permissions` | Create a permission. Body `{"snippetId", "userId", "role"}` (`role` defaults to `READ`; `snippetRole` is accepted as an alias). `201` with `{id, userId, snippetId, role, createdAt}`. `409 {"error":"ALREADY_EXISTS"}` if it already exists. |
| `GET /permissions?userId=&role=` | Permissions of a user, `role` optional. Returns `[{snippetId, role}]`. |
| `GET /permissions/check?userId=&snippetId=&action=` | `action` is `READ` (default), `WRITE` or `SHARE`. Returns `{allowed, role}` (`role` is `null` when the user has no permission). |
| `GET /permissions/can-read?userId=&snippetId=` | Returns `{"canRead": boolean}`. |
| `GET /permissions/can-write?userId=&snippetId=` | Returns `{"canWrite": boolean}`. |
| `POST /permissions/share` | Body `{"ownerId", "targetUserId", "snippetId"}`. Only an `OWNER` can share (otherwise `403`); the target gets `READ` (an existing `OWNER` is not downgraded). Returns the target permission. |
| `GET /permissions/snippets/{snippetId}` | Users with access to a snippet: `[{userId, role}]`. |
| `DELETE /permissions/snippets/{snippetId}` | Deletes every permission of the snippet. `204`. |
| `GET /permissions/user/{userId}?role=` | Snippet ids of a user: `[uuid]`. |

Snippets currently calls: `POST /permissions`, `GET /permissions`, `GET /permissions/check`, `GET` and `DELETE /permissions/snippets/{snippetId}` and `GET /users`. The remaining routes (`share`, `user/{userId}`, `can-read`, `can-write`) are kept as part of the service contract but are not used by Snippets today. The singular `/permissions/snippet/{id}` alias was removed.

### Users search

`GET /users?search=&limit=` (default `limit` 10).

Returns `[{id, name, email}]`. `id` is the Auth0 `user_id` (the JWT `sub`), `name` falls back to nickname and then email. Search is a prefix match over name, email and nickname (Auth0 v3 needs at least 3 characters for a wildcard; shorter terms match exactly). A blank search returns the first `limit` users (max 100).

Environment variables:

| Variable | Required | Description |
|---|---|---|
| `USERS_PROVIDER` | no (default `none`) | `auth0` searches Auth0; `none` returns an empty list and logs a warning at startup. |
| `AUTH0_DOMAIN` | with `auth0` | Tenant domain, e.g. `tenant.us.auth0.com`. |
| `AUTH0_MGMT_CLIENT_ID` | with `auth0` | Machine to Machine app authorized on the Management API with scope `read:users`. |
| `AUTH0_MGMT_CLIENT_SECRET` | with `auth0` | Secret of that app. Never logged or returned. |
| `AUTH0_MGMT_CONNECT_TIMEOUT` | no (default `2s`) | Connect timeout of each call to Auth0. |
| `AUTH0_MGMT_READ_TIMEOUT` | no (default `5s`) | Read timeout of each call to Auth0. |

With `USERS_PROVIDER=auth0` the service fails to start if any of the three Auth0 variables is missing.

The Management API token (client credentials) is cached in memory until 60 s before it expires, so a search normally makes a single call; a `401` from the search drops the token, gets a new one and retries once. A search that also needs a new token makes two calls, so its worst case is twice the connect plus read timeouts (14 s with the defaults), which must stay below the read timeout Snippets uses towards this service. There are no other retries.

Auth0 failures are returned as `502` with `{"error": "USERS_PROVIDER_ERROR", "message": ...}` and logged as a `WARN`. The message says what failed without credentials or Auth0's response body: `Auth0 user search timed out`, `Auth0 token request failed: Auth0 is unreachable`, `Auth0 user search failed with status 429` (rate limit), and so on. Only `GET /users` depends on Auth0; permissions keep working while it is down.

Other variables: `PORT`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`.

## Running

```bash
INTERNAL_AUTH_ENABLED=false ./gradlew bootRun
# or, to try the token check locally:
INTERNAL_API_TOKEN=$(openssl rand -hex 32) ./gradlew bootRun
```

Needs PostgreSQL (`DB_URL`, default `jdbc:postgresql://localhost:5432/permissions_db`). The schema is managed by Hibernate (`ddl-auto=update`).

## Tests

```bash
./gradlew test    # unit and MVC tests (Testcontainers needs Docker)
./gradlew check   # Spotless, Checkstyle, tests and JaCoCo coverage gate
./gradlew build
```

## Quality gates

`./gradlew check` runs Spotless, Checkstyle, tests and a JaCoCo gate of at least 80% line coverage.

## Delivery and releases

Images are published to `ghcr.io/tp1-2-ingsis/permission-service`. Pull requests target `dev`.

| Event | Image | Deploy |
|---|---|---|
| Push to `dev` | Built from the commit: `dev-<sha7>` and `dev` | dev environment |
| Push to `main` | The `dev-<sha7>` image of the same commit is re-tagged as `<sha7>` and `latest`, without rebuilding. If it does not exist (hotfix straight to `main`) the workflow warns and builds it. | prod environment |
| Tag `vX.Y.Z` | `<sha7>` is re-tagged as `X.Y.Z`, and a GitHub release with generated notes is created | none |

The deploy runs `docker service update --detach=false`, so the job waits for the rollout and fails (with an error annotation) if Swarm rolls the update back or pauses it.

To promote and release:

1. Merge the pull requests into `dev` and check the dev environment.
2. Bump `version` in `build.gradle` (SemVer) in a pull request to `dev` if this is a new release.
3. Fast-forward `main` to `dev`, so prod runs exactly the commit that was tested on dev:
   ```bash
   git switch main && git pull --ff-only
   git merge --ff-only origin/dev
   git push origin main
   ```
4. Wait for the CD run on `main` to finish (it publishes `<sha7>` and deploys prod).
5. Tag that commit and push the tag. The release workflow checks that the tag is on `main`, publishes `permission-service:X.Y.Z` and creates the GitHub release:
   ```bash
   git tag -a v1.1.0 -m "v1.1.0"
   git push origin v1.1.0
   ```

Release notes are generated from the merged pull requests and grouped by label as configured in `.github/release.yml`.
