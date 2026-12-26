package com.meetspace.config;

import com.meetspace.model.*;
import com.meetspace.repository.RoomRepository;
import com.meetspace.repository.BookingRepository;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Component
@ConditionalOnProperty(name = "app.seed-demo", havingValue = "true", matchIfMissing = true)
public class DemoData implements ApplicationRunner {
    private final RoomRepository rooms;
    private final BookingRepository bookings;
    private final Clock clock;

    public DemoData(RoomRepository rooms, BookingRepository bookings, Clock clock) {
        this.rooms = rooms;
        this.bookings = bookings;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (rooms.count() != 0 || bookings.count() != 0) return;
        MeetingRoom maple = new MeetingRoom("MAPLE-01", "Maple Conference Room", "Floor 1", 12, true);
        MeetingRoom cedar = new MeetingRoom("CEDAR-02", "Cedar Meeting Room", "Floor 2", 6, true);
        MeetingRoom oak = new MeetingRoom("OAK-03", "Oak Training Room", "Floor 3", 30, false);
        rooms.saveAllAndFlush(List.of(maple, cedar, oak));
        Instant now = clock.instant(), tomorrow = now.plus(Duration.ofDays(1));
        RoomBooking first = new RoomBooking(maple, "demo-key-001", "Ananya Rao", "ananya@example.com",
                "Sprint planning", 8, tomorrow, tomorrow.plus(Duration.ofHours(1)), now);
        RoomBooking second = new RoomBooking(cedar, "demo-key-002", "Rahul Verma", "rahul@example.com",
                "Design review", 5, tomorrow.plus(Duration.ofHours(2)), tomorrow.plus(Duration.ofHours(3)), now);
        RoomBooking cancelled = new RoomBooking(maple, "demo-key-003", "Priya Sharma", "priya@example.com",
                "Team sync", 4, tomorrow.plus(Duration.ofHours(3)), tomorrow.plus(Duration.ofHours(4)), now);
        cancelled.cancel(now);
        bookings.saveAllAndFlush(List.of(first, second, cancelled));
    }
}
