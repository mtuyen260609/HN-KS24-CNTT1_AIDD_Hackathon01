package com.fitslot;

import org.springframework.jdbc.core.JdbcTemplate;

/** Loads the exact 6 trainers and 22 sample bookings from database/init.sql into an H2 MySQL-mode database. */
public final class SampleDataSeeder {
  private SampleDataSeeder() {}

  public static void resetAndSeed(JdbcTemplate jdbcTemplate) {
    jdbcTemplate.execute("DELETE FROM reschedule_logs");
    jdbcTemplate.execute("DELETE FROM bookings");
    jdbcTemplate.execute("DELETE FROM trainers");

    jdbcTemplate.execute("""
        INSERT INTO trainers (id, name, category, session_price, session_minutes) VALUES
          (1, 'Nguyen Thu Ha', 'YOGA', 185000, 60),
          (2, 'Le Minh Chau', 'YOGA', 150000, 90),
          (3, 'Pham Quoc Dung', 'BOXING', 250000, 60),
          (4, 'Vo Thanh Tung', 'BOXING', 220000, 90),
          (5, 'Hoang Gia Bao', 'FITNESS', 300000, 60),
          (6, 'Dang Mai Linh', 'FITNESS', 175000, 60)
        """);

    jdbcTemplate.execute("""
        INSERT INTO bookings (id, trainer_id, member_name, session_date, start_time, price, status, reschedule_count, reschedule_fee, cancel_fee, refund_amount, cancelled_by, cancelled_date) VALUES
          ( 1, 1, 'Nguyen Minh Anh', '2026-12-22', '07:00:00', 185000, 'BOOKED', 0, 0, 0, 0, NULL, NULL),
          ( 2, 3, 'Tran Quoc Bao', '2026-12-24', '18:00:00', 250000, 'BOOKED', 0, 0, 0, 0, NULL, NULL),
          ( 3, 5, 'Le Thu Hang', '2026-12-22', '18:00:00', 300000, 'BOOKED', 0, 0, 0, 0, NULL, NULL),
          ( 4, 4, 'Pham Gia Huy', '2026-12-23', '09:00:00', 220000, 'BOOKED', 0, 0, 0, 0, NULL, NULL),
          ( 5, 4, 'Do Hai Nam', '2026-12-26', '17:00:00', 220000, 'BOOKED', 0, 0, 0, 0, NULL, NULL),
          ( 6, 6, 'Vo Lan Chi', '2026-12-26', '18:00:00', 175000, 'CANCELLED', 0, 0, 0, 175000, 'MEMBER', '2026-12-20'),
          ( 7, 6, 'Hoang Duc Anh', '2026-12-28', '07:00:00', 175000, 'BOOKED', 0, 0, 0, 0, NULL, NULL),
          ( 8, 1, 'Bui Thanh Mai', '2026-12-25', '19:00:00', 185000, 'BOOKED', 0, 0, 0, 0, NULL, NULL),
          ( 9, 2, 'Dang Quang Vinh', '2026-12-27', '08:00:00', 150000, 'BOOKED', 2, 45000, 0, 0, NULL, NULL),
          (10, 3, 'Ngo Bao Chau', '2026-12-24', '06:30:00', 250000, 'BOOKED', 0, 0, 0, 0, NULL, NULL),
          (11, 5, 'Ly Hoang Yen', '2026-12-21', '17:00:00', 300000, 'CHECKED_IN', 0, 0, 0, 0, NULL, NULL),
          (12, 2, 'Trinh Van Long', '2026-12-23', '06:00:00', 150000, 'CANCELLED', 0, 0, 45000, 105000, 'MEMBER', '2026-12-21'),
          (13, 1, 'Mai Phuong Thao', '2026-12-15', '07:00:00', 185000, 'CHECKED_IN', 0, 0, 0, 0, NULL, NULL),
          (14, 3, 'Cao Minh Tri', '2026-12-19', '19:00:00', 250000, 'BOOKED', 0, 0, 0, 0, NULL, NULL),
          (15, 6, 'Phan Ngoc Han', '2026-12-18', '12:00:00', 175000, 'CHECKED_IN', 1, 35000, 0, 0, NULL, NULL),
          (16, 4, 'Duong Thu Trang', '2026-11-28', '09:00:00', 220000, 'CHECKED_IN', 0, 0, 0, 0, NULL, NULL),
          (17, 5, 'Kieu Anh Tuan', '2026-11-20', '18:00:00', 300000, 'CANCELLED', 0, 0, 150000, 150000, 'MEMBER', '2026-11-20'),
          (18, 2, 'Ha Thi Lan', '2026-11-12', '08:00:00', 150000, 'CHECKED_IN', 0, 0, 0, 0, NULL, NULL),
          (19, 3, 'Lam Quoc Viet', '2026-12-29', '20:00:00', 250000, 'BOOKED', 0, 0, 0, 0, NULL, NULL),
          (20, 6, 'To Gia Bao', '2026-12-10', '06:30:00', 175000, 'CANCELLED', 0, 0, 0, 175000, 'GYM', '2026-12-09'),
          (21, 1, 'Chu Thanh Tam', '2026-12-30', '12:00:00', 185000, 'BOOKED', 0, 0, 0, 0, NULL, NULL),
          (22, 5, 'Kha Minh Duc', '2026-12-05', '19:30:00', 300000, 'CHECKED_IN', 0, 0, 0, 0, NULL, NULL)
        """);

    jdbcTemplate.execute("ALTER TABLE trainers ALTER COLUMN id RESTART WITH 7");
    jdbcTemplate.execute("ALTER TABLE bookings ALTER COLUMN id RESTART WITH 23");
    jdbcTemplate.execute("ALTER TABLE reschedule_logs ALTER COLUMN id RESTART WITH 1");
  }
}
