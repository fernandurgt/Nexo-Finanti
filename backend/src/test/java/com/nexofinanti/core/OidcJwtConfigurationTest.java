package com.nexofinanti.core;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OidcJwtConfigurationTest {
  private final OidcJwtConfiguration configuration = new OidcJwtConfiguration();

  @Test
  void missingIssuerOrAudienceFailsClosed() {
    assertThatThrownBy(() -> configuration.jwtDecoder("", TestJwtFactory.AUDIENCE))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("must be configured");
    assertThatThrownBy(() -> configuration.jwtDecoder(TestJwtFactory.ISSUER, " "))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("must be configured");
  }

  @Test
  void productionIssuerRequiresHttpsBeforeAnyNetworkDiscovery() {
    assertThatThrownBy(() -> configuration.jwtDecoder("http://issuer.example.test", "api"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("HTTPS");
  }
}
