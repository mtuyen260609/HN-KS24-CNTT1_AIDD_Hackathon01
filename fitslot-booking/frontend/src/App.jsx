import { useEffect, useState } from "react";
import {
  cancelBooking,
  checkInBooking,
  createBooking,
  fetchBookingDetail,
  fetchBookings,
  fetchHealth,
  fetchMonthlyReport,
  fetchTrainers,
  rescheduleBooking,
} from "./api/bookingsApi";

const INITIAL_FORM = {
  trainerId: "1",
  memberName: "",
  sessionDate: "2026-12-24",
  startTime: "09:00",
};

const STATUS_LABELS = {
  BOOKED: "Đã đặt",
  CHECKED_IN: "Đã đến tập",
  CANCELLED: "Đã huỷ",
};

const CATEGORY_LABELS = {
  YOGA: "Yoga",
  BOXING: "Boxing",
  FITNESS: "Thể hình",
};

const CANCELLED_BY_LABELS = {
  MEMBER: "Học viên huỷ",
  GYM: "Phòng tập huỷ",
};

const money = (value) => `${Number(value || 0).toLocaleString("vi-VN")} VND`;

export default function App() {
  const [today, setToday] = useState("...");
  const [trainers, setTrainers] = useState([]);
  const [bookings, setBookings] = useState([]);
  const [form, setForm] = useState(INITIAL_FORM);
  const [filters, setFilters] = useState({ status: "", category: "" });
  const [banner, setBanner] = useState(null);
  const [rescheduleTarget, setRescheduleTarget] = useState(null);
  const [rescheduleForm, setRescheduleForm] = useState({ newDate: "", newStartTime: "" });
  const [cancelTarget, setCancelTarget] = useState(null);
  const [cancelBy, setCancelBy] = useState("MEMBER");
  const [reportMonth, setReportMonth] = useState("2026-12");
  const [report, setReport] = useState(null);
  const [detailData, setDetailData] = useState(null);

  async function refreshList(nextFilters = filters) {
    try {
      const [healthData, bookingsData] = await Promise.all([fetchHealth(), fetchBookings(nextFilters)]);
      setToday(healthData.today);
      setBookings(bookingsData.bookings);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function refreshReport(targetMonth = reportMonth) {
    if (!targetMonth) return;
    try {
      const data = await fetchMonthlyReport(targetMonth);
      setReport(data);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  useEffect(() => {
    refreshList();
    refreshReport("2026-12");
    fetchTrainers()
      .then((data) => setTrainers(data.trainers))
      .catch((err) => setBanner({ type: "err", text: err.message }));
  }, []);

  async function handleCreate(event) {
    event.preventDefault();
    try {
      const data = await createBooking({ ...form, trainerId: Number(form.trainerId) });
      setBanner({ type: "ok", text: `Đã đặt buổi #${data.booking.id}` });
      setForm(INITIAL_FORM);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function changeFilter(field, value) {
    const next = { ...filters, [field]: value };
    setFilters(next);
    refreshList(next);
  }

  async function handleCheckIn(bookingId) {
    try {
      const data = await checkInBooking(bookingId);
      setBanner({ type: "ok", text: `Đã check-in buổi #${bookingId}` });
      if (detailData && detailData.booking?.id === bookingId) {
        setDetailData((prev) => (prev ? { ...prev, booking: data.booking } : prev));
      }
      await Promise.all([refreshList(), refreshReport()]);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function openReschedule(booking) {
    setRescheduleTarget(booking);
    setRescheduleForm({
      newDate: booking.sessionDate,
      newStartTime: booking.startTime,
    });
  }

  async function handleReschedule(event) {
    event.preventDefault();
    if (!rescheduleTarget) return;
    try {
      const data = await rescheduleBooking(rescheduleTarget.id, rescheduleForm);
      setBanner({ type: "ok", text: `Đã đổi lịch buổi #${data.booking.id} (phí ${money(data.fee)})` });
      setRescheduleTarget(null);
      setDetailData({ booking: data.booking, history: data.history });
      await Promise.all([refreshList(), refreshReport()]);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function openCancel(booking) {
    setCancelTarget(booking);
    setCancelBy("MEMBER");
  }

  async function handleCancel(event) {
    event.preventDefault();
    if (!cancelTarget) return;
    try {
      const data = await cancelBooking(cancelTarget.id, cancelBy);
      setBanner({
        type: "ok",
        text: `Đã huỷ buổi #${data.booking.id} (phí huỷ ${money(data.booking.cancelFee)}, hoàn ${money(data.booking.refundAmount)})`,
      });
      setCancelTarget(null);
      if (rescheduleTarget?.id === data.booking.id) {
        setRescheduleTarget(null);
      }
      if (detailData?.booking?.id === data.booking.id) {
        setDetailData((prev) => (prev ? { ...prev, booking: data.booking } : prev));
      }
      await Promise.all([refreshList(), refreshReport()]);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleViewHistory(bookingId) {
    try {
      const data = await fetchBookingDetail(bookingId);
      setDetailData({ booking: data.booking, history: data.history });
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  const isPastCancelTarget = Boolean(cancelTarget && today !== "..." && cancelTarget.sessionDate < today);

  return (
    <div>
      <h1>FitSlot</h1>
      <div className="meta">Quản lý đặt buổi tập với huấn luyện viên · Ngày hệ thống: {today}</div>

      {banner && <div className={`banner ${banner.type}`}>{banner.text}</div>}

      <div className="card">
        <h3>Đặt buổi tập</h3>
        <form className="form-grid" onSubmit={handleCreate}>
          <select value={form.trainerId} onChange={(e) => setForm({ ...form, trainerId: e.target.value })}>
            {trainers.map((trainer) => (
              <option key={trainer.id} value={trainer.id}>
                {trainer.name} - {CATEGORY_LABELS[trainer.category]} ({money(trainer.sessionPrice)}, {trainer.sessionMinutes} phút)
              </option>
            ))}
          </select>
          <input
            placeholder="Tên học viên"
            value={form.memberName}
            onChange={(e) => setForm({ ...form, memberName: e.target.value })}
          />
          <span />
          <label>
            Ngày tập <input type="date" value={form.sessionDate} onChange={(e) => setForm({ ...form, sessionDate: e.target.value })} />
          </label>
          <label>
            Giờ bắt đầu <input type="time" step="1800" value={form.startTime} onChange={(e) => setForm({ ...form, startTime: e.target.value })} />
          </label>
          <button type="submit">Đặt buổi</button>
        </form>
      </div>

      {cancelTarget && (
        <div className="card">
          <h3>Huỷ buổi #{cancelTarget.id} · {cancelTarget.memberName}</h3>
          <div className="meta">
            HLV: {cancelTarget.trainer?.name} · Lịch: {cancelTarget.sessionDate} {cancelTarget.startTime} - {cancelTarget.endTime} · Giá buổi: {money(cancelTarget.price)}
            {isPastCancelTarget ? " · Buổi đã qua ngày tập (vắng mặt)" : ""}
          </div>
          <form className="inline-form" onSubmit={handleCancel}>
            <label>
              Bên huỷ{" "}
              <select value={cancelBy} onChange={(e) => setCancelBy(e.target.value)}>
                <option value="MEMBER">
                  {isPastCancelTarget ? "Học viên vắng mặt (phạt 100%)" : "Học viên huỷ"}
                </option>
                <option value="GYM">Phòng tập huỷ</option>
              </select>
            </label>
            <button type="submit" className="danger">Xác nhận huỷ</button>
            <button type="button" className="secondary" onClick={() => setCancelTarget(null)}>
              Đóng
            </button>
          </form>
        </div>
      )}

      {rescheduleTarget && (
        <div className="card">
          <h3>Đổi lịch buổi #{rescheduleTarget.id} · {rescheduleTarget.memberName}</h3>
          <div className="meta">
            HLV: {rescheduleTarget.trainer?.name} · Lịch hiện tại: {rescheduleTarget.sessionDate} {rescheduleTarget.startTime} - {rescheduleTarget.endTime}
          </div>
          <form className="inline-form" onSubmit={handleReschedule}>
            <label>
              Ngày mới{" "}
              <input
                type="date"
                value={rescheduleForm.newDate}
                onChange={(e) => setRescheduleForm({ ...rescheduleForm, newDate: e.target.value })}
              />
            </label>
            <label>
              Giờ mới{" "}
              <input
                type="time"
                step="1800"
                value={rescheduleForm.newStartTime}
                onChange={(e) => setRescheduleForm({ ...rescheduleForm, newStartTime: e.target.value })}
              />
            </label>
            <button type="submit">Xác nhận đổi lịch</button>
            <button type="button" className="secondary" onClick={() => setRescheduleTarget(null)}>
              Huỷ
            </button>
          </form>
        </div>
      )}

      {detailData && (
        <div className="card">
          <div className="detail-header">
            <h3>Lịch sử đổi lịch · Buổi #{detailData.booking.id}</h3>
            <button type="button" className="secondary" onClick={() => setDetailData(null)}>
              Đóng
            </button>
          </div>
          <div className="meta">
            Học viên: {detailData.booking.memberName} · HLV: {detailData.booking.trainer?.name} · Lịch hiện tại:{" "}
            {detailData.booking.sessionDate} {detailData.booking.startTime} - {detailData.booking.endTime} · Số lần đổi:{" "}
            {detailData.booking.rescheduleCount} · Tổng phí đổi lịch: {money(detailData.booking.rescheduleFee)}
          </div>
          {detailData.history.length === 0 ? (
            <div className="meta">Chưa có lịch sử đổi lịch.</div>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Lần</th><th>Lịch cũ</th><th>Lịch mới</th><th>Phí đổi lịch</th><th>Ngày thực hiện</th>
                </tr>
              </thead>
              <tbody>
                {detailData.history.map((log, index) => (
                  <tr key={log.id}>
                    <td>{index + 1}</td>
                    <td>{log.oldDate} {log.oldStartTime}</td>
                    <td>{log.newDate} {log.newStartTime}</td>
                    <td>{money(log.fee)}</td>
                    <td>{log.createdAt}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      )}

      <div className="card">
        <div className="filter-row">
          <select value={filters.status} onChange={(e) => changeFilter("status", e.target.value)}>
            <option value="">Tất cả trạng thái</option>
            {Object.entries(STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>{label}</option>
            ))}
          </select>
          <select value={filters.category} onChange={(e) => changeFilter("category", e.target.value)}>
            <option value="">Tất cả loại lớp</option>
            {Object.entries(CATEGORY_LABELS).map(([value, label]) => (
              <option key={value} value={value}>{label}</option>
            ))}
          </select>
        </div>
        <table>
          <thead>
            <tr>
              <th>ID</th><th>Huấn luyện viên</th><th>Loại</th><th>Học viên</th><th>Ngày</th><th>Giờ</th><th>Giá buổi</th><th>Trạng thái</th><th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {bookings.map((booking) => (
              <tr key={booking.id}>
                <td>{booking.id}</td>
                <td>{booking.trainer?.name}</td>
                <td>{CATEGORY_LABELS[booking.trainer?.category]}</td>
                <td>{booking.memberName}</td>
                <td>{booking.sessionDate}</td>
                <td>{booking.startTime} - {booking.endTime}</td>
                <td>{money(booking.price)}</td>
                <td>
                  <div>{STATUS_LABELS[booking.status] || booking.status}</div>
                  {booking.rescheduleCount > 0 && (
                    <div className="sub-meta">
                      Đổi lịch: {booking.rescheduleCount} lần ({money(booking.rescheduleFee)})
                    </div>
                  )}
                  {booking.status === "CANCELLED" && (
                    <div className="sub-meta">
                      {CANCELLED_BY_LABELS[booking.cancelledBy] || booking.cancelledBy} · Phí huỷ: {money(booking.cancelFee)} · Hoàn: {money(booking.refundAmount)}
                      {booking.cancelledDate ? ` · Ngày huỷ: ${booking.cancelledDate}` : ""}
                    </div>
                  )}
                </td>
                <td>
                  <div className="actions-cell">
                    {booking.status === "BOOKED" && (
                      <>
                        <button type="button" onClick={() => handleCheckIn(booking.id)}>
                          Check-in
                        </button>
                        <button type="button" className="secondary" onClick={() => openReschedule(booking)}>
                          Đổi lịch
                        </button>
                        <button type="button" className="danger" onClick={() => openCancel(booking)}>
                          Huỷ buổi
                        </button>
                      </>
                    )}
                    <button type="button" className="secondary" onClick={() => handleViewHistory(booking.id)}>
                      Lịch sử
                    </button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="card">
        <div className="detail-header">
          <h3>Báo cáo theo tháng</h3>
          <label>
            Tháng{" "}
            <input
              type="month"
              value={reportMonth}
              onChange={(e) => {
                const nextMonth = e.target.value;
                setReportMonth(nextMonth);
                refreshReport(nextMonth);
              }}
            />
          </label>
        </div>
        <table>
          <thead>
            <tr>
              <th>Loại lớp</th><th>Số buổi đã tập</th><th>Số buổi huỷ</th><th>Doanh thu</th>
            </tr>
          </thead>
          <tbody>
            {(report?.categories || []).map((item) => (
              <tr key={item.category}>
                <td>{CATEGORY_LABELS[item.category] || item.category}</td>
                <td>{item.checkedInCount}</td>
                <td>{item.cancelledCount}</td>
                <td>{money(item.revenue)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
}
