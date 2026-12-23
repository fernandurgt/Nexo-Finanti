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
      @Value("${OIDC_ISSUER_URI:}") String issuer,
      @Value("${OIDC_AUDIENCE:}") String audience,
      @Value("${OIDC_ALLOWED_CLIENT_ID:}") String allowedClientId) {
    if (issuer.isBlank() || audience.isBlank() || allowedClientId.isBlank()) {
      throw new IllegalStateException(
          "OIDC_ISSUER_URI, OIDC_AUDIENCE, and OIDC_ALLOWED_CLIENT_ID must be configured");
    }
    if (audience.equals(allowedClientId)) {
      throw new IllegalStateException("OIDC_AUDIENCE must differ from OIDC_ALLOWED_CLIENT_ID");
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
            JwtValidators.createDefaultWithIssuer(issuer),
            audienceValidator,
            identityValidator,
            allowedClientValidator(allowedClientId)));
    return decoder;
  }

  static OAuth2TokenValidator<Jwt> allowedClientValidator(String allowedClientId) {
    if (allowedClientId == null || allowedClientId.isBlank()) {
      throw new IllegalStateException("OIDC_ALLOWED_CLIENT_ID must be configured");
    }
    return jwt -> {
      Object rawClientId = jwt.getClaims().get("client_id");
      Object rawAuthorizedParty = jwt.getClaims().get("azp");
      if ((rawClientId != null && !(rawClientId instanceof String))
          || (rawAuthorizedParty != null && !(rawAuthorizedParty instanceof String))) {
        return invalidClient();
      }
      String clientId = (String) rawClientId;
      String authorizedParty = (String) rawAuthorizedParty;
      if ((clientId != null && clientId.isBlank())
          || (authorizedParty != null && authorizedParty.isBlank())
          || (clientId == null && authorizedParty == null)
          || (clientId != null && !allowedClientId.equals(clientId))
          || (authorizedParty != null && !allowedClientId.equals(authorizedParty))) {
        return invalidClient();
      }
      return OAuth2TokenValidatorResult.success();
    };
  }

  private static OAuth2TokenValidatorResult invalidClient() {
    return OAuth2TokenValidatorResult.failure(
        new OAuth2Error("invalid_token", "Token client is missing or not allowed", null));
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
