package com.meetspace.controller;

import com.meetspace.dto.Requests.*;
import com.meetspace.dto.Responses.*;
import com.meetspace.model.BookingStatus;
import com.meetspace.service.ReservationService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.time.Instant;

@RestController
@RequestMapping("/api/v1/bookings")
public class BookingController {
    private final ReservationService service;
    public BookingController(ReservationService service) { this.service = service; }

    @PostMapping
    public ResponseEntity<BookingView> create(@RequestHeader("Idempotency-Key") String key,
                                              @Valid @RequestBody BookingRequest request) {
        BookingResult result = service.createBooking(key, request);
        if (result.replayed()) return ResponseEntity.ok().header("Idempotency-Replayed", "true").body(result.booking());
        return ResponseEntity.created(URI.create("/api/v1/bookings/" + result.booking().id()))
                .header("Idempotency-Replayed", "false").body(result.booking());
    }

    @GetMapping("/{id}")
    public BookingView get(@PathVariable("id") long id) { return service.getBooking(id); }

    @GetMapping
    public PageResult<BookingView> list(
            @RequestParam(name = "roomId", required = false) Long roomId,
            @RequestParam(name = "status", required = false) BookingStatus status,
            @RequestParam(name = "startsFrom", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startsFrom,
            @RequestParam(name = "startsBefore", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startsBefore,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size,
            @RequestParam(name = "sort", defaultValue = "startsAt") String sort,
            @RequestParam(name = "direction", defaultValue = "asc") String direction) {
        return service.listBookings(roomId, status, startsFrom, startsBefore, page, size, sort, direction);
    }

    @PatchMapping("/{id}/status")
    public BookingView changeStatus(@PathVariable("id") long id, @Valid @RequestBody StatusRequest request) {
        return service.changeStatus(id, request);
    }
}
