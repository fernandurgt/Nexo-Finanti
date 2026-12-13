package com.nexofinanti.core;

import com.nexofinanti.core.identity.OidcActorIdentity;
import java.net.URI;
import java.net.URL;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

@Configuration
public class OidcJwtConfiguration {
  @Bean
  @ConditionalOnMissingBean(JwtDecoder.class)
  JwtDecoder jwtDecoder(
      @Value("${OIDC_ISSUER_URI:}") String issuer, @Value("${OIDC_AUDIENCE:}") String audience) {
    if (issuer.isBlank() || audience.isBlank()) {
      throw new IllegalStateException("OIDC_ISSUER_URI and OIDC_AUDIENCE must be configured");
    }
    URI issuerUri;
    try {
      issuerUri = URI.create(issuer);
    } catch (IllegalArgumentException exception) {
      throw new IllegalStateException(
          "OIDC_ISSUER_URI must be a valid HTTPS issuer URI", exception);
    }
    if (!"https".equalsIgnoreCase(issuerUri.getScheme()) || issuerUri.getHost() == null) {
      throw new IllegalStateException("OIDC_ISSUER_URI must use HTTPS and include a host");
    }

    NimbusJwtDecoder decoder = (NimbusJwtDecoder) JwtDecoders.fromIssuerLocation(issuer);
    OAuth2TokenValidator<Jwt> audienceValidator =
        jwt -> {
          java.util.List<String> tokenAudience = jwt.getAudience();
          return tokenAudience != null && tokenAudience.contains(audience)
              ? OAuth2TokenValidatorResult.success()
              : OAuth2TokenValidatorResult.failure(
                  new OAuth2Error("invalid_token", "Required API audience is missing", null));
        };
    OAuth2TokenValidator<Jwt> identityValidator =
        jwt -> validateIdentity(jwt.getIssuer(), jwt.getSubject());
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(issuer), audienceValidator, identityValidator));
    return decoder;
  }

  private OAuth2TokenValidatorResult validateIdentity(URL issuer, String subject) {
    if (issuer == null || subject == null || issuer.toString().isBlank() || subject.isBlank()) {
      return OAuth2TokenValidatorResult.failure(
          new OAuth2Error("invalid_token", "Token issuer and subject are required", null));
    }
    try {
      new OidcActorIdentity().from(issuer.toExternalForm(), subject);
      return OAuth2TokenValidatorResult.success();
    } catch (RuntimeException exception) {
      return OAuth2TokenValidatorResult.failure(
          new OAuth2Error("invalid_token", "Token issuer and subject are invalid", null));
    }
  }
}
