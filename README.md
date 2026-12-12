# Uptime Monitor

A REST API that monitors websites and APIs: it checks them on a schedule, stores the results in PostgreSQL
and (in later steps) raises alerts when a service goes down.

> **Status:** step 3 of 6. Targets are checked automatically, and the API reports uptime, response times
> and outages. Alerts are the next step.

## Status page

Open <http://localhost:8090> for a status page that shows every monitored service: an overall banner, the
latest checks as coloured bars, uptime and average response time. Click a service to see its statistics and
outages, or add and remove services. It refreshes every 15 seconds.

It is plain HTML, CSS and JavaScript in `src/main/resources/static`, with no build step. It only calls the
REST API below, the same way any other client would.

## How it works

```
 Client ──► REST API ──► PostgreSQL ◄── Check runner (every 10 s) ──► monitored websites
                          targets          finds targets that are due,
                          check_results    calls them in parallel, stores the results
```

Every 10 seconds the check runner asks the database which enabled targets are due (never checked, or their
interval has passed). It calls each one on its own virtual thread and stores the status code, response time
and, if the call failed, a readable error:

| What happened | Stored as |
|---|---|
| Expected status code | `UP` |
| Another status code, e.g. 500 | `DOWN`, "Expected status 200 but got 500" |
| Host name does not exist | `DOWN`, "DNS lookup failed: host not found" |
| Nothing listening on the port | `DOWN`, "Connection refused" |
| No answer within 10 s | `DOWN`, "No response before the timeout" |
| Expired, untrusted or mismatched certificate | `DOWN`, e.g. "TLS error: certificate has expired" |

## Tech stack

- Java 21, Spring Boot 4 (Web MVC, Data JPA, Validation, Actuator)
- PostgreSQL 18, schema managed with Flyway migrations
- OpenAPI / Swagger UI (springdoc)
- JUnit 5 and MockMvc, tested against a real embedded PostgreSQL

## API

| Method | Path | Description |
|---|---|---|
| `GET` | `/api/targets` | List all targets |
| `GET` | `/api/targets/{id}` | Get one target |
| `POST` | `/api/targets` | Create a target (`201 Created` with a `Location` header) |
| `PUT` | `/api/targets/{id}` | Replace a target |
| `DELETE` | `/api/targets/{id}` | Delete a target and its history (`204 No Content`) |
| `GET` | `/api/targets/{id}/checks?limit=50` | Latest check results, newest first (`limit` 1–1000) |
| `GET` | `/api/targets/{id}/stats?period=24h` | Uptime %, average, p95, min and max response time |
| `GET` | `/api/targets/{id}/incidents?period=30d` | Outages: start, end, duration, first error |
| `GET` | `/api/overview?period=24h` | Every target with its current status and uptime |
| `GET` | `/actuator/health` | Health of the application itself |

Interactive documentation for developers: <http://localhost:8090/swagger-ui.html>

Example request:

```bash
curl -X POST http://localhost:8090/api/targets \
  -H 'Content-Type: application/json' \
  -d '{"name": "Wikipedia", "url": "https://www.wikipedia.org", "intervalSeconds": 60}'
```

| Field | Required | Default | Rules |
|---|---|---|---|
| `name` | yes | | 1–100 characters |
| `url` | yes | | `http` or `https`, unique |
| `intervalSeconds` | no | `60` | 60–86400 |
| `expectedStatus` | no | `200` | 100–599 |
| `enabled` | no | `true` | |

Errors use the standard *problem details* format (RFC 9457), for example:

```json
{"status": 400, "title": "Bad Request", "detail": "One or more fields are invalid",
 "errors": {"intervalSeconds": "must be greater than or equal to 60"}}
```

`404` for an unknown id, `409` for a URL that is already monitored.

`period` is `24h`, `7d` or `30d`. Example responses:

```json
GET /api/targets/5/stats
{"targetId": 5, "period": "24h", "totalChecks": 3, "upChecks": 2, "uptimePercent": 66.67,
 "avgResponseMs": 23, "p95ResponseMs": 37, "minResponseMs": 6, "maxResponseMs": 39, ...}

GET /api/targets/5/incidents
[{"startedAt": "2026-12-11T19:54:04Z", "endedAt": "2026-12-11T19:55:04Z", "ongoing": false,
  "durationSeconds": 60, "failedChecks": 1, "firstError": "Connection refused"}]
```

Response times only count checks that got an HTTP response, because a 10-second timeout says nothing about
how fast the server is. An incident is a run of consecutive `DOWN` checks; it ends at the first `UP` check.

## Running locally

**Without Docker** (temporary database, emptied on every restart):

```bash
./mvnw spring-boot:test-run -Dspring-boot.run.main-class=dev.uptime.monitor.LocalUptimeMonitorApplication
```

**With Docker** (data is kept between restarts):

```bash
docker compose up -d
./mvnw spring-boot:run
```

The API listens on port `8090` (override with `PORT`). Database settings can be overridden with
`DB_URL`, `DB_USER` and `DB_PASSWORD`. Check timeouts, the poll interval and the User-Agent are under
`monitor` in `application.yaml`.

Good targets to try, all built for testing:

| URL | Expected result |
|---|---|
| `https://httpbin.org/status/500` | `DOWN`, status 500 |
| `https://expired.badssl.com` | `DOWN`, certificate has expired |
| `https://self-signed.badssl.com` | `DOWN`, certificate is not trusted |
| `https://wrong.host.badssl.com` | `DOWN`, certificate does not match the host name |
| `https://anything.invalid` | `DOWN`, DNS lookup failed |

## Tests

```bash
./mvnw test
```

The tests start a real PostgreSQL server, so the Flyway migrations, constraints and queries are tested
against the same database type that runs in production. The check tests run a small local HTTP server that
answers with 200, 500 or not at all, so every kind of failure is tested without depending on the internet.

## Design decisions

- **Flyway owns the schema.** Hibernate only validates that the entities match it (`ddl-auto: validate`),
  so every schema change is a versioned, reviewable SQL file.
- **Separate request and response types** (DTOs) instead of exposing the JPA entity, so the database
  model can change without breaking API clients.
- **Network calls happen outside database transactions,** so a target that takes 10 s to time out does not
  hold a database connection meanwhile.
- **Checks run in parallel on virtual threads.** One slow target does not delay the others, and the next
  round only starts when the current one is finished (`fixedDelay`), so a target is never checked twice at
  the same time.
- **Which targets are due is decided in SQL,** so only those rows are loaded.
- **JPA for objects, SQL for reports.** Creating and updating targets uses JPA. The statistics are plain SQL
  through `JdbcClient`, so PostgreSQL does the work: `FILTER` for counting by status, `percentile_cont` for
  the 95th percentile, window functions (`lag`, running `sum`) to group consecutive failures into incidents,
  and `LATERAL` joins for the overview.
- **The database enforces the rules too.** `CHECK` and `UNIQUE` constraints back up the input validation,
  and a unique URL holds even when two requests arrive at the same time.

## Roadmap

1. ~~REST API and database for targets~~
2. ~~Scheduled HTTP checks that store status code, response time and errors~~
3. ~~Uptime, response-time statistics and incidents~~
4. Alerts to Discord when a target goes down or recovers
5. Authentication with JWT, one set of targets per user
6. Status-page aggregation, CI with GitHub Actions, deployment

## Known limitations

- Anyone who can call the API can make the server request any URL, including addresses on its own network
  (server-side request forgery). This is acceptable while the API runs locally; it is addressed together
  with authentication in step 5.
- Check results older than 90 days (`monitor.retention`) are deleted every night, so statistics only go back
  that far.
