package com.nexofinanti.core;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OidcJwtConfigurationTest {
  private final OidcJwtConfiguration configuration = new OidcJwtConfiguration();

  @Test
  void missingIssuerOrAudienceFailsClosed() {
    assertThatThrownBy(
            () ->
                configuration.jwtDecoder(
                    "", TestJwtFactory.AUDIENCE, TestJwtFactory.ALLOWED_CLIENT_ID))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("must be configured");
    assertThatThrownBy(
            () ->
                configuration.jwtDecoder(
                    TestJwtFactory.ISSUER, " ", TestJwtFactory.ALLOWED_CLIENT_ID))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("must be configured");
    assertThatThrownBy(
            () -> configuration.jwtDecoder(TestJwtFactory.ISSUER, TestJwtFactory.AUDIENCE, " "))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("OIDC_ALLOWED_CLIENT_ID");
  }

  @Test
  void productionIssuerRequiresHttpsBeforeAnyNetworkDiscovery() {
    assertThatThrownBy(
            () ->
                configuration.jwtDecoder(
                    "http://issuer.example.test", "api", TestJwtFactory.ALLOWED_CLIENT_ID))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("HTTPS");
  }

  @Test
  void apiAudienceMustDifferFromAllowedClientBeforeIssuerDiscovery() {
    assertThatThrownBy(
            () ->
                configuration.jwtDecoder(
                    TestJwtFactory.ISSUER, TestJwtFactory.AUDIENCE, TestJwtFactory.AUDIENCE))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("OIDC_AUDIENCE must differ from OIDC_ALLOWED_CLIENT_ID");
  }
}
