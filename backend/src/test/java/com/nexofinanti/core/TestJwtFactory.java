package com.nexofinanti.core;

import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.identity.OidcActorIdentity;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

public final class TestJwtFactory {
  public static final String ISSUER = "https://issuer.example.test";
  public static final String AUDIENCE = "nexofinanti-api";
  public static final String ALLOWED_CLIENT_ID = "test-allowed-client";
  private static final KeyPair KEY_PAIR = generateKeyPair();
  private static final JwtEncoder ENCODER = createEncoder();

  private TestJwtFactory() {}

  public static JwtDecoder decoder() {
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEY_PAIR.getPublic())
            .signatureAlgorithm(SignatureAlgorithm.RS256)
            .build();
    OAuth2TokenValidator<Jwt> audience =
        jwt ->
            jwt.getAudience().contains(AUDIENCE)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "API audience required", null));
    OAuth2TokenValidator<Jwt> identity =
        jwt ->
            jwt.getIssuer() != null && jwt.getSubject() != null && !jwt.getSubject().isBlank()
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "Issuer and subject required", null));
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(ISSUER),
            audience,
            identity,
            OidcJwtConfiguration.allowedClientValidator(ALLOWED_CLIENT_ID)));
    return decoder;
  }

  public static ActorId actor(String subject) {
    return new OidcActorIdentity().from(ISSUER, subject);
  }

  public static String authorization(String subject) {
    return authorization(subject, Map.of("client_id", ALLOWED_CLIENT_ID));
  }

  public static String authorization(String subject, Map<String, Object> clientClaims) {
    return "Bearer "
        + token(
            ISSUER,
            subject,
            List.of(AUDIENCE),
            Instant.now().minusSeconds(1),
            Instant.now().plusSeconds(300),
            null,
            clientClaims);
  }

  public static String token(
      String issuer,
      String subject,
      List<String> audiences,
      Instant notBefore,
      Instant expiresAt,
      KeyPair signingKey) {
    return token(
        issuer,
        subject,
        audiences,
        notBefore,
        expiresAt,
        signingKey,
        Map.of("client_id", ALLOWED_CLIENT_ID));
  }

  public static String token(
      String issuer,
      String subject,
      List<String> audiences,
      Instant notBefore,
      Instant expiresAt,
      KeyPair signingKey,
      Map<String, Object> clientClaims) {
    KeyPair pair = signingKey == null ? KEY_PAIR : signingKey;
    JwtClaimsSet.Builder claims =
        JwtClaimsSet.builder()
            .issuer(issuer)
            .issuedAt(
                expiresAt.isBefore(Instant.now().minusSeconds(1))
                    ? expiresAt.minusSeconds(60)
                    : Instant.now().minusSeconds(2))
            .expiresAt(expiresAt)
            .audience(audiences);
    if (subject != null) claims.subject(subject);
    if (notBefore != null) claims.notBefore(notBefore);
    claims.claim("email", "ignored@example.test").claim("preferred_username", "ignored-user");
    clientClaims.forEach(claims::claim);
    if (pair != KEY_PAIR) return signedWith(pair, claims.build());
    return ENCODER
        .encode(
            JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).keyId("phase2d-test-key").build(),
                claims.build()))
        .getTokenValue();
  }

  public static String unsignedToken(String issuer, String subject) {
    try {
      var claims =
          new com.nimbusds.jwt.JWTClaimsSet.Builder()
              .issuer(issuer)
              .subject(subject)
              .audience(AUDIENCE)
              .expirationTime(java.util.Date.from(Instant.now().plusSeconds(300)))
              .build();
      return new com.nimbusds.jwt.PlainJWT(claims).serialize();
    } catch (Exception exception) {
      throw new IllegalStateException(exception);
    }
  }

  public static String disallowedAlgorithmToken() {
    try {
      var claims =
          new com.nimbusds.jwt.JWTClaimsSet.Builder()
              .issuer(ISSUER)
              .subject("subject")
              .audience(AUDIENCE)
              .issueTime(java.util.Date.from(Instant.now().minusSeconds(1)))
              .expirationTime(java.util.Date.from(Instant.now().plusSeconds(300)))
              .build();
      var token = new com.nimbusds.jwt.SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
      token.sign(new MACSigner(new byte[32]));
      return token.serialize();
    } catch (Exception exception) {
      throw new IllegalStateException(exception);
    }
  }

  public static KeyPair otherKeyPair() {
    return generateKeyPair();
  }

  private static String signedWith(KeyPair pair, JwtClaimsSet claims) {
    try {
      RSAKey key =
          new RSAKey.Builder((RSAPublicKey) pair.getPublic())
              .privateKey((RSAPrivateKey) pair.getPrivate())
              .keyID("phase2d-test-key")
              .build();
      JwtEncoder encoder =
          new NimbusJwtEncoder(new ImmutableJWKSet<SecurityContext>(new JWKSet(key)));
      return encoder
          .encode(
              JwtEncoderParameters.from(
                  JwsHeader.with(SignatureAlgorithm.RS256).keyId("phase2d-test-key").build(),
                  claims))
          .getTokenValue();
    } catch (Exception exception) {
      throw new IllegalStateException(exception);
    }
  }

  private static JwtEncoder createEncoder() {
    try {
      RSAKey key =
          new RSAKey.Builder((RSAPublicKey) KEY_PAIR.getPublic())
              .privateKey((RSAPrivateKey) KEY_PAIR.getPrivate())
              .keyID("phase2d-test-key")
              .build();
      return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
    } catch (Exception exception) {
      throw new IllegalStateException(exception);
    }
  }

  private static KeyPair generateKeyPair() {
    try {
      KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
      generator.initialize(2048);
      return generator.generateKeyPair();
    } catch (Exception exception) {
      throw new IllegalStateException(exception);
    }
  }
}
