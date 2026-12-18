# PHIẾU NỘP BÀI – HACKATHON 01

- **Mã đề:** 03
- **Họ và tên:** Đỗ Minh Tuyến
- **Lớp:** HN-KS24-CNTT1
- **Link repository GitHub:**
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
(Lệnh hoặc thao tác đã chạy)
```

```text
(Kết quả)
```

---

## 3. Bằng chứng chạy thật – mục 4.2 (Đổi lịch và lịch sử)

Ghi các ca: đổi sang từng khung giờ (có ca làm tròn phí), trùng giờ HLV, buổi nối tiếp đúng giờ kết thúc, đổi lần 3, ngày hoặc giờ mới sai, buổi hôm nay, xem lịch sử.

```shell
(Lệnh hoặc thao tác đã chạy)
```

```text
(Kết quả)
```

---

## 4. Bằng chứng chạy thật – mục 4.3 (Huỷ buổi và báo cáo)

Ghi các ca: MEMBER huỷ báo trước 1–2 ngày, huỷ đúng ngày tập, báo trước từ 3 ngày, GYM huỷ buổi đã đổi lịch, bên huỷ sai, huỷ buổi đã check-in, học viên vắng mặt (theo quyết định của bạn), báo cáo một tháng, báo cáo sai tham số.

```shell
(Lệnh hoặc thao tác đã chạy)
```

```text
(Kết quả)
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
(Dán kết quả tại đây)
```
