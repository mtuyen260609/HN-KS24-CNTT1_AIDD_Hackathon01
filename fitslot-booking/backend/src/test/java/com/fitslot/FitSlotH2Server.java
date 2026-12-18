package com.fitslot;

import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/** Local test-only launcher using H2 (MySQL mode) seeded with the 22 sample bookings. */
public class FitSlotH2Server {
  public static void main(String[] args) {
    System.setProperty("spring.profiles.active", "h2");
    ConfigurableApplicationContext ctx = SpringApplication.run(FitSlotApplication.class, args);
    SampleDataSeeder.resetAndSeed(ctx.getBean(JdbcTemplate.class));
    System.out.println("FitSlot H2 server seeded and ready on http://localhost:8080");
  }
}
