package com.nexofinanti.core;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;

@TestConfiguration(proxyBeanMethods = false)
public class TestOidcSecurityConfiguration {
  @Bean
  @Primary
  JwtDecoder testJwtDecoder() {
    return TestJwtFactory.decoder();
  }
}
