package com.fitslot.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.fitslot.dto.MonthlyCategoryReport;
import com.fitslot.exception.ApiException;
import com.fitslot.model.Booking;
import com.fitslot.model.BookingStatus;
import com.fitslot.model.CancelledBy;
import com.fitslot.model.ClassCategory;
import com.fitslot.model.RescheduleLog;
import com.fitslot.model.Trainer;
import com.fitslot.repository.BookingRepository;
import com.fitslot.repository.RescheduleLogRepository;
import com.fitslot.repository.TrainerRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

  @Mock
  private BookingRepository bookingRepository;

  @Mock
  private TrainerRepository trainerRepository;

  @Mock
  private RescheduleLogRepository rescheduleLogRepository;

  private BookingService bookingService;

  private Trainer yoga60;
  private Trainer yoga90;
  private Trainer boxing60;
  private Trainer boxing90;
  private Trainer fitness60;

  @BeforeEach
  void setUp() {
    bookingService = new BookingService(
        bookingRepository, trainerRepository, rescheduleLogRepository, "2026-12-22");

    yoga60 = trainer(1L, "Nguyen Thu Ha", ClassCategory.YOGA, 185000, 60);
    yoga90 = trainer(2L, "Le Minh Chau", ClassCategory.YOGA, 150000, 90);
    boxing60 = trainer(3L, "Pham Quoc Dung", ClassCategory.BOXING, 250000, 60);
    boxing90 = trainer(4L, "Vo Thanh Tung", ClassCategory.BOXING, 220000, 90);
    fitness60 = trainer(5L, "Hoang Gia Bao", ClassCategory.FITNESS, 300000, 60);
  }

  private static Trainer trainer(Long id, String name, ClassCategory category, int price, int minutes) {
    Trainer t = new Trainer();
    t.setId(id);
    t.setName(name);
    t.setCategory(category);
    t.setSessionPrice(price);
    t.setSessionMinutes(minutes);
    return t;
  }

  private static Booking booking(
      Long id,
      Trainer trainer,
      LocalDate sessionDate,
      LocalTime startTime,
      BookingStatus status) {
    Booking b = new Booking();
    b.setId(id);
    b.setTrainer(trainer);
    b.setMemberName("Member " + id);
    b.setSessionDate(sessionDate);
    b.setStartTime(startTime);
    b.setPrice(trainer.getSessionPrice());
    b.setStatus(status);
    return b;
  }

  // --- List Ordering & Filters ---

  @Test
  void listBookings_filtersByStatusAndCategoryPreservingOrder() {
    Booking b1 = booking(18L, yoga90, LocalDate.of(2026, 11, 12), LocalTime.of(8, 0), BookingStatus.CHECKED_IN);
    Booking b2 = booking(1L, yoga60, LocalDate.of(2026, 12, 22), LocalTime.of(7, 0), BookingStatus.BOOKED);
    Booking b3 = booking(10L, boxing60, LocalDate.of(2026, 12, 24), LocalTime.of(6, 30), BookingStatus.BOOKED);
    Booking b4 = booking(8L, yoga60, LocalDate.of(2026, 12, 25), LocalTime.of(19, 0), BookingStatus.BOOKED);

    when(bookingRepository.findAllByOrderBySessionDateAscStartTimeAscIdAsc())
        .thenReturn(List.of(b1, b2, b3, b4));

    List<Booking> all = bookingService.listBookings(null, null);
    assertEquals(List.of(18L, 1L, 10L, 8L), all.stream().map(Booking::getId).toList());

    List<Booking> yogaBooked = bookingService.listBookings("BOOKED", "YOGA");
    assertEquals(List.of(1L, 8L), yogaBooked.stream().map(Booking::getId).toList());
  }

  @Test
  void listBookings_invalidFilterThrows400() {
    ApiException badStatus = assertThrows(ApiException.class,
        () -> bookingService.listBookings("UNKNOWN", null));
    assertEquals(HttpStatus.BAD_REQUEST, badStatus.getStatus());

    ApiException badCategory = assertThrows(ApiException.class,
        () -> bookingService.listBookings(null, "SWIMMING"));
    assertEquals(HttpStatus.BAD_REQUEST, badCategory.getStatus());
  }

  // --- Check-in ---

  @Test
  void checkInBooking_todayBookedSucceeds() {
    Booking b = booking(1L, yoga60, LocalDate.of(2026, 12, 22), LocalTime.of(7, 0), BookingStatus.BOOKED);
    when(bookingRepository.findById(1L)).thenReturn(Optional.of(b));
    when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

    Booking updated = bookingService.checkInBooking(1L);
    assertEquals(BookingStatus.CHECKED_IN, updated.getStatus());
  }

  @Test
  void checkInBooking_nonTodayOrNonBookedOrMissingThrowsExpectedStatus() {
    Booking future = booking(4L, boxing90, LocalDate.of(2026, 12, 23), LocalTime.of(9, 0), BookingStatus.BOOKED);
    when(bookingRepository.findById(4L)).thenReturn(Optional.of(future));
    ApiException nonToday = assertThrows(ApiException.class, () -> bookingService.checkInBooking(4L));
    assertEquals(HttpStatus.CONFLICT, nonToday.getStatus());

    Booking checkedIn = booking(11L, fitness60, LocalDate.of(2026, 12, 22), LocalTime.of(17, 0), BookingStatus.CHECKED_IN);
    when(bookingRepository.findById(11L)).thenReturn(Optional.of(checkedIn));
    ApiException nonBooked = assertThrows(ApiException.class, () -> bookingService.checkInBooking(11L));
    assertEquals(HttpStatus.CONFLICT, nonBooked.getStatus());

    when(bookingRepository.findById(999L)).thenReturn(Optional.empty());
    ApiException missing = assertThrows(ApiException.class, () -> bookingService.checkInBooking(999L));
    assertEquals(HttpStatus.NOT_FOUND, missing.getStatus());
  }

  // --- Reschedule ---

  @Test
  void rescheduleBooking_feeBoundariesAndRounding() {
    assertEquals(10, BookingService.reschedulePercent(LocalTime.of(11, 30)));
    assertEquals(20, BookingService.reschedulePercent(LocalTime.of(12, 0)));
    assertEquals(20, BookingService.reschedulePercent(LocalTime.of(16, 30)));
    assertEquals(30, BookingService.reschedulePercent(LocalTime.of(17, 0)));
    assertEquals(19000, BookingService.calculateRoundedPercent(185000, 10));

    Booking b = booking(8L, yoga60, LocalDate.of(2026, 12, 25), LocalTime.of(19, 0), BookingStatus.BOOKED);
    when(bookingRepository.findById(8L)).thenReturn(Optional.of(b));
    when(bookingRepository.findByTrainerIdAndSessionDateAndStatusIn(
        eq(1L), eq(LocalDate.of(2026, 12, 26)), any())).thenReturn(List.of());
    when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));
    when(rescheduleLogRepository.save(any(RescheduleLog.class))).thenAnswer(inv -> inv.getArgument(0));
    when(rescheduleLogRepository.findByBookingIdOrderByIdAsc(8L)).thenReturn(List.of(new RescheduleLog()));

    Map<String, Object> result = bookingService.rescheduleBooking(8L, "2026-12-26", "11:30");
    assertEquals(19000, result.get("fee"));
    Booking saved = (Booking) result.get("booking");
    assertEquals(LocalDate.of(2026, 12, 26), saved.getSessionDate());
    assertEquals(LocalTime.of(11, 30), saved.getStartTime());
    assertEquals(1, saved.getRescheduleCount());
    assertEquals(19000, saved.getRescheduleFee());
  }

  @Test
  void rescheduleBooking_trainerOverlapAdjacentAndCancelled() {
    Booking target = booking(5L, boxing90, LocalDate.of(2026, 12, 26), LocalTime.of(17, 0), BookingStatus.BOOKED);
    Booking existingBooked = booking(4L, boxing90, LocalDate.of(2026, 12, 23), LocalTime.of(9, 0), BookingStatus.BOOKED);
    when(bookingRepository.findById(5L)).thenReturn(Optional.of(target));
    when(bookingRepository.findByTrainerIdAndSessionDateAndStatusIn(
        eq(4L), eq(LocalDate.of(2026, 12, 23)), any())).thenReturn(List.of(existingBooked));

    // 10:00-11:30 overlaps 09:00-10:30 -> 409
    ApiException overlap = assertThrows(ApiException.class,
        () -> bookingService.rescheduleBooking(5L, "2026-12-23", "10:00"));
    assertEquals(HttpStatus.CONFLICT, overlap.getStatus());

    // Adjacent 10:30-12:00 does not overlap 09:00-10:30 -> succeeds
    when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));
    when(rescheduleLogRepository.save(any(RescheduleLog.class))).thenAnswer(inv -> inv.getArgument(0));
    when(rescheduleLogRepository.findByBookingIdOrderByIdAsc(5L)).thenReturn(List.of());
    Map<String, Object> adjacentRes = bookingService.rescheduleBooking(5L, "2026-12-23", "10:30");
    assertEquals(22000, adjacentRes.get("fee"));

    // Cancelled session in target slot is not returned in ACTIVE_STATUSES -> succeeds
    Booking yogaTarget = booking(21L, yoga90, LocalDate.of(2026, 12, 25), LocalTime.of(14, 0), BookingStatus.BOOKED);
    when(bookingRepository.findById(21L)).thenReturn(Optional.of(yogaTarget));
    when(bookingRepository.findByTrainerIdAndSessionDateAndStatusIn(
        eq(2L), eq(LocalDate.of(2026, 12, 23)), any())).thenReturn(List.of());
    when(rescheduleLogRepository.findByBookingIdOrderByIdAsc(21L)).thenReturn(List.of());

    Map<String, Object> cancelledSlotRes = bookingService.rescheduleBooking(21L, "2026-12-23", "06:00");
    assertEquals(15000, cancelledSlotRes.get("fee"));
  }

  @Test
  void rescheduleBooking_maxLimitTodayPastAndInvalidInputs() {
    Booking maxRescheduled = booking(9L, yoga90, LocalDate.of(2026, 12, 27), LocalTime.of(8, 0), BookingStatus.BOOKED);
    maxRescheduled.setRescheduleCount(2);
    when(bookingRepository.findById(9L)).thenReturn(Optional.of(maxRescheduled));
    ApiException limitEx = assertThrows(ApiException.class,
        () -> bookingService.rescheduleBooking(9L, "2026-12-28", "09:00"));
    assertEquals(HttpStatus.CONFLICT, limitEx.getStatus());

    Booking todaySession = booking(1L, yoga60, LocalDate.of(2026, 12, 22), LocalTime.of(7, 0), BookingStatus.BOOKED);
    when(bookingRepository.findById(1L)).thenReturn(Optional.of(todaySession));
    ApiException todayEx = assertThrows(ApiException.class,
        () -> bookingService.rescheduleBooking(1L, "2026-12-23", "09:00"));
    assertEquals(HttpStatus.CONFLICT, todayEx.getStatus());

    Booking pastSession = booking(14L, boxing60, LocalDate.of(2026, 12, 19), LocalTime.of(19, 0), BookingStatus.BOOKED);
    when(bookingRepository.findById(14L)).thenReturn(Optional.of(pastSession));
    ApiException pastEx = assertThrows(ApiException.class,
        () -> bookingService.rescheduleBooking(14L, "2026-12-23", "09:00"));
    assertEquals(HttpStatus.CONFLICT, pastEx.getStatus());

    Booking future = booking(8L, yoga90, LocalDate.of(2026, 12, 25), LocalTime.of(19, 0), BookingStatus.BOOKED);
    when(bookingRepository.findById(8L)).thenReturn(Optional.of(future));
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class,
        () -> bookingService.rescheduleBooking(8L, "2026-02-30", "09:00")).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class,
        () -> bookingService.rescheduleBooking(8L, "2026-12-22", "09:00")).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class,
        () -> bookingService.rescheduleBooking(8L, "2026-12-26", "09:15")).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class,
        () -> bookingService.rescheduleBooking(8L, "2026-12-26", "21:00")).getStatus());
  }

  // --- Cancel ---

  @Test
  void cancelBooking_memberTiersRoundingAndRescheduleFeeNotRefunded() {
    when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

    // >= 3 days: 0% fee
    Booking threeDays = booking(8L, yoga60, LocalDate.of(2026, 12, 25), LocalTime.of(19, 0), BookingStatus.BOOKED);
    threeDays.setRescheduleFee(19000);
    when(bookingRepository.findById(8L)).thenReturn(Optional.of(threeDays));
    Booking res8 = bookingService.cancelBooking(8L, "MEMBER");
    assertEquals(BookingStatus.CANCELLED, res8.getStatus());
    assertEquals(CancelledBy.MEMBER, res8.getCancelledBy());
    assertEquals(LocalDate.of(2026, 12, 22), res8.getCancelledDate());
    assertEquals(0, res8.getCancelFee());
    assertEquals(185000, res8.getRefundAmount());

    // 1-2 days: 30% fee
    Booking oneDay = booking(4L, boxing90, LocalDate.of(2026, 12, 23), LocalTime.of(9, 0), BookingStatus.BOOKED);
    when(bookingRepository.findById(4L)).thenReturn(Optional.of(oneDay));
    Booking res4 = bookingService.cancelBooking(4L, "MEMBER");
    assertEquals(66000, res4.getCancelFee());
    assertEquals(154000, res4.getRefundAmount());

    // 0 days: 50% of 185,000 = 92,500 -> rounded 93,000; refund = 92,000
    Booking sameDay = booking(1L, yoga60, LocalDate.of(2026, 12, 22), LocalTime.of(7, 0), BookingStatus.BOOKED);
    when(bookingRepository.findById(1L)).thenReturn(Optional.of(sameDay));
    Booking res1 = bookingService.cancelBooking(1L, "MEMBER");
    assertEquals(93000, res1.getCancelFee());
    assertEquals(92000, res1.getRefundAmount());
  }

  @Test
  void cancelBooking_gymRefundsPriceAndRescheduleFee() {
    when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

    Booking rescheduled = booking(9L, yoga90, LocalDate.of(2026, 12, 27), LocalTime.of(8, 0), BookingStatus.BOOKED);
    rescheduled.setRescheduleCount(2);
    rescheduled.setRescheduleFee(45000);
    when(bookingRepository.findById(9L)).thenReturn(Optional.of(rescheduled));

    Booking res = bookingService.cancelBooking(9L, "GYM");
    assertEquals(BookingStatus.CANCELLED, res.getStatus());
    assertEquals(CancelledBy.GYM, res.getCancelledBy());
    assertEquals(0, res.getCancelFee());
    assertEquals(195000, res.getRefundAmount());
  }

  @Test
  void cancelBooking_absentMemberRulePastSession() {
    when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

    // Past session cancelled by MEMBER -> 100% penalty, 0 refund (rescheduleFee not refunded)
    Booking pastMember = booking(14L, boxing60, LocalDate.of(2026, 12, 19), LocalTime.of(19, 0), BookingStatus.BOOKED);
    pastMember.setRescheduleFee(25000);
    when(bookingRepository.findById(14L)).thenReturn(Optional.of(pastMember));

    Booking resMember = bookingService.cancelBooking(14L, "MEMBER");
    assertEquals(BookingStatus.CANCELLED, resMember.getStatus());
    assertEquals(250000, resMember.getCancelFee());
    assertEquals(0, resMember.getRefundAmount());

    // Past session cancelled by GYM -> 0 fee, full refund including rescheduleFee
    Booking pastGym = booking(23L, boxing60, LocalDate.of(2026, 12, 19), LocalTime.of(10, 0), BookingStatus.BOOKED);
    pastGym.setRescheduleFee(25000);
    when(bookingRepository.findById(23L)).thenReturn(Optional.of(pastGym));

    Booking resGym = bookingService.cancelBooking(23L, "GYM");
    assertEquals(0, resGym.getCancelFee());
    assertEquals(275000, resGym.getRefundAmount());
  }

  @Test
  void cancelBooking_invalidCancelledByAndNonBooked() {
    Booking booked = booking(1L, yoga60, LocalDate.of(2026, 12, 22), LocalTime.of(7, 0), BookingStatus.BOOKED);
    when(bookingRepository.findById(1L)).thenReturn(Optional.of(booked));
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class,
        () -> bookingService.cancelBooking(1L, null)).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class,
        () -> bookingService.cancelBooking(1L, "ADMIN")).getStatus());

    Booking checkedIn = booking(11L, fitness60, LocalDate.of(2026, 12, 21), LocalTime.of(17, 0), BookingStatus.CHECKED_IN);
    when(bookingRepository.findById(11L)).thenReturn(Optional.of(checkedIn));
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class,
        () -> bookingService.cancelBooking(11L, "MEMBER")).getStatus());
  }

  // --- Monthly Report ---

  @Test
  void getMonthlyReport_calculatesNovemberAndExcludesBooked() {
    Booking novYoga = booking(18L, yoga90, LocalDate.of(2026, 11, 12), LocalTime.of(8, 0), BookingStatus.CHECKED_IN);
    Booking novBoxing = booking(16L, boxing90, LocalDate.of(2026, 11, 28), LocalTime.of(9, 0), BookingStatus.CHECKED_IN);
    Booking novFitnessCancelled = booking(17L, fitness60, LocalDate.of(2026, 11, 20), LocalTime.of(18, 0), BookingStatus.CANCELLED);
    novFitnessCancelled.setCancelFee(150000);
    novFitnessCancelled.setRefundAmount(150000);
    Booking novBookedExcluded = booking(99L, yoga60, LocalDate.of(2026, 11, 25), LocalTime.of(10, 0), BookingStatus.BOOKED);
    Booking decOtherMonth = booking(13L, yoga60, LocalDate.of(2026, 12, 15), LocalTime.of(7, 0), BookingStatus.CHECKED_IN);

    when(bookingRepository.findAll()).thenReturn(
        List.of(novYoga, novBoxing, novFitnessCancelled, novBookedExcluded, decOtherMonth));

    Map<String, Object> report = bookingService.getMonthlyReport("2026-11");
    assertEquals("2026-11", report.get("month"));

    @SuppressWarnings("unchecked")
    List<MonthlyCategoryReport> categories = (List<MonthlyCategoryReport>) report.get("categories");
    assertEquals(List.of(
        new MonthlyCategoryReport(ClassCategory.YOGA, 1, 0, 150000),
        new MonthlyCategoryReport(ClassCategory.BOXING, 1, 0, 220000),
        new MonthlyCategoryReport(ClassCategory.FITNESS, 0, 1, 150000)
    ), categories);
  }

  @Test
  void getMonthlyReport_emptyMonthReturnsAllCategoriesWithZeros() {
    when(bookingRepository.findAll()).thenReturn(List.of());

    Map<String, Object> report = bookingService.getMonthlyReport("2026-01");
    assertEquals("2026-01", report.get("month"));

    @SuppressWarnings("unchecked")
    List<MonthlyCategoryReport> categories = (List<MonthlyCategoryReport>) report.get("categories");
    assertEquals(List.of(
        new MonthlyCategoryReport(ClassCategory.YOGA, 0, 0, 0),
        new MonthlyCategoryReport(ClassCategory.BOXING, 0, 0, 0),
        new MonthlyCategoryReport(ClassCategory.FITNESS, 0, 0, 0)
    ), categories);
  }

  @Test
  void getMonthlyReport_invalidMonthThrows400() {
    for (String bad : new String[] { null, "", "2026-1", "2026-13", "2026/11" }) {
      ApiException ex = assertThrows(ApiException.class, () -> bookingService.getMonthlyReport(bad));
      assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
    }
  }
}
