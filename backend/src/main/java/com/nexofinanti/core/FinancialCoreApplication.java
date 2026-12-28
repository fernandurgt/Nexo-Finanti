package com.nexofinanti.core;

import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.context.annotation.Bean;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class FinancialCoreApplication {
  @Bean
  Clock systemClock() {
    return Clock.systemUTC();
  }

  public static void main(String[] args) {
    SpringApplication.run(FinancialCoreApplication.class, args);
  }
}
