# Implementation Plan – FitSlot Booking

## Execution Approach
- Commit 1 (`chore: initial starter-kit`) is already created on `main`.
- Commit 2 (`docs: add conventions, specification, and implementation plan`) locks in `CONVENTIONS.md`, `SPEC.md`, and `PLAN.md` before delegating implementation steps to subagents.
- Each implementation step is delegated in small increments, compiled, tested against real MySQL + Spring Boot + React, and committed separately.

---

## Step 1 – Mục 4.1: Ordering Bug Fix, Category Filter & Check-in
- **Backend**:
  - Update `BookingRepository` to `findAllByOrderBySessionDateAscStartTimeAscIdAsc()`.
  - Update `BookingService.listBookings(statusFilter, categoryFilter)` and `BookingController.listBookings(...)` to support optional `category` filter (`400` on invalid value) combined with `status`.
  - Add `BookingService.checkInBooking(Long id)` and `POST /api/bookings/{id}/check-in` (`404` missing, `409` non-`BOOKED` or `sessionDate != TODAY`).
- **Frontend**:
  - Update `bookingsApi.js` (`fetchBookings({ status, category })`, `checkInBooking(id)`).
  - Update `App.jsx` with category `<select>` filter and `Check-in` button on `BOOKED` rows.
- **Verification**:
  - `./gradlew.bat compileJava` succeeds; `npm run build` succeeds.
  - Reload `database/init.sql`, start Backend & Frontend.
  - `curl.exe` tests: list ordering (`#18` `2026-11-12` first, `#12` `2026-12-23` not first), `category=YOGA&status=BOOKED`, invalid `category=SWIMMING` -> `400`, check-in `#1` (`2026-12-22`) -> `200`, check-in `#4` (`2026-12-23`) -> `409`, check-in `#11` (`CHECKED_IN`) -> `409`, check-in `#999` -> `404`.
  - UI test in browser (filter & check-in, no console errors).
- **Commit 3**: `feat: fix booking ordering, add category filter and check-in`

---

## Step 2 – Mục 4.2: Reschedule with Fee & MySQL History
- **Backend & MySQL**:
  - Create `RescheduleLog` entity (`reschedule_logs` table, auto-created by Hibernate `ddl-auto=update`) and `RescheduleLogRepository`.
  - Create `RescheduleBookingRequest` DTO.
  - Implement `BookingService.getBookingDetail(Long id)` and `BookingService.rescheduleBooking(Long id, String newDate, String newStartTime)` (`@Transactional`) using `calculateRoundedPercent`.
  - Expose `GET /api/bookings/{id}` and `POST /api/bookings/{id}/reschedule` in `BookingController`.
- **Frontend**:
  - Add `fetchBookingDetail(id)` and `rescheduleBooking(id, payload)` to `bookingsApi.js`.
  - Add `Đổi lịch` action & form and `Lịch sử` panel/modal in `App.jsx` displaying persisted history.
- **Verification**:
  - `./gradlew.bat compileJava` & `npm run build` succeed.
  - `curl.exe` tests: `#8` (`185,000`) to `2026-12-26 07:00` -> fee `19,000`; `12:00` and `16:30` -> `20%`; `17:00` -> `30%`; `#5` to `2026-12-23 10:00` (overlap `#4`) -> `409`; `#5` to `2026-12-23 10:30` (adjacent) -> `200`; reschedule into `#12` (`CANCELLED` slot) -> `200`; `#9` (already 2 reschedules) -> `409`; `#1` (today) -> `409`; invalid date/time -> `400`; `GET /api/bookings/{id}` returns persisted history.
  - Verify `reschedule_logs` rows in MySQL and reload React page to confirm history persists.
- **Commit 4**: `feat: add booking reschedule with fee calculation and MySQL history`

---

## Step 3 – Mục 4.3: Cancellation, Absent-Member Rule & Monthly Report
- **Backend**:
  - Create `CancelBookingRequest` DTO and `BookingService.cancelBooking(Long id, String rawCancelledBy)` implementing normal cancellation (`MEMBER` 0%/30%/50%, `GYM` full refund including `rescheduleFee`) and the self-decided absent-member rule (`sessionDate < TODAY` with `MEMBER` -> 100% fee, `refundAmount = 0`, `CANCELLED`; `GYM` -> 0 fee, full refund).
  - Create `BookingService.getMonthlyReport(String rawMonth)` and `ReportController` (`GET /api/reports/monthly?month=YYYY-MM`).
  - Expose `POST /api/bookings/{id}/cancel` in `BookingController`.
- **Frontend**:
  - Add `cancelBooking(id, cancelledBy)` and `fetchMonthlyReport(month)` to `bookingsApi.js`.
  - Add `Huỷ buổi` controls (`MEMBER` / `GYM`) on `BOOKED` rows and Monthly Report section in `App.jsx`.
- **Verification**:
  - `./gradlew.bat compileJava` & `npm run build` succeed.
  - `curl.exe` tests: `#4` (`MEMBER`, 1 day) -> fee `66,000`, refund `154,000`; `#1` (`MEMBER`, 0 days) -> fee `93,000`, refund `92,000`; `#8` (`MEMBER`, 3 days) -> fee `0`, refund `185,000`; `#9` (`GYM`, `rescheduleFee = 45,000`) -> fee `0`, refund `195,000`; `#14` (absent member, `2026-12-19`) -> fee `250,000`, refund `0`, `CANCELLED`; invalid `cancelledBy` -> `400`; cancel `CHECKED_IN` -> `409`; check-in/reschedule after `CANCELLED` -> `409`; `GET /api/reports/monthly?month=2026-11` -> YOGA `150,000`, BOXING `220,000`, FITNESS `150,000`; invalid `month` -> `400`.
  - UI test in browser (cancel & monthly report, no console errors).
- **Commit 5**: `feat: add booking cancellation, absent-member rule, and monthly report`

---

## Step 4 – Mục 4.4 & 4.5: `sample-agent.diff` Review, Fresh-DB E2E & Submission
- Analyze `sample-agent.diff` and document the 3 bugs, real-data consequences, and fixes in `submission.md` Section 5.
- Reset MySQL using original `database/init.sql`, restart Backend and Frontend, execute and record all real evidence in `submission.md` Sections 1–4 & 6.
- Run `npm run build` in `frontend/`, verify `git status` is clean (no `.env`, `build/`, `.gradle/`, `node_modules/`), and verify `git diff --stat <first-commit> HEAD`.
- **Commit 6**: `docs: complete submission evidence and agent diff review`
