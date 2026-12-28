package com.nexofinanti.core.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class SecurityContextCurrentActorTest {
  private static final String ISSUER = "https://identity.example.test";
  private final SecurityContextCurrentActor currentActor = new SecurityContextCurrentActor();

  @AfterEach
  void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void derivesActorFromJwtIssuerAndSubjectRatherThanAuthenticationName() {
    var token =
        Jwt.withTokenValue("synthetic-test-token")
            .header("alg", "RS256")
            .issuer(ISSUER)
            .subject("identity-subject-123")
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(60))
            .claim("email", "first@example.test")
            .build();
    SecurityContextHolder.getContext()
        .setAuthentication(
            new JwtAuthenticationToken(
                token, AuthorityUtils.NO_AUTHORITIES, "untrusted-authentication-name"));

    assertThat(currentActor.requireActor())
        .isEqualTo(new OidcActorIdentity().from(ISSUER, "identity-subject-123"));
  }

  @Test
  void rejectsMissingAnonymousUnauthenticatedAndNonJwtPrincipals() {
    assertThatThrownBy(currentActor::requireActor)
        .isInstanceOf(UnauthenticatedActorException.class);
    var anonymous =
        new AnonymousAuthenticationToken(
            "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
    SecurityContextHolder.getContext().setAuthentication(anonymous);
    assertThatThrownBy(currentActor::requireActor)
        .isInstanceOf(UnauthenticatedActorException.class);
    SecurityContextHolder.getContext()
        .setAuthentication(UsernamePasswordAuthenticationToken.unauthenticated("user", "password"));
    assertThatThrownBy(currentActor::requireActor)
        .isInstanceOf(UnauthenticatedActorException.class);
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                "untrusted-name", "ignored", AuthorityUtils.NO_AUTHORITIES));
    assertThatThrownBy(currentActor::requireActor)
        .isInstanceOf(UnauthenticatedActorException.class);
  }
}
