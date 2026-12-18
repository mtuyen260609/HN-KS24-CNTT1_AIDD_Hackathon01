package com.fitslot.service;

import com.fitslot.dto.CreateBookingRequest;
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
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookingService {
  public static final LocalTime OPENING_TIME = LocalTime.of(6, 0);
  public static final LocalTime CLOSING_TIME = LocalTime.of(22, 0);
  public static final int MAX_RESCHEDULE_COUNT = 2;
  public static final int MAX_RESCHEDULE_DAYS_LATER = 7;
  private static final List<BookingStatus> ACTIVE_STATUSES = List.of(BookingStatus.BOOKED, BookingStatus.CHECKED_IN);

  private final BookingRepository bookingRepository;
  private final TrainerRepository trainerRepository;
  private final RescheduleLogRepository rescheduleLogRepository;
  private final String configuredToday;

  public BookingService(
      BookingRepository bookingRepository,
      TrainerRepository trainerRepository,
      RescheduleLogRepository rescheduleLogRepository,
      @Value("${fitslot.today:2026-12-22}") String configuredToday) {
    this.bookingRepository = bookingRepository;
    this.trainerRepository = trainerRepository;
    this.rescheduleLogRepository = rescheduleLogRepository;
    this.configuredToday = configuredToday;
  }

  public LocalDate getToday() {
    return LocalDate.parse(configuredToday);
  }

  public LocalDate parseStrictDate(String rawDate, String fieldName) {
    if (rawDate == null || !rawDate.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must be a valid YYYY-MM-DD date");
    }
    try {
      return LocalDate.parse(rawDate);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is not a valid calendar date");
    }
  }

  /** HH:mm, minutes 00 or 30, the session starts at 06:00 or later and ends at 22:00 or earlier. */
  public LocalTime parseStartTime(String rawTime, String fieldName, int sessionMinutes) {
    if (rawTime == null || !rawTime.matches("^\\d{2}:\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must be a valid HH:mm time");
    }
    LocalTime time;
    try {
      time = LocalTime.parse(rawTime);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is not a valid time");
    }
    if (time.getMinute() != 0 && time.getMinute() != 30) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must start on the hour or half hour");
    }
    if (time.isBefore(OPENING_TIME) || time.isAfter(CLOSING_TIME.minusMinutes(sessionMinutes))) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "The session must start at 06:00 or later and end by 22:00");
    }
    return time;
  }

  /** Each session runs from its start (included) to its end (excluded): 08:00-09:00 and 09:00-10:00 do not overlap. */
  public static boolean timesOverlap(LocalTime startA, LocalTime endA, LocalTime startB, LocalTime endB) {
    return startA.isBefore(endB) && startB.isBefore(endA);
  }

  /** Round price * percent / 100 to the nearest 1,000 VND (half-up from 500 VND). */
  public static int calculateRoundedPercent(int price, int percent) {
    return (int) (((long) price * percent + 50_000L) / 100_000L * 1000L);
  }

  public static int reschedulePercent(LocalTime newStartTime) {
    if (newStartTime.isBefore(LocalTime.of(12, 0))) {
      return 10;
    }
    if (newStartTime.isBefore(LocalTime.of(17, 0))) {
      return 20;
    }
    return 30;
  }

  public List<Trainer> listTrainers() {
    return trainerRepository.findAllByOrderByIdAsc();
  }

  /** Sessions are listed by session date, then start time (earliest first), then id. */
  public List<Booking> listBookings(String statusFilter, String categoryFilter) {
    BookingStatus status = null;
    if (statusFilter != null && !statusFilter.isEmpty()) {
      try {
        status = BookingStatus.valueOf(statusFilter);
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid status filter");
      }
    }

    ClassCategory category = null;
    if (categoryFilter != null && !categoryFilter.isEmpty()) {
      try {
        category = ClassCategory.valueOf(categoryFilter);
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid category filter");
      }
    }

    List<Booking> bookings = bookingRepository.findAllByOrderBySessionDateAscStartTimeAscIdAsc();
    if (status != null || category != null) {
      final BookingStatus targetStatus = status;
      final ClassCategory targetCategory = category;
      bookings = bookings.stream()
          .filter(b -> targetStatus == null || b.getStatus() == targetStatus)
          .filter(b -> targetCategory == null || b.getTrainer().getCategory() == targetCategory)
          .toList();
    }
    return bookings;
  }

  private Booking findBooking(Long bookingId) {
    return bookingRepository.findById(bookingId)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Booking not found"));
  }

  public Map<String, Object> getBookingDetail(Long bookingId) {
    Booking booking = findBooking(bookingId);
    List<RescheduleLog> history = rescheduleLogRepository.findByBookingIdOrderByIdAsc(bookingId);
    return Map.of("booking", booking, "history", history);
  }

  public Booking checkInBooking(Long bookingId) {
    Booking booking = findBooking(bookingId);
    if (booking.getStatus() != BookingStatus.BOOKED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only BOOKED sessions can be checked in");
    }
    if (!booking.getSessionDate().equals(getToday())) {
      throw new ApiException(HttpStatus.CONFLICT, "Check-in is only allowed on the session date");
    }
    booking.setStatus(BookingStatus.CHECKED_IN);
    return bookingRepository.save(booking);
  }

  /** Cancels a BOOKED session and calculates fee/refund, including absent-member no-shows. */
  public Booking cancelBooking(Long bookingId, String rawCancelledBy) {
    Booking booking = findBooking(bookingId);
    if (booking.getStatus() != BookingStatus.BOOKED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only BOOKED sessions can be cancelled");
    }
    if (rawCancelledBy == null || rawCancelledBy.isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "cancelledBy must be MEMBER or GYM");
    }
    CancelledBy cancelledBy;
    try {
      cancelledBy = CancelledBy.valueOf(rawCancelledBy);
    } catch (IllegalArgumentException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "cancelledBy must be MEMBER or GYM");
    }

    LocalDate today = getToday();
    long daysBefore = ChronoUnit.DAYS.between(today, booking.getSessionDate());

    int cancelFee;
    int refundAmount;
    if (cancelledBy == CancelledBy.GYM) {
      cancelFee = 0;
      refundAmount = booking.getPrice() + booking.getRescheduleFee();
    } else if (daysBefore < 0) {
      // Past session left BOOKED (absent member): 100% penalty and no refund, including reschedule fees.
      cancelFee = booking.getPrice();
      refundAmount = 0;
    } else {
      int percent = daysBefore >= 3 ? 0 : (daysBefore >= 1 ? 30 : 50);
      cancelFee = calculateRoundedPercent(booking.getPrice(), percent);
      refundAmount = booking.getPrice() - cancelFee;
    }

    booking.setCancelFee(cancelFee);
    booking.setRefundAmount(refundAmount);
    booking.setCancelledBy(cancelledBy);
    booking.setCancelledDate(today);
    booking.setStatus(BookingStatus.CANCELLED);
    return bookingRepository.save(booking);
  }

  /** Aggregates monthly counts and net revenue across all class categories. */
  public Map<String, Object> getMonthlyReport(String rawMonth) {
    if (rawMonth == null || !rawMonth.matches("^\\d{4}-\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "month must be a valid YYYY-MM month");
    }
    YearMonth targetMonth;
    try {
      targetMonth = YearMonth.parse(rawMonth);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "month must be a valid YYYY-MM month");
    }

    Map<ClassCategory, List<Booking>> byCategory = bookingRepository.findAll().stream()
        .filter(b -> YearMonth.from(b.getSessionDate()).equals(targetMonth))
        .filter(b -> b.getStatus() == BookingStatus.CHECKED_IN || b.getStatus() == BookingStatus.CANCELLED)
        .collect(Collectors.groupingBy(b -> b.getTrainer().getCategory()));

    List<MonthlyCategoryReport> categories = new ArrayList<>();
    for (ClassCategory category : ClassCategory.values()) {
      List<Booking> items = byCategory.getOrDefault(category, List.of());
      long checkedInCount = items.stream().filter(b -> b.getStatus() == BookingStatus.CHECKED_IN).count();
      long cancelledCount = items.stream().filter(b -> b.getStatus() == BookingStatus.CANCELLED).count();
      long revenue = items.stream()
          .mapToLong(b -> (long) b.getPrice() + b.getRescheduleFee() - b.getRefundAmount())
          .sum();
      categories.add(new MonthlyCategoryReport(category, checkedInCount, cancelledCount, revenue));
    }

    return Map.of("month", targetMonth.toString(), "categories", categories);
  }

  @Transactional
  public Map<String, Object> rescheduleBooking(Long bookingId, String rawNewDate, String rawNewStartTime) {
    Booking booking = findBooking(bookingId);
    if (booking.getStatus() != BookingStatus.BOOKED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only BOOKED sessions can be rescheduled");
    }
    LocalDate today = getToday();
    if (!booking.getSessionDate().isAfter(today)) {
      throw new ApiException(HttpStatus.CONFLICT, "Reschedule at least 1 day before the session");
    }

    LocalDate newDate = parseStrictDate(rawNewDate, "newDate");
    if (!newDate.isAfter(today)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "newDate must be after today");
    }
    if (newDate.isAfter(booking.getSessionDate().plusDays(MAX_RESCHEDULE_DAYS_LATER))) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "newDate cannot be more than " + MAX_RESCHEDULE_DAYS_LATER + " days after the current session date");
    }

    Trainer trainer = booking.getTrainer();
    LocalTime newStartTime = parseStartTime(rawNewStartTime, "newStartTime", trainer.getSessionMinutes());
    if (newDate.equals(booking.getSessionDate()) && newStartTime.equals(booking.getStartTime())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "New date and time must differ from the current schedule");
    }

    if (booking.getRescheduleCount() >= MAX_RESCHEDULE_COUNT) {
      throw new ApiException(HttpStatus.CONFLICT, "Maximum reschedule limit reached");
    }
    if (trainerIsBusy(trainer, newDate, newStartTime, booking.getId())) {
      throw new ApiException(HttpStatus.CONFLICT, "The trainer already has a session at this time");
    }

    int fee = calculateRoundedPercent(booking.getPrice(), reschedulePercent(newStartTime));
    LocalDate oldDate = booking.getSessionDate();
    LocalTime oldStartTime = booking.getStartTime();

    booking.setSessionDate(newDate);
    booking.setStartTime(newStartTime);
    booking.setRescheduleCount(booking.getRescheduleCount() + 1);
    booking.setRescheduleFee(booking.getRescheduleFee() + fee);
    Booking saved = bookingRepository.save(booking);

    RescheduleLog log = new RescheduleLog();
    log.setBookingId(saved.getId());
    log.setOldDate(oldDate);
    log.setOldStartTime(oldStartTime);
    log.setNewDate(newDate);
    log.setNewStartTime(newStartTime);
    log.setFee(fee);
    log.setCreatedAt(today);
    rescheduleLogRepository.save(log);

    return Map.of(
        "booking", saved,
        "fee", fee,
        "history", rescheduleLogRepository.findByBookingIdOrderByIdAsc(bookingId));
  }

  private boolean trainerIsBusy(Trainer trainer, LocalDate date, LocalTime start, Long excludeBookingId) {
    LocalTime end = start.plusMinutes(trainer.getSessionMinutes());
    return bookingRepository.findByTrainerIdAndSessionDateAndStatusIn(trainer.getId(), date, ACTIVE_STATUSES).stream()
        .filter(other -> excludeBookingId == null || !other.getId().equals(excludeBookingId))
        .anyMatch(other -> timesOverlap(start, end, other.getStartTime(), other.getEndTime()));
  }

  public Booking createBooking(CreateBookingRequest request) {
    if (request == null || request.getMemberName() == null || request.getMemberName().isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "memberName is required");
    }
    if (request.getTrainerId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "trainerId is required");
    }
    Trainer trainer = trainerRepository.findById(request.getTrainerId())
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Trainer not found"));
    LocalDate sessionDate = parseStrictDate(request.getSessionDate(), "sessionDate");
    if (sessionDate.isBefore(getToday())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "sessionDate cannot be in the past");
    }
    LocalTime startTime = parseStartTime(request.getStartTime(), "startTime", trainer.getSessionMinutes());
    if (trainerIsBusy(trainer, sessionDate, startTime, null)) {
      throw new ApiException(HttpStatus.CONFLICT, "The trainer already has a session at this time");
    }

    Booking booking = new Booking();
    booking.setTrainer(trainer);
    booking.setMemberName(request.getMemberName().trim());
    booking.setSessionDate(sessionDate);
    booking.setStartTime(startTime);
    booking.setPrice(trainer.getSessionPrice());
    booking.setStatus(BookingStatus.BOOKED);
    return bookingRepository.save(booking);
  }
}
