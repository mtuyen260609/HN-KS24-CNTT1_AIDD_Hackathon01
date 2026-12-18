package com.fitslot;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class BookingIntegrationTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @BeforeEach
  void resetDatabase() {
    SampleDataSeeder.resetAndSeed(jdbcTemplate);
  }

  @Test
  void healthAndTrainersAndExistingCreateBookingWork() throws Exception {
    mockMvc.perform(get("/api/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ok", is(true)))
        .andExpect(jsonPath("$.today", is("2026-12-22")));

    mockMvc.perform(get("/api/trainers"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.trainers", hasSize(6)));

    // Adjacent to #1 (07:00-08:00) for trainer 1 on 2026-12-22 at 08:00 succeeds
    mockMvc.perform(post("/api/bookings")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"trainerId":1,"memberName":"Test User","sessionDate":"2026-12-22","startTime":"08:00"}
                """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.booking.id", is(23)))
        .andExpect(jsonPath("$.booking.price", is(185000)))
        .andExpect(jsonPath("$.booking.status", is("BOOKED")));

    // Overlapping #1 at 07:30 returns 409
    mockMvc.perform(post("/api/bookings")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"trainerId":1,"memberName":"Overlap User","sessionDate":"2026-12-22","startTime":"07:30"}
                """))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").isString());
  }

  @Test
  void listOrderingAndFiltersAndCheckIn() throws Exception {
    // First item is #18 (2026-11-12 08:00), second is #17 (2026-11-20 18:00); #12 is not first
    mockMvc.perform(get("/api/bookings"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.bookings", hasSize(22)))
        .andExpect(jsonPath("$.bookings[0].id", is(18)))
        .andExpect(jsonPath("$.bookings[1].id", is(17)))
        .andExpect(jsonPath("$.bookings[2].id", is(16)));

    // Combined status=BOOKED & category=YOGA -> #1 (12-22), #8 (12-25), #9 (12-27), #21 (12-30)
    mockMvc.perform(get("/api/bookings").param("status", "BOOKED").param("category", "YOGA"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.bookings", hasSize(4)))
        .andExpect(jsonPath("$.bookings[0].id", is(1)))
        .andExpect(jsonPath("$.bookings[1].id", is(8)))
        .andExpect(jsonPath("$.bookings[2].id", is(9)))
        .andExpect(jsonPath("$.bookings[3].id", is(21)));

    // Invalid category -> 400
    mockMvc.perform(get("/api/bookings").param("category", "SWIMMING"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").isString());

    // Check-in #1 (BOOKED on TODAY 2026-12-22) -> 200 CHECKED_IN
    mockMvc.perform(post("/api/bookings/1/check-in"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.booking.status", is("CHECKED_IN")));

    // Check-in #1 again (already CHECKED_IN) -> 409
    mockMvc.perform(post("/api/bookings/1/check-in"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").isString());

    // Check-in #4 (2026-12-23 != TODAY) -> 409
    mockMvc.perform(post("/api/bookings/4/check-in"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").isString());

    // Check-in #999 (missing) -> 404
    mockMvc.perform(post("/api/bookings/999/check-in"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").isString());
  }

  @Test
  void rescheduleRulesFeesConflictsAndPersistedHistory() throws Exception {
    // #8 (price 185000, 2026-12-25) -> 2026-12-26 07:00 => 10% = 18500 -> rounded 19000
    mockMvc.perform(post("/api/bookings/8/reschedule")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"newDate":"2026-12-26","newStartTime":"07:00"}
                """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fee", is(19000)))
        .andExpect(jsonPath("$.booking.rescheduleCount", is(1)))
        .andExpect(jsonPath("$.booking.rescheduleFee", is(19000)))
        .andExpect(jsonPath("$.history", hasSize(1)))
        .andExpect(jsonPath("$.history[0].oldDate", is("2026-12-25")))
        .andExpect(jsonPath("$.history[0].oldStartTime", is("19:00")))
        .andExpect(jsonPath("$.history[0].newDate", is("2026-12-26")))
        .andExpect(jsonPath("$.history[0].newStartTime", is("07:00")));

    // Second reschedule of #8 to 2027-01-02 (exactly +7 days from 2026-12-26) at 16:30 => 20% = 37000
    mockMvc.perform(post("/api/bookings/8/reschedule")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"newDate":"2027-01-02","newStartTime":"16:30"}
                """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fee", is(37000)))
        .andExpect(jsonPath("$.booking.rescheduleCount", is(2)))
        .andExpect(jsonPath("$.booking.rescheduleFee", is(56000)))
        .andExpect(jsonPath("$.history", hasSize(2)));

    // Verify persisted history via GET /api/bookings/8
    mockMvc.perform(get("/api/bookings/8"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.booking.rescheduleCount", is(2)))
        .andExpect(jsonPath("$.history", hasSize(2)));

    // Third reschedule of #8 -> 409
    mockMvc.perform(post("/api/bookings/8/reschedule")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"newDate":"2027-01-03","newStartTime":"17:00"}
                """))
        .andExpect(status().isConflict());

    // #5 (trainer 4, 90m) overlapping #4 (09:00-10:30 on 12-23) at 10:00 -> 409; adjacent 10:30 -> 200
    mockMvc.perform(post("/api/bookings/5/reschedule")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"newDate":"2026-12-23","newStartTime":"10:00"}
                """))
        .andExpect(status().isConflict());

    mockMvc.perform(post("/api/bookings/5/reschedule")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"newDate":"2026-12-23","newStartTime":"10:30"}
                """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fee", is(22000)));

    // Cancelled #6 (trainer 6, 2026-12-26 18:00) must NOT block #7
    mockMvc.perform(post("/api/bookings/7/reschedule")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"newDate":"2026-12-26","newStartTime":"18:00"}
                """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fee", is(53000)));

    // #1 (today) -> 409; #9 (count 2) -> 409; invalid newDate -> 400
    mockMvc.perform(post("/api/bookings/1/reschedule")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"newDate":"2026-12-25","newStartTime":"09:00"}
                """))
        .andExpect(status().isConflict());

    mockMvc.perform(post("/api/bookings/9/reschedule")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"newDate":"2026-12-28","newStartTime":"09:00"}
                """))
        .andExpect(status().isConflict());

    mockMvc.perform(post("/api/bookings/4/reschedule")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"newDate":"2026-12-22","newStartTime":"12:00"}
                """))
        .andExpect(status().isBadRequest());
  }

  @Test
  void cancellationAbsentMemberRuleAndMonthlyReport() throws Exception {
    // #4 (12-23, price 220000) MEMBER cancel -> 1 day before => 30% = 66000, refund 154000
    mockMvc.perform(post("/api/bookings/4/cancel")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"cancelledBy":"MEMBER"}
                """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.booking.status", is("CANCELLED")))
        .andExpect(jsonPath("$.booking.cancelFee", is(66000)))
        .andExpect(jsonPath("$.booking.refundAmount", is(154000)))
        .andExpect(jsonPath("$.booking.cancelledDate", is("2026-12-22")));

    // Subsequent check-in or reschedule of #4 -> 409
    mockMvc.perform(post("/api/bookings/4/check-in")).andExpect(status().isConflict());
    mockMvc.perform(post("/api/bookings/4/reschedule")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"newDate":"2026-12-25","newStartTime":"09:00"}
                """))
        .andExpect(status().isConflict());

    // #1 (12-22, price 185000) MEMBER cancel -> same day => 50% = 92500 -> 93000, refund 92000
    mockMvc.perform(post("/api/bookings/1/cancel")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"cancelledBy":"MEMBER"}
                """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.booking.cancelFee", is(93000)))
        .andExpect(jsonPath("$.booking.refundAmount", is(92000)));

    // #9 (12-27, price 150000, rescheduleFee 45000) GYM cancel -> fee 0, refund 195000
    mockMvc.perform(post("/api/bookings/9/cancel")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"cancelledBy":"GYM"}
                """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.booking.cancelFee", is(0)))
        .andExpect(jsonPath("$.booking.refundAmount", is(195000)));

    // #14 (12-19 < TODAY, BOOKED, price 250000) absent member -> MEMBER cancel => 100% fee, refund 0
    mockMvc.perform(post("/api/bookings/14/cancel")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"cancelledBy":"MEMBER"}
                """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.booking.status", is("CANCELLED")))
        .andExpect(jsonPath("$.booking.cancelFee", is(250000)))
        .andExpect(jsonPath("$.booking.refundAmount", is(0)));

    // Invalid cancelledBy -> 400; cancel CHECKED_IN -> 409
    mockMvc.perform(post("/api/bookings/8/cancel")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"cancelledBy":"ADMIN"}
                """))
        .andExpect(status().isBadRequest());

    mockMvc.perform(post("/api/bookings/11/cancel")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"cancelledBy":"MEMBER"}
                """))
        .andExpect(status().isConflict());

    // Monthly report 2026-11
    mockMvc.perform(get("/api/reports/monthly").param("month", "2026-11"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.month", is("2026-11")))
        .andExpect(jsonPath("$.categories", hasSize(3)))
        .andExpect(jsonPath("$.categories[0].category", is("YOGA")))
        .andExpect(jsonPath("$.categories[0].checkedInCount", is(1)))
        .andExpect(jsonPath("$.categories[0].revenue", is(150000)))
        .andExpect(jsonPath("$.categories[1].category", is("BOXING")))
        .andExpect(jsonPath("$.categories[1].checkedInCount", is(1)))
        .andExpect(jsonPath("$.categories[1].revenue", is(220000)))
        .andExpect(jsonPath("$.categories[2].category", is("FITNESS")))
        .andExpect(jsonPath("$.categories[2].cancelledCount", is(1)))
        .andExpect(jsonPath("$.categories[2].revenue", is(150000)));

    // Invalid month -> 400
    mockMvc.perform(get("/api/reports/monthly").param("month", "2026-13"))
        .andExpect(status().isBadRequest());
  }
}
