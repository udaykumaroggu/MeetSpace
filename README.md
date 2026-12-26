# MeetSpace — Production-Oriented Meeting Room Reservation REST API

MeetSpace is a Spring Boot backend for managing meeting rooms, checking availability, making reservations, and cancelling bookings. It demonstrates REST API design, production-oriented safeguards, database migration management, validation, consistent errors, request correlation, idempotency and concurrency control.

## 1. Run the project on Windows using VS Code

Extract the ZIP and open the **MeetSpace** folder containing pom.xml.

In the VS Code terminal:

```powershell
mvn spring-boot:run
```

If Maven is not in your PATH but you installed it at the previously suggested location, use:

```powershell
& "$env:USERPROFILE\maven\apache-maven-3.9.9\bin\mvn.cmd" spring-boot:run
```

Alternatively, double-click run.bat.

Wait for **Started MeetSpaceApplication**, then open:

- http://localhost:8082/
- http://localhost:8082/api/v1/rooms
- http://localhost:8082/api/v1/bookings
- http://localhost:8082/api/v1/summary
- http://localhost:8082/actuator/health

The server runs on port 8082 to avoid conflicting with ServiceDesk (8080) and CourseHub (8081). Keep the terminal open while accessing these URLs.

**Prerequisites:** Java JDK 17 or later and Maven; Maven downloads dependencies on the first run. H2 is embedded. No separate database server is necessary for local use.

Build a runnable JAR:

```powershell
mvn clean package
java -jar target/meetspace.jar
```

The ZIP contains source code and Maven build files. A pre-built JAR is not included.

## 2. Demo data

The first startup populates three meeting rooms and three future-dated sample bookings.

| Metric | Value |
|---|---:|
| Rooms | 3 |
| Active rooms | 2 |
| Bookings | 3 |
| Confirmed | 2 |
| Cancelled | 1 |

The summary endpoint returns:

```json
{
  "rooms": 3,
  "activeRooms": 2,
  "bookings": 3,
  "confirmed": 2,
  "cancelled": 1
}
```

Saved data persists in the application's H2 file database. Demo records are inserted only if both tables are empty, and their timestamps do not move on subsequent restarts.

## 3. Assignment requirements covered

| Requirement | Implementation |
|---|---|
| Production-oriented REST backend | Versioned /api/v1 routes, transaction locking, migrations, explicit idempotency and health endpoint |
| HTTP methods | GET, POST, PUT, PATCH, DELETE |
| HTTP status codes | 200, 201 + Location, 204, 400, 404, 405, 409, 415, 500 |
| DTOs | Explicit request, resource, error and paginated response records |
| Validation | Jakarta Bean Validation, timestamp/duration, capacity, idempotency key, sort and paging validation |
| Exception handling | @RestControllerAdvice, stable error codes, sanitized responses and request IDs |
| Pagination and filtering | Pageable, allowlisted sorts, status/room/time filters, room name and active filters |
| Persistence | Spring Data JPA/Hibernate, Flyway migrations, H2 local and optional PostgreSQL profile |
| Test tools | JUnit, MockMvc, 30-request Postman collection, VS Code REST Client examples |
| Documentation | OpenAPI 3.0 contract and project report |

## 4. Architecture and project files

```text
HTTP client -> Controller -> ReservationService -> JPA Repository -> Database
                    |              |
              Input DTOs       Transaction / rules
                    |
           GlobalExceptionHandler

RequestIdFilter -> X-Request-Id
Flyway -> database schema migrations
Actuator -> health endpoint
```

```text
MeetSpace/
├── pom.xml
├── run.bat
├── Dockerfile
├── .dockerignore
├── .gitignore
├── README.md
├── docs/
│   ├── PROJECT_REPORT.md
│   ├── VALIDATION.md
│   ├── MeetSpace.postman_collection.json
│   ├── openapi.json
│   └── requests.http
└── src/
    ├── main/
    │   ├── java/com/meetspace/
    │   │   ├── MeetSpaceApplication.java
    │   │   ├── controller/
    │   │   ├── service/
    │   │   ├── repository/
    │   │   ├── model/
    │   │   ├── dto/
    │   │   ├── exception/
    │   │   └── config/
    │   └── resources/
    │       ├── application.yml
    │       ├── application-postgres.yml
    │       └── db/migration/V1__create_meeting_room_schema.sql
    └── test/java/com/meetspace/
        ├── BookingWindowTest.java
        └── MeetSpaceApiTest.java
```

## 5. REST endpoint catalogue

| Method | URL | Success | Purpose |
|---|---|---|---|
| GET | / | 200 | Service information |
| GET | /actuator/health | 200 | Application/database health |
| GET | /api/v1/summary | 200 | Summary counts |
| GET | /api/v1/rooms | 200 | Paginated room list |
| POST | /api/v1/rooms | 201 | Create room |
| GET | /api/v1/rooms/{id} | 200 | Read room |
| PUT | /api/v1/rooms/{id} | 200 | Replace room details |
| DELETE | /api/v1/rooms/{id} | 204 | Delete room without history |
| GET | /api/v1/rooms/{id}/availability | 200 | Check availability for given window |
| GET | /api/v1/bookings | 200 | Paginated reservations |
| POST | /api/v1/bookings | 201 or 200 | New reservation or safe replay |
| GET | /api/v1/bookings/{id} | 200 | Read reservation |
| PATCH | /api/v1/bookings/{id}/status | 200 | Cancel reservation |

### Create a meeting room

```http
POST /api/v1/rooms
Content-Type: application/json
```

```json
{
  "code": "ROOM-101",
  "name": "Conference Room",
  "location": "Floor 1",
  "capacity": 8,
  "active": true
}
```

Response: 201 Created, a Location header, and a room object containing id and its submitted properties. Code is normalized to uppercase and must be unique.

### Create a booking

```http
POST /api/v1/bookings
Content-Type: application/json
Idempotency-Key: planning-001
```

Example payload (replace timestamps with a future date within 365 days and use an existing room ID):

```json
{
  "roomId": 1,
  "bookerName": "Demo Booker",
  "bookerEmail": "demo@example.com",
  "purpose": "Team planning",
  "attendees": 4,
  "startsAt": "2027-01-15T10:00:00Z",
  "endsAt": "2027-01-15T11:00:00Z"
}
```

The script below dynamically calculates tomorrow's date for a real request in PowerShell:

```powershell
$start = [DateTimeOffset]::UtcNow.AddDays(1)
$body = @{
  roomId = 1
  bookerName = "Demo Booker"
  bookerEmail = "demo@example.com"
  purpose = "Team planning"
  attendees = 4
  startsAt = $start.ToString("o")
  endsAt = $start.AddHours(1).ToString("o")
} | ConvertTo-Json
$key = [Guid]::NewGuid().ToString()
Invoke-RestMethod -Uri "http://localhost:8082/api/v1/bookings" -Method Post -ContentType "application/json" -Headers @{"Idempotency-Key"=$key} -Body $body
```

Use a room and slot you know is available. The Postman collection safely creates its own room to demonstrate the full workflow and generates future timestamps.

A new booking returns 201 Created with its identifier and Location. The same key and canonical request body return 200 OK, the existing booking (including its current status), and Idempotency-Replayed: true. A reused key with changed request input returns 409 IDEMPOTENCY_CONFLICT.

### Check availability

```http
GET /api/v1/rooms/1/availability?startsAt=2027-01-15T10:00:00Z&endsAt=2027-01-15T11:00:00Z&attendees=4
```

The response includes available and reason. If available is false, reason is ROOM_INACTIVE, CAPACITY_EXCEEDED or BOOKING_OVERLAP. An availability GET is a snapshot, not a seat reservation; the POST transaction performs the authoritative check.

### Cancel a booking

```http
PATCH /api/v1/bookings/{id}/status
Content-Type: application/json

{"status":"CANCELLED"}
```

Only cancellation is permitted via the PATCH status resource. Cancelling an already cancelled booking returns its current record without a second state change. A confirmed booking can only be cancelled before its scheduled start. Cancelled reservations remain in the database; this preserves history and keeps idempotency keys reserved.

### Search, filtering, sorting and pagination

```text
GET /api/v1/rooms?active=true&search=conference&page=0&size=2&sort=capacity&direction=desc
GET /api/v1/bookings?roomId=1&status=CONFIRMED&page=0&size=5&sort=startsAt&direction=asc
```

Bookings may also be filtered by startsFrom (inclusive) and startsBefore (exclusive) as ISO 8601 start timestamps. Page is zero-based, size is limited to 1–100, and sort fields are allowlisted:
- Rooms: id, code, name, capacity.
- Bookings: id, startsAt, createdAt, status.

All paginated responses have content, page, size, totalElements, totalPages and last fields. A deterministic ID tie-breaker is applied for stable ordering.

## 6. Error response and HTTP codes

Example:

```json
{
  "timestamp": "2027-01-01T00:00:00Z",
  "status": 409,
  "code": "BOOKING_OVERLAP",
  "message": "The room has a confirmed booking overlapping this time window.",
  "path": "/api/v1/bookings",
  "requestId": "example-request-id",
  "fieldErrors": {}
}
```

| Code | Meaning |
|---|---|
| 200 | Successful read, update or idempotent replay |
| 201 | Created a new resource |
| 204 | Successfully deleted a room with no history |
| 400 | Invalid DTO, header, date, identifier, JSON, query or page |
| 404 | Resource not found |
| 405 | Method not allowed (framework Allow header preserved) |
| 409 | State, capacity, overlap, uniqueness, idempotency or concurrency conflict |
| 415 | Unsupported media type |
| 500 | Sanitized unexpected server error |

Every request gets an X-Request-Id. A compliant caller-supplied ID can be reused for log correlation. Error responses include the same request ID; unexpected exceptions are logged server-side rather than exposing internal details to the client.

## 7. Production-oriented design choices

- **Atomic scheduling:** POST locks the room row, rechecks idempotency, capacity and overlapping confirmed bookings, and inserts the booking in a single transaction. Cancellation and room edits use the same lock. In H2/PostgreSQL read-committed transactions this serializes competing writes for one room. A normal transaction rollback prevents partial data.
- **Half-open time window:** [start, end), so one reservation can begin immediately after another ends. Starts must be in the future and within 365 days; duration must be 15 minutes to 8 hours.
- **Idempotency:** Global unique key plus normalized request comparison. If identical concurrent keys target different rooms, the database uniqueness constraint safely rejects one operation; a subsequent retry resolves it to the stored request or an idempotency conflict. A replay returns current resource state, not an immutable historical HTTP response.
- **Data integrity:** Foreign key, unique code/key, capacity/attendee/time/status constraints. Optimistic version columns defend against conflicting entity modifications. Rooms with booking history are deactivated instead of deleted.
- **Query efficiency:** To-one EntityGraph for booker-room details, dynamically constructed predicates, bounded page sizes, deterministic sorting, matching indexes and no open-in-view.
- **Migration management:** Flyway creates the schema; Hibernate validates it at startup instead of silently changing it.
- **Operability:** Actuator health endpoint, environment configuration, graceful shutdown, request IDs, container option and OpenAPI contract.
- **Security-conscious defaults:** Localhost binding, no H2 console, no response stack traces, no-store on API responses, and no secrets in source control.

## 8. Test APIs

### Postman

1. Start MeetSpace.
2. Open Postman, choose Import, select docs/MeetSpace.postman_collection.json.
3. Run all **30 requests in order** in Collection Runner. The collection generates unique room codes, keys and tomorrow's timestamps. It verifies:
   - HTTP status codes and request IDs.
   - Create/read/update/delete room functionality.
   - Availability checking and booking creation.
   - Idempotent retry and changed-payload rejection.
   - Overlap and capacity conflicts.
   - Validation, 405 and 415 responses.
   - Cancellation, slot release and filtering.
4. The run cancels both temporary reservations and deactivates the room; those historical records are intentionally retained. It separately creates/deletes an unused room. Sample data is not modified.

The OpenAPI contract is in docs/openapi.json and can be imported into API tooling. docs/requests.http can be opened with VS Code REST Client.

### Automated tests

```powershell
mvn test
```

Or, if Maven was manually installed:

```powershell
& "$env:USERPROFILE\maven\apache-maven-3.9.9\bin\mvn.cmd" test
```

JUnit tests verify time-window boundaries. MockMvc integration tests cover CRUD, pagination, filtering, request ID, validation, expected HTTP errors, idempotency, overlaps, cancellation, capacity, and two competing threads reserving the same room. The tests use Flyway and an isolated in-memory H2 database; they do not modify local saved data.

## 9. Configuration and database

Default H2 file: meetspace-db.mv.db. The database file and Maven target directory are ignored by Git.

| Environment variable | Default |
|---|---|
| PORT | 8082 |
| SERVER_ADDRESS | 127.0.0.1 |
| DB_URL | jdbc:h2:file:./meetspace-db |
| DB_USERNAME | sa |
| DB_PASSWORD | empty (local H2 only) |
| APP_SEED_DEMO | true |
| SPRING_PROFILES_ACTIVE | default |

Optional PostgreSQL profile: create a database independently and provide its actual credentials. In PowerShell:

```powershell
$env:SPRING_PROFILES_ACTIVE = "postgres"
$env:DB_URL = "jdbc:postgresql://localhost:5432/meetspace"
$env:DB_USERNAME = "your_database_user"
$env:DB_PASSWORD = "your_database_password"
mvn spring-boot:run
```

This profile uses Flyway with PostgreSQL and disables demo data by default. The PostgreSQL configuration and migration have been prepared but require integration testing against a real PostgreSQL instance. Clear the environment variables or start a new terminal to return to local H2.

### Optional Docker

After verifying the Maven tests:

```powershell
docker build -t meetspace:1.0.0 .
docker run --rm -p 127.0.0.1:8082:8082 -v meetspace-data:/app/data meetspace:1.0.0
```

The multistage Dockerfile builds the application, runs Maven tests and uses a non-root Java runtime. The container binds externally internally but the command publishes only to local loopback. Docker is optional and was not built in the preparation environment.

## 10. GitHub submission

Create an empty MeetSpace repository and execute from the project folder:

```powershell
git init
git add .
git commit -m "Build MeetSpace production-oriented REST API"
git branch -M main
git remote add origin https://github.com/YOUR_USERNAME/MeetSpace.git
git push -u origin main
```

Replace YOUR_USERNAME with your account. If origin exists, use git remote set-url origin URL. GitHub Pages cannot run Spring Boot; use the repository link or deploy to a Java/container host if required.

## 11. Scope and verification

This is a production-oriented educational backend, not a production-ready public service. Authentication, tenant-specific authorization, rate limiting, TLS termination, monitoring/alerting, retention policies and a persistent idempotency response/outbox mechanism would be needed for a public service. Availability is protected when all writes go through the service; direct database edits can bypass its time-overlap rule. Application-level booking history is retained; no UI or authentication system is included.

Java syntax, pure time rules, the POM, YAML profiles and API/Postman JSON contracts were checked during preparation. Maven and dependency JARs were not available, so Spring startup, Flyway migration execution, Hibernate validation, live API tests, Docker and PostgreSQL integration must be verified on your machine.
