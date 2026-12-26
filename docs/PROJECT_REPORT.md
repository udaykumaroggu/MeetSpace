# MeetSpace — Production-Oriented RESTful Backend Project

## Introduction

MeetSpace is a meeting room reservation API that lets a company manage conference rooms, find available time slots, create bookings and cancel reservations. It addresses double-booking and duplicate-request problems that can occur when reservations are edited manually or clients retry failed network requests.

## Objectives

- Design RESTful endpoints with versioning, appropriate HTTP methods and status codes.
- Separate request/response DTOs from persistence entities.
- Implement input validation, centralized errors, pagination and filtering.
- Enforce scheduling rules with transaction locking and idempotency.
- Use versioned schema migrations, health checks and externalized settings.
- Provide a clear API contract and repeatable Postman and JUnit tests.

## Technology stack

Java 17, Spring Boot, Spring Web, Spring Data JPA/Hibernate, Jakarta Validation, Flyway, H2, optional PostgreSQL, Spring Boot Actuator, Maven, JUnit and MockMvc. Docker is an optional packaging mechanism.

## Architecture

```
HTTP/API Client -> RequestIdFilter -> REST Controller -> ReservationService -> JPA Repository -> Database
                                  |                         |
                               Validation                Booking rules
                                  |
                           GlobalExceptionHandler
```

Controller methods translate HTTP to application use cases. The service handles transaction boundaries and business rules. Repositories use Spring Data JPA, derived and custom queries, specifications and pagination. DTOs provide explicit contracts and avoid exposing persistence entities.

## Relational model

```mermaid
erDiagram
    MEETING_ROOMS ||--o{ ROOM_BOOKINGS : reserves
    MEETING_ROOMS {
        LONG id PK
        LONG version
        STRING code UK
        STRING name
        STRING location
        INT capacity
        BOOLEAN active
    }
    ROOM_BOOKINGS {
        LONG id PK
        LONG version
        LONG room_id FK
        STRING idempotency_key UK
        STRING booker_name
        STRING booker_email
        STRING purpose
        INT attendees
        INSTANT starts_at
        INSTANT ends_at
        STRING status
        INSTANT created_at
        INSTANT cancelled_at
    }
```

Flyway creates both tables with foreign-key, uniqueness and check constraints and indexes for booking overlap queries. Hibernate validates the mapped entities against the schema.

## REST API design

- GET reads rooms, bookings, availability and summary resources.
- POST creates rooms and bookings, returning 201 and a Location header.
- PUT replaces room data.
- PATCH cancels a booking while preserving its historical record.
- DELETE removes a room only when it has no reservation history.
- Requests are versioned under /api/v1.
- Paginated data uses a consistent PageResult DTO.
- Error responses contain timestamp, status, stable code, message, path, requestId and fieldErrors.

## Scheduling and transaction handling

A booking uses a half-open time interval [start, end). Two slots overlap if the first starts before the second ends and the second starts before the first ends. A confirmed booking is rejected when the room already has an overlapping confirmed reservation. Capacity constraints and active-room status are also checked.

The service obtains a pessimistic write lock on the room before checking overlaps and persisting reservations. Cancellation and room capacity changes use the same lock. Concurrent competing requests for a room are serialized in the database; a conflicting transaction raises an HTTP 409 error without saving a partial booking.

## Idempotency

POST /api/v1/bookings requires a unique Idempotency-Key. The service compares a canonical normalized request with the persisted booking if the key exists. Identical retries return the same booking with HTTP 200 and Idempotency-Replayed: true. Changed requests return HTTP 409. The database unique constraint provides a second line of defense against duplicate keys. Replays return current booking state; bookings are not physically deleted.

## Validation and centralized errors

Request DTOs use @NotBlank, @Email, @Size, @NotNull, @Positive, @Min and @Max. Time interval, future start, duration, capacity, idempotency key and query validation are enforced in the service. @RestControllerAdvice handles application and framework exceptions and prevents internal stack traces from appearing in HTTP responses. X-Request-Id is supplied on responses for correlation.

## Efficiency

Paginated lists use derived queries or dynamic specifications with allowed sort fields. To-one room associations are fetched through an entity graph, and indexes support room-code uniqueness and overlap checks. Hibernate open-in-view is disabled. Flyway separates database schema changes from the application startup process.

## Testing

The provided JUnit tests exercise booking-window duration and overlap rules. MockMvc integration tests target CRUD, validation, HTTP statuses, pagination, filtering, duplicate request replay, idempotency conflicts, capacity, overlap protection, cancellation, and concurrent booking requests. Postman provides a 30-request workflow with dynamically generated dates and temporary test rooms, including tests for status codes and response headers. OpenAPI documents payloads and endpoints.

## Work description

Developed MeetSpace, a production-oriented Meeting Room Reservation REST API using Java, Spring Boot, Spring Data JPA, Hibernate, Flyway and H2. Designed versioned REST endpoints with appropriate HTTP methods and status codes, DTO-based request/response structures, input validation, pagination, filtering and centralized exception handling. Implemented transactional booking creation, availability checks, overlap prevention using pessimistic locking, cancellation and idempotent request processing. Added database migrations, request correlation IDs, Actuator health monitoring and externalized configuration. Prepared an OpenAPI contract, Postman collection and automated JUnit/MockMvc tests to verify API behavior and scheduling rules.

## Scope

The project demonstrates production-oriented design patterns but is not deployed as a production service. A real multi-user system would require authentication, authorization, privacy controls, TLS, rate limits, monitoring, operational backups and tested production deployment configuration.
