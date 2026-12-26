package com.meetspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetspace.dto.Requests.*;
import com.meetspace.exception.ApiException;
import com.meetspace.model.BookingStatus;
import com.meetspace.repository.*;
import com.meetspace.service.ReservationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:meetspace-test;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=15000",
        "app.seed-demo=false"
})
@AutoConfigureMockMvc
class MeetSpaceApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired RoomRepository rooms;
    @Autowired BookingRepository bookings;
    @Autowired ReservationService service;

    @BeforeEach
    void clear() {
        bookings.deleteAllInBatch();
        rooms.deleteAllInBatch();
    }

    private Instant tomorrow() {
        return Instant.now().plus(Duration.ofDays(1)).truncatedTo(ChronoUnit.MILLIS);
    }

    private BookingRequest request(long roomId, Instant start, Instant end, int attendees) {
        return new BookingRequest(roomId, "Demo Booker", "demo@example.com", "Team meeting", attendees, start, end);
    }

    private long createRoom(String code, String name, int capacity) throws Exception {
        String output = mvc.perform(post("/api/v1/rooms").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new RoomRequest(code, name, "Floor 1", capacity, true))))
                .andExpect(status().isCreated()).andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.code").value(code))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(output).get("id").asLong();
    }

    private long createBooking(String key, BookingRequest request) throws Exception {
        String output = mvc.perform(post("/api/v1/bookings").header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request)))
                .andExpect(status().isCreated()).andExpect(header().exists("Location"))
                .andExpect(header().string("Idempotency-Replayed", "false"))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(output).get("id").asLong();
    }

    @Test
    void roomCrudPaginationAndStatusCodes() throws Exception {
        long id = createRoom("ROOM-1", "Maple", 10);
        createRoom("ROOM-2", "Cedar", 12);
        createRoom("ROOM-3", "Oak", 5);
        mvc.perform(get("/api/v1/rooms").param("page", "0").param("size", "2")
                        .param("sort", "name").param("direction", "asc").param("active", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Cedar"));
        mvc.perform(put("/api/v1/rooms/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new RoomRequest("ROOM-1", "Maple Updated", "Floor 2", 8, false))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/api/v1/rooms/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Maple Updated"));
        mvc.perform(delete("/api/v1/rooms/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/rooms/{id}", id)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void repeatRequestDoesNotCreateDuplicateAndChangedPayloadIsConflict() throws Exception {
        long roomId = createRoom("IDEM-1", "Retry Room", 10);
        Instant start = tomorrow(), end = start.plus(Duration.ofHours(1));
        BookingRequest request = request(roomId, start, end, 3);
        long id = createBooking("key-test-001", request);
        mvc.perform(post("/api/v1/bookings").header("Idempotency-Key", "key-test-001")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request)))
                .andExpect(status().isOk()).andExpect(header().string("Idempotency-Replayed", "true"))
                .andExpect(jsonPath("$.id").value((int) id));
        mvc.perform(post("/api/v1/bookings").header("Idempotency-Key", "key-test-001")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request(roomId, start, end, 4))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));
        assertEquals(1L, bookings.count());
    }

    @Test
    void overlappingBookingRejectedAndCancellationReleasesWindow() throws Exception {
        long roomId = createRoom("LOCK-1", "Booking Room", 8);
        Instant start = tomorrow(), end = start.plus(Duration.ofHours(1));
        long id = createBooking("overlap-key-1", request(roomId, start, end, 6));

        mvc.perform(get("/api/v1/rooms/{id}/availability", roomId)
                        .param("startsAt", start.toString()).param("endsAt", end.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.reason").value("BOOKING_OVERLAP"));

        mvc.perform(post("/api/v1/bookings").header("Idempotency-Key", "overlap-key-2")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request(roomId, start.plusSeconds(1800), end.plusSeconds(1800), 4))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOOKING_OVERLAP"));

        // Back-to-back time intervals do not conflict.
        createBooking("adjacent-key-1", request(roomId, end, end.plus(Duration.ofHours(1)), 6));

        mvc.perform(put("/api/v1/rooms/{id}", roomId).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new RoomRequest("LOCK-1", "Booking Room", "Floor 1", 3, true))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CAPACITY_CONFLICT"));

        mvc.perform(patch("/api/v1/bookings/{id}/status", id)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledAt").exists());
        mvc.perform(patch("/api/v1/bookings/{id}/status", id)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));

        createBooking("replacement-key", request(roomId, start, end, 4));
        mvc.perform(get("/api/v1/bookings").param("roomId", String.valueOf(roomId)).param("status", "CONFIRMED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(delete("/api/v1/rooms/{id}", roomId))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROOM_HAS_HISTORY"));
    }

    @Test
    void inputValidationHeadersAndClientErrors() throws Exception {
        mvc.perform(post("/api/v1/rooms").header("X-Request-Id", "request-test-123")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"x\",\"name\":\"\",\"location\":\"\",\"capacity\":0,\"active\":true}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.capacity").exists())
                .andExpect(header().string("X-Request-Id", "request-test-123"))
                .andExpect(jsonPath("$.requestId").value("request-test-123"));
        mvc.perform(post("/api/v1/bookings").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MISSING_HEADER"));
        mvc.perform(post("/api/v1/rooms").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_JSON"));
        mvc.perform(get("/api/v1/bookings").param("status", "OTHER"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
        mvc.perform(get("/api/v1/rooms").param("size", "101"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get("/api/v1/rooms").param("sort", "unknown"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/bookings").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed()).andExpect(header().exists("Allow"));
        mvc.perform(post("/api/v1/rooms").contentType(MediaType.TEXT_PLAIN).content("wrong"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void capacityAndTimeValidation() throws Exception {
        long roomId = createRoom("TIME-1", "Capacity Room", 2);
        Instant start = tomorrow(), end = start.plus(Duration.ofHours(1));
        mvc.perform(post("/api/v1/bookings").header("Idempotency-Key", "too-many-001")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request(roomId, start, end, 3))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CAPACITY_EXCEEDED"));
        mvc.perform(post("/api/v1/bookings").header("Idempotency-Key", "small-time-001")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request(roomId, start, start.plusSeconds(60), 1))))
                .andExpect(status().isBadRequest());
        assertEquals(0L, bookings.count());
    }

    @Test
    void competingReservationsForSameTimeOnlyOneSucceeds() throws Exception {
        long room = service.createRoom(new RoomRequest("RACE-1", "Concurrent Room", "Test Floor", 8, true)).id();
        Instant start = tomorrow(), end = start.plus(Duration.ofHours(1));
        BookingRequest request = request(room, start, end, 3);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2), go = new CountDownLatch(1);
        try {
            Future<Boolean> first = executor.submit(competitor("race-key-a", request, ready, go));
            Future<Boolean> second = executor.submit(competitor("race-key-b", request, ready, go));
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            go.countDown();
            int successes = (first.get(25, TimeUnit.SECONDS) ? 1 : 0) + (second.get(25, TimeUnit.SECONDS) ? 1 : 0);
            assertEquals(1, successes);
            assertEquals(1L, bookings.countByStatus(BookingStatus.CONFIRMED));
        } finally { go.countDown(); executor.shutdownNow(); }
    }

    private Callable<Boolean> competitor(String key, BookingRequest request, CountDownLatch ready, CountDownLatch go) {
        return () -> {
            ready.countDown();
            if (!go.await(10, TimeUnit.SECONDS)) throw new TimeoutException();
            try { service.createBooking(key, request); return true; }
            catch (ApiException expected) {
                assertEquals("BOOKING_OVERLAP", expected.code());
                return false;
            }
        };
    }
}
