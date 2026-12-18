# Specification – FitSlot Booking (`fitslot-booking`)

## 1. System Baseline & Invariants
- **System Date (`TODAY`)**: Configured via `FITSLOT_TODAY` in `.env` (`2026-12-22`).
- **Operating Hours**: `06:00` to `22:00`. Start time minutes must be `00` or `30`. End time = `startTime + trainer.sessionMinutes` (`60` or `90` minutes), must be `<= 22:00`.
- **Trainer Time Overlap**: Two sessions of the same trainer on the same `sessionDate` overlap iff `startA < endB && startB < endA`. Adjacent sessions (e.g., `09:00-10:30` and `10:30-11:30`) do not overlap.
- **Active Slot Statuses**: Only `BOOKED` and `CHECKED_IN` hold a trainer's time slot. `CANCELLED` sessions never block new bookings or reschedules.
- **Currency & Rounding**: Integer VND. Round to nearest `1,000 VND`: remainder `>= 500` rounds up, `< 500` rounds down (e.g., `18,500 -> 19,000`, `37,000 -> 37,000`).

---

## 2. Feature Specifications

### 2.1. Mục 4.1 – Booking Ordering, Category Filter & Check-in
1. **Booking List Ordering & Filtering** (`GET /api/bookings?status=...&category=...`):
   - **Fix bug**: Always sort by `session_date ASC`, then `start_time ASC`, then `id ASC`, whether unfiltered or filtered by `status`, `category`, or both.
   - **Query param `status`** (optional): `""` or omitted = all; otherwise must be `BOOKED`, `CHECKED_IN`, or `CANCELLED`. Invalid -> `400`.
   - **Query param `category`** (optional): `""` or omitted = all; otherwise must be `YOGA`, `BOXING`, or `FITNESS`. Invalid -> `400`.
   - Both filters apply together as logical AND.
2. **Check-in** (`POST /api/bookings/{id}/check-in`):
   - Booking not found -> `404`.
   - Status is not `BOOKED` (`CHECKED_IN` or `CANCELLED`) -> `409`.
   - `booking.sessionDate` is not equal to `TODAY` (either past or future) -> `409`.
   - Success (`200`): updates status to `CHECKED_IN`, returns `{ "booking": ... }`.
3. **Frontend (React)**:
   - Add class category `<select>` (`Tất cả loại lớp`, `Yoga`, `Boxing`, `Thể hình`) working together with status filter.
   - Add `Check-in` action button on `BOOKED` rows.

---

### 2.2. Mục 4.2 – Reschedule with Fee & History
1. **Database Table `reschedule_logs`** (auto-created by JPA `RescheduleLog`):
   - `id` (`BIGINT AUTO_INCREMENT PRIMARY KEY`)
   - `booking_id` (`BIGINT NOT NULL`)
   - `old_date` (`DATE NOT NULL`)
   - `old_start_time` (`TIME NOT NULL`)
   - `new_date` (`DATE NOT NULL`)
   - `new_start_time` (`TIME NOT NULL`)
   - `fee` (`INT NOT NULL`)
   - `created_at` (`DATE NOT NULL`, set to `TODAY`)
2. **Endpoints**:
   - `GET /api/bookings/{id}`: Returns `{ "booking": ..., "history": [...] }` (ordered by `id ASC`). Returns `404` if booking not found.
   - `POST /api/bookings/{id}/reschedule` with JSON `{ "newDate": "YYYY-MM-DD", "newStartTime": "HH:mm" }`:
     - Booking not found -> `404`.
     - Status != `BOOKED` (`CHECKED_IN` or `CANCELLED`) -> `409`.
     - Deadline: must be at least 1 day before current `sessionDate`. If `sessionDate <= TODAY` -> `409`.
     - `newDate`: valid `YYYY-MM-DD`, real calendar date, `newDate > TODAY`, and `newDate <= currentSessionDate.plusDays(7)`. Invalid -> `400`.
     - `newStartTime`: valid `HH:mm`, minute `00` or `30`, `>= 06:00` and ends `<= 22:00` for the booking's trainer. Invalid -> `400`.
     - Unchanged slot: `newDate == currentSessionDate && newStartTime == currentStartTime` -> `400`.
     - Reschedule limit: `rescheduleCount >= 2` -> `409`.
     - Trainer conflict: same trainer, `newDate`, status in `{BOOKED, CHECKED_IN}`, excluding current booking ID, overlapping `[newStartTime, newStartTime + sessionMinutes)` -> `409`.
     - Fee calculation (on `booking.price`, rounded to nearest `1,000 VND`):
       - `newStartTime < 12:00` -> `10%`
       - `12:00 <= newStartTime < 17:00` -> `20%`
       - `newStartTime >= 17:00` -> `30%`
     - Updates booking: `sessionDate = newDate`, `startTime = newStartTime`, `rescheduleCount += 1`, `rescheduleFee += fee`. Trainer and `price` do not change.
     - Inserts `RescheduleLog` with old/new date & time, `fee`, `createdAt = TODAY`.
     - Returns `200` `{ "booking": ..., "fee": fee, "history": [...] }`.
3. **Frontend (React)**:
   - Add `Đổi lịch` action button on `BOOKED` rows opening an inline/modal reschedule form (`newDate`, `newStartTime`).
   - Add `Lịch sử` button/section on rows (especially with `rescheduleCount > 0` or any booking) calling `GET /api/bookings/{id}` to display persisted reschedule logs from MySQL even after page reload.

---

### 2.3. Mục 4.3 – Cancellation, Self-Decided Absent-Member Rule & Monthly Report
1. **Cancel Booking** (`POST /api/bookings/{id}/cancel`) with JSON `{ "cancelledBy": "MEMBER" | "GYM" }`:
   - Booking not found -> `404`.
   - Status != `BOOKED` (`CHECKED_IN` or `CANCELLED`) -> `409`.
   - `cancelledBy`: required; must be `"MEMBER"` or `"GYM"`. Missing, null, or any other value -> `400`.
   - Let `daysBefore = ChronoUnit.DAYS.between(TODAY, booking.getSessionDate())`:
     - **Case `cancelledBy == GYM`**:
       - `cancelFee = 0`
       - `refundAmount = booking.price + booking.rescheduleFee`
     - **Case `cancelledBy == MEMBER` and `daysBefore >= 0`** (normal upcoming/same-day cancellation):
       - `daysBefore >= 3`: `0%` fee -> `cancelFee = 0`
       - `daysBefore == 1 || daysBefore == 2`: `30%` of `price`, rounded to nearest `1,000 VND`
       - `daysBefore == 0`: `50%` of `price`, rounded to nearest `1,000 VND`
       - `refundAmount = booking.price - cancelFee` (`rescheduleFee` is NOT refunded)
     - **Case `daysBefore < 0` (Absent Member / Học viên vắng mặt — Self-Decided Rule)**:
       See Section 3 below!
   - Updates booking: `status = CANCELLED`, `cancelFee`, `refundAmount`, `cancelledBy`, `cancelledDate = TODAY`.
   - Returns `200` `{ "booking": ... }`.
   - Once `CANCELLED`, any subsequent check-in or reschedule returns `409`.

2. **Monthly Report** (`GET /api/reports/monthly?month=YYYY-MM`):
   - `month` query param is required, must match `^\d{4}-\d{2}$` and be a valid `YearMonth`. Missing or invalid -> `400`.
   - Considers bookings whose `sessionDate` falls in `month`.
   - Groups by `ClassCategory` and always returns all 3 categories (`YOGA`, `BOXING`, `FITNESS`), with `0` values if a category has no matching sessions.
   - For each category:
     - `checkedInCount`: number of `CHECKED_IN` bookings in that month & category.
     - `cancelledCount`: number of `CANCELLED` bookings in that month & category.
     - `revenue`: sum of `(price + rescheduleFee - refundAmount)` across `CHECKED_IN` and `CANCELLED` bookings in that month & category. (`BOOKED` bookings are excluded.)
   - Response `200`: `{ "month": "YYYY-MM", "categories": [ { "category": "YOGA", "checkedInCount": ..., "cancelledCount": ..., "revenue": ... }, ... ] }`.

3. **Frontend (React)**:
   - Add `Huỷ buổi` action on `BOOKED` rows allowing selection of `MEMBER` or `GYM` (and clear indication for past `BOOKED` no-show sessions).
   - Add Monthly Report panel with `month` picker (`YYYY-MM`, e.g., `2026-11`, `2026-12`) showing `YOGA`, `BOXING`, `FITNESS` rows (`Số buổi đã tập`, `Số buổi huỷ`, `Doanh thu`).

---

## 3. Quy tắc tự quyết – Học viên vắng mặt (Mục 4.3)
- **Câu hỏi đặt ra**: Khi một buổi tập đã qua ngày tập (`sessionDate < TODAY`) mà vẫn ở trạng thái `BOOKED` và chưa `CHECKED_IN` (học viên vắng mặt không đến tập, ví dụ buổi `#14` ngày `2026-12-19` khi `TODAY = 2026-12-22`), hệ thống xử lý như thế nào: có tính phí không, tính bao nhiêu, buổi chuyển sang trạng thái nào, và xử lý bằng thao tác nào?
- **Quyết định nghiệp vụ**:
  1. **Thao tác xử lý**: Lễ tân xử lý buổi vắng mặt bằng thao tác **Huỷ buổi** (`POST /api/bookings/{id}/cancel`, trên giao diện là nút **Huỷ buổi** / **Huỷ (Vắng mặt)**) với `cancelledBy`:
     - Nếu `cancelledBy = "MEMBER"` (học viên tự ý vắng mặt / no-show):
       - **Phí phạt**: Thu **100% giá buổi** (`cancelFee = price`), tiền hoàn `refundAmount = 0` (phí đổi lịch đã trả trước đó nếu có cũng không được hoàn).
       - **Trạng thái mới**: Chuyển từ `BOOKED` sang `CANCELLED`, ghi `cancelledBy = MEMBER`, `cancelledDate = TODAY`.
     - Nếu `cancelledBy = "GYM"` (buổi trong quá khứ không diễn ra do lỗi phòng tập/HLV):
       - **Phí phạt**: `cancelFee = 0`, hoàn `refundAmount = price + rescheduleFee`.
       - **Trạng thái mới**: Chuyển sang `CANCELLED`, ghi `cancelledBy = GYM`, `cancelledDate = TODAY`.
  2. **Các thao tác khác**: Buổi `sessionDate < TODAY` không thể `check-in` (`409`) và không thể `đổi lịch` (`409`).
- **Lý do**:
  - Huấn luyện viên đã giữ khung giờ và sẵn sàng dạy trong ngày tập đã qua, nên học viên vắng mặt không báo trước (`MEMBER`) phải chịu 100% giá buổi (mức phạt cao hơn huỷ đúng ngày tập 50%).
  - Chuyển sang `CANCELLED` (giữ nguyên bộ 3 trạng thái `BOOKED`, `CHECKED_IN`, `CANCELLED`) giúp báo cáo doanh thu tháng ghi nhận đúng `price + rescheduleFee - 0` cho buổi vắng mặt mà không cần thêm trạng thái mới làm lệch cấu trúc dữ liệu.
- **Ca kiểm (Test case)**:
  - Buổi `#14` (`sessionDate = 2026-12-19 < TODAY = 2026-12-22`, `price = 250000`, `rescheduleFee = 0`, `status = BOOKED`):
    - Gọi `POST /api/bookings/14/cancel` với body `{"cancelledBy": "MEMBER"}` -> HTTP `200`, trả về `status = "CANCELLED"`, `cancelFee = 250000`, `refundAmount = 0`, `cancelledBy = "MEMBER"`, `cancelledDate = "2026-12-22"`.
    - Kiểm tra `GET /api/reports/monthly?month=2026-12` trước và sau khi huỷ `#14`: mục `BOXING` tăng `cancelledCount` thêm `1` và `revenue` tăng thêm `250000` VND.

---

## 4. Trường hợp biên (Edge Cases)
1. **Ordering**: Bookings on the same date (`2026-12-24`: `#10` at `06:30`, `#2` at `18:00`) sort by `start_time ASC`; same date & start time sort by `id ASC`. Applies with `status`, `category`, or both filters.
2. **Reschedule fee boundaries**: `11:30` -> `10%`; `12:00` -> `20%`; `16:30` -> `20%`; `17:00` -> `30%`. Half-thousand rounding: `10%` of `185,000` = `18,500` -> `19,000`.
3. **Reschedule date boundaries**:
   - `sessionDate = 2026-12-22` (`TODAY`) or `2026-12-19` (`< TODAY`) -> `409`.
   - `newDate = 2026-12-22` (`<= TODAY`) -> `400`.
   - `newDate = 2026-12-26 + 7 = 2027-01-02` -> allowed; `2027-01-03` -> `400`.
   - `newDate = 2026-12-23` when `currentSessionDate = 2026-12-26` (earlier than original, still `> TODAY`) -> allowed.
   - `newDate` invalid calendar date like `2026-02-30` -> `400`.
4. **Reschedule time & trainer conflict**:
   - `90`-minute trainer ending at `22:00` can start at `20:30` (ends `22:00`), NOT `21:00` (ends `22:30` -> `400`).
   - Adjacent slot (`09:00-10:30` existing, reschedule to `10:30`) -> allowed.
   - Overlapping `CANCELLED` session (`#12` on `2026-12-23 06:00` CANCELLED) -> does NOT block rescheduling trainer 2 to `2026-12-23 06:00`.
   - Rescheduling a booking to overlap *itself* at a shifted time on the same date (e.g., moving `09:00-10:30` to `09:30-11:00`) -> must ignore `booking.id` so it doesn't self-conflict.
5. **Cancel edge cases**:
   - Missing body or `cancelledBy` missing / `"ADMIN"` -> `400`.
   - `GYM` cancels a rescheduled booking (`#9`: `price = 150,000`, `rescheduleFee = 45,000`) -> `cancelFee = 0`, `refundAmount = 195,000`.
   - `MEMBER` cancels `daysBefore = 1` (`#4`: `2026-12-23`, `price = 220,000`) -> `30%` = `66,000`, `refundAmount = 154,000`.
   - `MEMBER` cancels `daysBefore = 0` (`#1`: `2026-12-22`, `price = 185,000`) -> `50%` = `92,500` -> rounded `93,000`, `refundAmount = 92,000`.
   - `MEMBER` cancels `daysBefore >= 3` (`#8`: `2026-12-25`, `daysBefore = 3`) -> `cancelFee = 0`, `refundAmount = 185,000`.
6. **Monthly report edge cases**:
   - Missing `month`, `"2026-1"`, `"2026-13"`, `"2026/11"` -> `400`.
   - Month with zero sessions (e.g., `"2026-01"`) -> returns all 3 categories (`YOGA`, `BOXING`, `FITNESS`) with `0` counts and `0` revenue.
   - `BOOKED` sessions in `2026-12` are excluded from `revenue`, `checkedInCount`, and `cancelledCount`.

---

## 5. Phạm vi không làm (Out of Scope)
- Không thêm xác thực đăng nhập, phân quyền, hay quản lý tài khoản người dùng.
- Không sửa giá trị `FITSLOT_TODAY=2026-12-22` trong `.env`.
- Không sửa tệp `sample-agent.diff`.
- Không thay đổi cấu trúc bảng `trainers`, `bookings` trong `database/init.sql` hoặc làm hỏng cơ chế khởi chạy với `init.sql` gốc.
- Không thay đổi nghiệp vụ sẵn có của `GET /api/trainers` và `POST /api/bookings`.
- Không thêm chức năng ngoài đề (xuất PDF/Excel, thanh toán online, sửa/xoá HLV, phân trang).
