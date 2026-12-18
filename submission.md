# PHIẾU NỘP BÀI – HACKATHON 01

- **Mã đề:** 03
- **Họ và tên:** Đỗ Minh Tuyến
- **Lớp:** HN-KS24-CNTT1
- **Link repository GitHub:** https://github.com/mtuyen260609/HN-KS24-CNTT1_AIDD_Hackathon01
- **Hệ điều hành:** Windows 
- **Phiên bản Java, Node.js:** OpenJDK 21.0.13 (Gradle toolchain Java 17), Node.js v22.19.0

---

## 1. Tài liệu chuẩn bị trước khi giao việc cho agent (mục 4.5)

Ghi đường dẫn các tệp quy ước dự án, đặc tả và kế hoạch trong repository (giảng viên chấm trực tiếp trên các tệp này). Ghi rõ tệp và mục chứa quyết định của bạn về trường hợp học viên vắng mặt (mục 4.3):

```text
- Quy ước dự án: CONVENTIONS.md
- Đặc tả nghiệp vụ (gồm trường hợp biên và phạm vi không làm): SPEC.md
- Kế hoạch chia bước nhỏ kèm cách kiểm chứng: PLAN.md
- Quyết định quy tắc học viên vắng mặt (mục 4.3): SPEC.md – Mục "3. Quy tắc tự quyết – Học viên vắng mặt (Mục 4.3)"
  (Buổi quá ngày tập sessionDate < TODAY vẫn BOOKED được xử lý bằng thao tác Huỷ buổi POST /api/bookings/{id}/cancel: nếu cancelledBy = MEMBER thì phạt 100% giá buổi, refundAmount = 0, chuyển CANCELLED; nếu cancelledBy = GYM thì miễn phạt và hoàn price + rescheduleFee.)
```

---

## 2. Bằng chứng chạy thật – mục 4.1 (Thứ tự danh sách, lọc theo loại lớp, check-in)

Ghi đầu vào và kết quả chạy thật: ca thành công và ca lỗi (VD: thứ tự danh sách sau khi sửa, lọc loại lớp, loại sai, check-in đúng ngày, check-in khác ngày, check-in buổi không tồn tại).

```shell
# Nạp lại fitslot_db từ fitslot-booking/database/init.sql (FITSLOT_TODAY=2026-12-22)
curl.exe -s http://localhost:8080/api/bookings
curl.exe -s "http://localhost:8080/api/bookings?category=BOXING"
curl.exe -s "http://localhost:8080/api/bookings?status=CHECKED_IN&category=FITNESS"
curl.exe -i "http://localhost:8080/api/bookings?category=SWIMMING"
curl.exe -i -X POST http://localhost:8080/api/bookings/3/check-in
curl.exe -i -X POST http://localhost:8080/api/bookings/5/check-in
curl.exe -i -X POST http://localhost:8080/api/bookings/11/check-in
curl.exe -i -X POST http://localhost:8080/api/bookings/12/check-in
curl.exe -i -X POST http://localhost:8080/api/bookings/888/check-in
```

```text
1) Danh sách toàn bộ buổi tập (HTTP 200, đủ 22 buổi, xếp đúng ngày -> giờ -> id):
   Đầu danh sách:
   - #18 | 2026-11-12 | 08:00 | YOGA    | CHECKED_IN
   - #17 | 2026-11-20 | 18:00 | FITNESS | CANCELLED
   - #16 | 2026-11-28 | 09:00 | BOXING  | CHECKED_IN
   - #22 | 2026-12-05 | 19:30 | FITNESS | CHECKED_IN
   Cuối danh sách:
   - #19 | 2026-12-29 | 20:00 | BOXING  | BOOKED
   - #21 | 2026-12-30 | 12:00 | YOGA    | BOOKED

2) Lọc category=BOXING (HTTP 200, 7 buổi đúng thứ tự ngày/giờ):
   #16 (2026-11-28 09:00), #14 (2026-12-19 19:00), #4 (2026-12-23 09:00),
   #10 (2026-12-24 06:30), #2 (2026-12-24 18:00), #5 (2026-12-26 17:00), #19 (2026-12-29 20:00)

3) Lọc kết hợp status=CHECKED_IN&category=FITNESS (HTTP 200, 3 buổi):
   #22 (2026-12-05 19:30), #15 (2026-12-18 12:00), #11 (2026-12-21 17:00)

4) Lọc loại lớp không hợp lệ (category=SWIMMING):
   HTTP 400 -> {"error":"Invalid category filter"}

5) Check-in buổi #3 (BOOKED, đúng ngày 2026-12-22):
   HTTP 200 -> {"booking":{"id":3,"memberName":"Le Thu Hang","sessionDate":"2026-12-22","startTime":"18:00","endTime":"19:00","price":300000,"status":"CHECKED_IN",...}}

6) Các ca lỗi check-in:
   - #5 (ngày 2026-12-26 != 2026-12-22): HTTP 409 -> {"error":"Check-in is only allowed on the session date"}
   - #11 (đã CHECKED_IN):                HTTP 409 -> {"error":"Only BOOKED sessions can be checked in"}
   - #12 (đã CANCELLED):                 HTTP 409 -> {"error":"Only BOOKED sessions can be checked in"}
   - #888 (không tồn tại):               HTTP 404 -> {"error":"Booking not found"}
```

---

## 3. Bằng chứng chạy thật – mục 4.2 (Đổi lịch và lịch sử)

Ghi các ca: đổi sang từng khung giờ (có ca làm tròn phí), trùng giờ HLV, buổi nối tiếp đúng giờ kết thúc, đổi lần 3, ngày hoặc giờ mới sai, buổi hôm nay, xem lịch sử.

```shell
# Nạp lại dữ liệu mẫu sạch từ init.sql
# 1) Khung < 12:00 (10%, có làm tròn 18.500 -> 19.000): #21 (giá 185.000) sang 08:30
curl.exe -i -X POST http://localhost:8080/api/bookings/21/reschedule -H "Content-Type: application/json" -d "{\"newDate\":\"2026-12-31\",\"newStartTime\":\"08:30\"}"
# 2) Khung 12:00 - <17:00 (20%): #2 sang 12:00 và #19 sang 16:30
curl.exe -i -X POST http://localhost:8080/api/bookings/2/reschedule  -H "Content-Type: application/json" -d "{\"newDate\":\"2026-12-26\",\"newStartTime\":\"12:00\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/19/reschedule -H "Content-Type: application/json" -d "{\"newDate\":\"2026-12-30\",\"newStartTime\":\"16:30\"}"
# 3) Khung >= 17:00 (30%, làm tròn 55.500 -> 56.000): #8 (185.000) sang 17:00
curl.exe -i -X POST http://localhost:8080/api/bookings/8/reschedule  -H "Content-Type: application/json" -d "{\"newDate\":\"2026-12-27\",\"newStartTime\":\"17:00\"}"
# 4) Trùng giờ HLV 4 (#4 đang giữ 2026-12-23 09:00-10:30) vs nối tiếp đúng 10:30
curl.exe -i -X POST http://localhost:8080/api/bookings/5/reschedule  -H "Content-Type: application/json" -d "{\"newDate\":\"2026-12-23\",\"newStartTime\":\"10:00\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/5/reschedule  -H "Content-Type: application/json" -d "{\"newDate\":\"2026-12-23\",\"newStartTime\":\"10:30\"}"
# 5) Buổi đã CANCELLED (#6: 2026-12-26 18:00, HLV 6) không chặn đổi lịch #7 (30%, 52.500 -> 53.000)
curl.exe -i -X POST http://localhost:8080/api/bookings/7/reschedule  -H "Content-Type: application/json" -d "{\"newDate\":\"2026-12-26\",\"newStartTime\":\"18:00\"}"
# 6) Các ca lỗi: đổi lần 3 (#9), buổi hôm nay (#3), ngày sai (2026-02-30), quá 7 ngày, giờ kết thúc >22:00, trùng lịch cũ
curl.exe -i -X POST http://localhost:8080/api/bookings/9/reschedule  -H "Content-Type: application/json" -d "{\"newDate\":\"2026-12-28\",\"newStartTime\":\"10:00\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/3/reschedule  -H "Content-Type: application/json" -d "{\"newDate\":\"2026-12-23\",\"newStartTime\":\"10:00\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/10/reschedule -H "Content-Type: application/json" -d "{\"newDate\":\"2026-02-30\",\"newStartTime\":\"10:00\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/10/reschedule -H "Content-Type: application/json" -d "{\"newDate\":\"2027-01-05\",\"newStartTime\":\"10:00\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/4/reschedule  -H "Content-Type: application/json" -d "{\"newDate\":\"2026-12-25\",\"newStartTime\":\"21:00\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/10/reschedule -H "Content-Type: application/json" -d "{\"newDate\":\"2026-12-24\",\"newStartTime\":\"06:30\"}"
# 7) Xem lịch sử đổi lịch của buổi #21
curl.exe -s http://localhost:8080/api/bookings/21
```

```text
- Đổi #21 sang 2026-12-31 08:30 (<12:00, 10%): HTTP 200 | fee=19000 | rescheduleCount=1 | rescheduleFee=19000
- Đổi #2  sang 2026-12-26 12:00 (20%):         HTTP 200 | fee=50000 | rescheduleCount=1 | rescheduleFee=50000
- Đổi #19 sang 2026-12-30 16:30 (20%):         HTTP 200 | fee=50000 | rescheduleCount=1 | rescheduleFee=50000
- Đổi #8  sang 2026-12-27 17:00 (30%):         HTTP 200 | fee=56000 | rescheduleCount=1 | rescheduleFee=56000
- Đổi #5  sang 2026-12-23 10:00 (trùng #4):    HTTP 409 | {"error":"The trainer already has a session at this time"}
- Đổi #5  sang 2026-12-23 10:30 (nối tiếp #4): HTTP 200 | fee=22000 | endTime=12:00
- Đổi #7  sang 2026-12-26 18:00 (#6 đã huỷ):   HTTP 200 | fee=53000 | rescheduleFee=53000
- Đổi #9  (đã đổi 2 lần):                      HTTP 409 | {"error":"Maximum reschedule limit reached"}
- Đổi #3  (buổi diễn ra hôm nay 2026-12-22):   HTTP 409 | {"error":"Reschedule at least 1 day before the session"}
- Đổi #10 ngày 2026-02-30:                     HTTP 400 | {"error":"newDate is not a valid calendar date"}
- Đổi #10 ngày 2027-01-05 (quá 7 ngày):        HTTP 400 | {"error":"newDate cannot be more than 7 days after the current session date"}
- Đổi #4  giờ 21:00 (HLV 4 90 phút -> 22:30):  HTTP 400 | {"error":"The session must start at 06:00 or later and end by 22:00"}
- Đổi #10 trùng ngày giờ cũ:                   HTTP 400 | {"error":"New date and time must differ from the current schedule"}

GET /api/bookings/21 -> HTTP 200:
{"booking":{"id":21,"sessionDate":"2026-12-31","startTime":"08:30","rescheduleCount":1,"rescheduleFee":19000,...},"history":[{"id":1,"bookingId":21,"oldDate":"2026-12-30","oldStartTime":"12:00","newDate":"2026-12-31","newStartTime":"08:30","fee":19000,"createdAt":"2026-12-22"}]}

Bảng fitslot_db.reschedule_logs lưu bền vững đủ 6 bản ghi trong MySQL:
id=1 (booking 21, 19000), id=2 (booking 2, 50000), id=3 (booking 19, 50000),
id=4 (booking 8, 56000), id=5 (booking 5, 22000), id=6 (booking 7, 53000).
```

---

## 4. Bằng chứng chạy thật – mục 4.3 (Huỷ buổi và báo cáo)

Ghi các ca: MEMBER huỷ báo trước 1–2 ngày, huỷ đúng ngày tập, báo trước từ 3 ngày, GYM huỷ buổi đã đổi lịch, bên huỷ sai, huỷ buổi đã check-in, học viên vắng mặt (theo quyết định của bạn), báo cáo một tháng, báo cáo sai tham số.

```shell
# Nạp lại dữ liệu mẫu sạch từ init.sql
curl.exe -s "http://localhost:8080/api/reports/monthly?month=2026-11"
curl.exe -s "http://localhost:8080/api/reports/monthly?month=2026-12"
curl.exe -s "http://localhost:8080/api/reports/monthly?month=2026-01"
curl.exe -i "http://localhost:8080/api/reports/monthly?month=2026-00"
curl.exe -i -X POST http://localhost:8080/api/bookings/2/cancel  -H "Content-Type: application/json" -d "{\"cancelledBy\":\"MEMBER\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/3/cancel  -H "Content-Type: application/json" -d "{\"cancelledBy\":\"MEMBER\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/19/cancel -H "Content-Type: application/json" -d "{\"cancelledBy\":\"MEMBER\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/9/cancel  -H "Content-Type: application/json" -d "{\"cancelledBy\":\"GYM\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/21/reschedule -H "Content-Type: application/json" -d "{\"newDate\":\"2026-12-31\",\"newStartTime\":\"08:30\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/21/cancel -H "Content-Type: application/json" -d "{\"cancelledBy\":\"MEMBER\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/14/cancel -H "Content-Type: application/json" -d "{\"cancelledBy\":\"MEMBER\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/10/cancel -H "Content-Type: application/json" -d "{\"cancelledBy\":\"ADMIN\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/13/cancel -H "Content-Type: application/json" -d "{\"cancelledBy\":\"MEMBER\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/888/cancel -H "Content-Type: application/json" -d "{\"cancelledBy\":\"MEMBER\"}"
curl.exe -i -X POST http://localhost:8080/api/bookings/2/check-in
curl.exe -i -X POST http://localhost:8080/api/bookings/2/reschedule -H "Content-Type: application/json" -d "{\"newDate\":\"2026-12-26\",\"newStartTime\":\"10:00\"}"
```

```text
1) Báo cáo theo tháng (trên dữ liệu gốc init.sql):
   - month=2026-11 (HTTP 200):
     {"categories":[{"category":"YOGA","checkedInCount":1,"cancelledCount":0,"revenue":150000},{"category":"BOXING","checkedInCount":1,"cancelledCount":0,"revenue":220000},{"category":"FITNESS","checkedInCount":0,"cancelledCount":1,"revenue":150000}],"month":"2026-11"}
   - month=2026-12 (HTTP 200):
     {"categories":[{"category":"YOGA","checkedInCount":1,"cancelledCount":1,"revenue":230000},{"category":"BOXING","checkedInCount":0,"cancelledCount":0,"revenue":0},{"category":"FITNESS","checkedInCount":3,"cancelledCount":2,"revenue":810000}],"month":"2026-12"}
   - month=2026-01 (tháng trống, HTTP 200): đủ 3 loại YOGA, BOXING, FITNESS với các số đều bằng 0.
   - month=2026-00 (sai tham số): HTTP 400 -> {"error":"month must be a valid YYYY-MM month"}

2) Các ca huỷ buổi thành công:
   - MEMBER huỷ #2 (2026-12-24, báo trước 2 ngày, 250.000 -> phạt 30%):
     HTTP 200 | status=CANCELLED | cancelFee=75000 | refundAmount=175000 | cancelledDate=2026-12-22
   - MEMBER huỷ #3 (2026-12-22, đúng ngày, 300.000 -> phạt 50%):
     HTTP 200 | status=CANCELLED | cancelFee=150000 | refundAmount=150000 | cancelledDate=2026-12-22
   - MEMBER huỷ #19 (2026-12-29, báo trước 7 ngày, 250.000 -> phạt 0%):
     HTTP 200 | status=CANCELLED | cancelFee=0 | refundAmount=250000 | cancelledDate=2026-12-22
   - GYM huỷ #9 (giá 150.000, đã đổi lịch phí 45.000 -> hoàn cả phí đổi lịch):
     HTTP 200 | status=CANCELLED | cancelFee=0 | refundAmount=195000 | cancelledBy=GYM
   - MEMBER huỷ #21 sau khi đổi lịch (giá 185.000, phí đổi lịch 19.000 -> không hoàn phí đổi):
     HTTP 200 | status=CANCELLED | cancelFee=0 | refundAmount=185000 | rescheduleFee=19000
   - Học viên vắng mặt #14 (2026-12-19 < TODAY, giá 250.000, theo mục 3 của SPEC.md):
     HTTP 200 | status=CANCELLED | cancelFee=250000 | refundAmount=0 | cancelledBy=MEMBER
     (Sau khi huỷ #2, #19, #14 trong tháng 12, mục BOXING tăng lên cancelledCount=3 và revenue=325000 = 75000 + 0 + 250000.)

3) Các ca lỗi huỷ buổi & chặn sau khi CANCELLED:
   - cancelledBy="ADMIN":  HTTP 400 -> {"error":"cancelledBy must be MEMBER or GYM"}
   - Huỷ #13 (CHECKED_IN): HTTP 409 -> {"error":"Only BOOKED sessions can be cancelled"}
   - Huỷ #888 (không có):  HTTP 404 -> {"error":"Booking not found"}
   - Check-in #2 sau huỷ:  HTTP 409 -> {"error":"Only BOOKED sessions can be checked in"}
   - Đổi lịch #2 sau huỷ:  HTTP 409 -> {"error":"Only BOOKED sessions can be rescheduled"}
```

---

## 5. Phản biện mã agent – mục 4.4 (`sample-agent.diff`)

| STT | Đoạn mã lỗi | Hậu quả khi chạy thật (ví dụ bằng dữ liệu mẫu) | Cách sửa đúng |
|---|---|---|---|
| 1 | `BookingService.checkInBooking` (`sample-agent.diff` dòng 280–283): `Booking booking = bookingRepository.findById(bookingId).orElse(null); if (booking == null || booking.getStatus() != BookingStatus.BOOKED) { throw new ApiException(HttpStatus.CONFLICT, ...); }` | Khi gọi check-in cho buổi không tồn tại (VD: `POST /api/bookings/999/check-in` trên dữ liệu mẫu chỉ có ID `1–22`), hệ thống trả nhầm mã `409 Conflict` thay vì `404 Not Found`. | Dùng `Booking booking = findBooking(bookingId);` để ném `404 Not Found` khi không tìm thấy buổi, sau đó mới kiểm tra `booking.getStatus() != BookingStatus.BOOKED` để trả `409 Conflict`. |
| 2 | `BookingService.rescheduleBooking` (`sample-agent.diff` dòng 317–319): `bookingRepository.findByTrainerIdAndSessionDate(trainer.getId(), newDate)` | Truy vấn mọi trạng thái kể cả `CANCELLED`, khiến buổi đã huỷ vẫn giữ giờ của HLV. VD dữ liệu mẫu: HLV `6` có buổi `#6` (`2026-12-26 18:00`, `CANCELLED`); nếu đổi buổi `#7` (HLV `6`, `2026-12-28 07:00`, `BOOKED`) sang `2026-12-26 18:00` sẽ bị chặn nhầm `409 Conflict`. | Đổi sang `bookingRepository.findByTrainerIdAndSessionDateAndStatusIn(trainer.getId(), newDate, ACTIVE_STATUSES)` với `ACTIVE_STATUSES = List.of(BookingStatus.BOOKED, BookingStatus.CHECKED_IN)` (vẫn giữ lọc `!other.getId().equals(booking.getId())`). |
| 3 | `BookingService.rescheduleBooking` (`sample-agent.diff` dòng 325): `int fee = Math.round(booking.getPrice() * percent / 100 / 1000) * 1000;` | Phép chia số nguyên `int` làm cụt phần lẻ trước khi `Math.round` chạy. VD dữ liệu mẫu: đổi buổi `#8` (giá `185.000`, `BOOKED`) sang `07:00` (`10%`): `185000 * 10 / 100 / 1000 = 18` → tính ra `18.000` VND thay vì làm tròn lên `19.000` VND. | Tính làm tròn đến nghìn đồng đúng quy tắc (`>= 500` làm tròn lên): `int fee = (int) (((long) booking.getPrice() * percent + 50_000L) / 100_000L * 1000L);` (hoặc chia số thực `/ 100.0 / 1000.0` trước `Math.round`). |

---

## 6. Git, phạm vi sửa và build (mục 4.5)

Dán kết quả `git log --oneline`, `git diff --stat <commit đầu> HEAD`, `git status` và `npm run build` (trong `frontend/`). Ghi 1–2 câu nhận xét: có tệp nào bị sửa ngoài phạm vi không.

```text
=== git log --oneline (trước commit hoàn thiện submission.md) ===
94171a5 docs: add sample-agent.diff review and doc paths to submission
0a6d9d6 feat: add booking cancellation, absent-member rule, and monthly report
3e841a4 feat: add booking reschedule with fee calculation and MySQL history
05b4352 feat: fix booking ordering, add category filter and check-in
85c22e6 chore: ignore debai.txt and IDE files
bde00a2 docs: add conventions, specification, and implementation plan
8d9b0e7 chore: initial starter-kit

=== git diff --stat 8d9b0e7 HEAD ===
 .gitignore                                         |   3 +
 CONVENTIONS.md                                     |  52 +++
 PLAN.md                                            |  64 ++++
 SPEC.md                                            | 155 +++++++++
 .../com/fitslot/controller/BookingController.java  |  35 +-
 .../com/fitslot/controller/ReportController.java   |  23 ++
 .../java/com/fitslot/dto/CancelBookingRequest.java |   8 +
 .../com/fitslot/dto/MonthlyCategoryReport.java     |   9 +
 .../com/fitslot/dto/RescheduleBookingRequest.java  |  12 +
 .../main/java/com/fitslot/model/RescheduleLog.java |  61 ++++
 .../com/fitslot/repository/BookingRepository.java  |   2 +-
 .../repository/RescheduleLogRepository.java        |   9 +
 .../java/com/fitslot/service/BookingService.java   | 213 +++++++++++-
 .../com/fitslot/service/BookingServiceTest.java    | 377 +++++++++++++++++++++
 fitslot-booking/frontend/src/App.jsx               | 283 +++++++++++++++-
 fitslot-booking/frontend/src/api/bookingsApi.js    |  39 ++-
 fitslot-booking/frontend/src/styles.css            |   6 +
 submission.md                                      |  14 +-
 18 files changed, 1346 insertions(+), 19 deletions(-)

=== npm run build (fitslot-booking/frontend) ===
> fitslot-frontend@1.0.0 build
> vite build

vite v5.4.21 building for production...
transforming...
✓ 32 modules transformed.
dist/index.html                   0.43 kB │ gzip:  0.28 kB
dist/assets/index-1nmi4HlX.css    1.30 kB │ gzip:  0.59 kB
dist/assets/index-DpQUntAa.js   153.18 kB │ gzip: 48.88 kB
✓ built in 1.76s

Nhận xét phạm vi sửa: Các thay đổi đều tập trung đúng vào tài liệu chuẩn bị (CONVENTIONS.md, SPEC.md, PLAN.md), tầng Backend/test, Frontend React và submission.md; không sửa lan sang sample-agent.diff hay database/init.sql, và không commit .env, backend/build/, backend/.gradle/, frontend/node_modules/.
```
