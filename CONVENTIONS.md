# Project Conventions – FitSlot Booking (`fitslot-booking`)

## 1. Tech Stack & Runtime Environment
- **Backend**: Java 17 (Gradle toolchain), Spring Boot 3.3.5, Spring Data JPA, MySQL 8 (`localhost:3306/fitslot_db`).
- **Frontend**: React 18 + Vite 5 (`http://localhost:5173`, proxying `/api` to `http://localhost:8080`).
- **System Clock**: Always read `TODAY` via `BookingService.getToday()` (`FITSLOT_TODAY` in `.env`, default `2026-12-22`). Never call `LocalDate.now()` in business logic.

## 2. Naming & Code Structure (Verifiable)
- **Language**: All new filenames, classes, methods, variables, endpoints, DB tables, and DB columns must use clear, meaningful English.
- **Backend Layering**:
  - `controller/`: HTTP routing, request/query param binding, response wrapping (`Map.of(...)` / DTOs). Zero business logic in controllers.
  - `service/`: All validation, business rules, fee/refund calculations, and state transitions. Methods performing multiple writes (e.g., updating `bookings` and inserting `reschedule_logs`) must be annotated with `@Transactional`.
  - `repository/`: Spring Data JPA interfaces only; use explicit method names or `@Query` when needed.
  - `model/`: JPA entities with explicit `@Table` and `@Column(name = "...")` snake_case mappings.
  - `dto/`: Request/response classes (plain POJOs or Java `record`s).
- **No Hardcoding**: Never hardcode trainer IDs, booking IDs, prices, or sample dates. All business rules must work on any dataset matching the schema.

## 3. Error Handling & Data Rules
- **Error Format**: Always throw `ApiException(HttpStatus, message)` so `GlobalExceptionHandler` returns `{ "error": "..." }`.
  - `400 Bad Request`: Missing/invalid input format, invalid enum/date/time/month, out-of-range `newDate`/`newStartTime`, rescheduling to the exact same date & time.
  - `404 Not Found`: Booking ID or Trainer ID does not exist.
  - `409 Conflict`: Status violation (not `BOOKED`), check-in on non-session date, reschedule deadline passed (`sessionDate <= TODAY`), reschedule limit reached (`>= 2`), trainer time overlap.
- **Validation Order**:
  1. Look up entity (`404` if missing).
  2. Check entity status / precondition (`409` if violated).
  3. Validate & parse request inputs (`400` if invalid).
  4. Check business limits & overlaps (`409` if violated).
- **Money & Rounding**:
  - All monetary values (`price`, `rescheduleFee`, `cancelFee`, `refundAmount`, `fee`, `revenue`) are integers in VND (`int`).
  - Rounding to nearest `1,000 VND` (half-up from `500 VND`): compute using exact integer math `((long) price * percent + 50_000L) / 100_000L * 1000L` via a single shared helper method `BookingService.calculateRoundedPercent(int price, int percent)`. Never use truncating integer division before rounding.
- **Date & Time Parsing**:
  - Reuse `BookingService.parseStrictDate(...)` (`YYYY-MM-DD`) and `BookingService.parseStartTime(...)` (`HH:mm`, minute `00` or `30`, `06:00` to `22:00 - sessionMinutes`).
  - Monthly parameter `month` must strictly match `^\d{4}-\d{2}$` and parse as `YearMonth`.

## 4. Database Compatibility
- **Do not break `database/init.sql`**: The grading harness runs the original/custom `init.sql` directly. New tables (e.g., `reschedule_logs`) must be mapped as JPA `@Entity` classes so `spring.jpa.hibernate.ddl-auto=update` creates them automatically when the Backend starts.

## 5. Frontend Conventions
- All API calls live in `frontend/src/api/bookingsApi.js` using `parseResponse`.
- Display errors from `{ "error": "..." }` in the top `.banner.err` without crashing or leaving uncaught console errors.
- Keep existing booking creation, status filter, and table columns working.

## 6. Verification & Git Hygiene (Verifiable)
- **Before every commit**:
  1. Backend compiles cleanly (`./gradlew.bat compileJava` / `test`).
  2. Frontend builds cleanly (`npm run build` in `frontend/`).
  3. Verify implemented endpoints with real `curl.exe` calls against running Backend + MySQL and check UI in browser (no console errors).
- **Git Rules**:
  - Commit 1 is unmodified `starter-kit`.
  - Follow up with small, focused commits per milestone (`feat:`, `fix:`, `docs:`).
  - Never commit `.env`, `backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, `frontend/dist/`, or `*.log`.
  - Never modify `sample-agent.diff` or `FITSLOT_TODAY` in `.env`.
