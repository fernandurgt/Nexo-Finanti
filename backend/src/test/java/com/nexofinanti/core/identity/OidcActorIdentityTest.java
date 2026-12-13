package com.nexofinanti.core.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OidcActorIdentityTest {
  private final OidcActorIdentity identity = new OidcActorIdentity();

  @Test
  void identityIsStableAndDistinctAcrossIssuerSubjectAndCase() {
    ActorId stable = identity.from("https://issuer.example.test", "Subject");
    assertThat(identity.from("https://issuer.example.test", "Subject")).isEqualTo(stable);
    assertThat(stable.value()).startsWith("oidc:").hasSize(69);
    assertThat(identity.from("https://other.example.test", "Subject")).isNotEqualTo(stable);
    assertThat(identity.from("https://issuer.example.test", "subject")).isNotEqualTo(stable);
    assertThat(identity.from("https://Issuer.example.test", "Subject")).isNotEqualTo(stable);
  }

  @Test
  void rejectsMissingBlankAndMalformedIdentityValues() {
    for (String issuer : new String[] {null, "", "  ", "/relative", "https://bad host"}) {
      assertThatThrownBy(() -> identity.from(issuer, "subject"))
          .isInstanceOf(UnauthenticatedActorException.class);
    }
    for (String subject : new String[] {null, "", "  ", "bad\nsubject"}) {
      assertThatThrownBy(() -> identity.from("https://issuer.example.test", subject))
          .isInstanceOf(UnauthenticatedActorException.class);
    }
  }

  @Test
  void emailAndUsernameClaimsDoNotParticipateInIdentityDerivation() {
    var resolver = new SecurityContextCurrentActor();
    var timestamp = java.time.Instant.now();
    var first =
        org.springframework.security.oauth2.jwt.Jwt.withTokenValue("first")
            .header("alg", "RS256")
            .issuer("https://issuer.example.test")
            .subject("same-sub")
            .issuedAt(timestamp)
            .expiresAt(timestamp.plusSeconds(60))
            .claim("email", "first@example.test")
            .claim("preferred_username", "first-name")
            .build();
    var second =
        org.springframework.security.oauth2.jwt.Jwt.withTokenValue("second")
            .header("alg", "RS256")
            .issuer("https://issuer.example.test")
            .subject("same-sub")
            .issuedAt(timestamp)
            .expiresAt(timestamp.plusSeconds(60))
            .claim("email", "changed@example.test")
            .claim("preferred_username", "changed-name")
            .build();
    org.springframework.security.core.context.SecurityContextHolder.getContext()
        .setAuthentication(
            new org.springframework.security.oauth2.server.resource.authentication
                .JwtAuthenticationToken(
                first, org.springframework.security.core.authority.AuthorityUtils.NO_AUTHORITIES));
    ActorId firstActor = resolver.requireActor();
    org.springframework.security.core.context.SecurityContextHolder.getContext()
        .setAuthentication(
            new org.springframework.security.oauth2.server.resource.authentication
                .JwtAuthenticationToken(
                second, org.springframework.security.core.authority.AuthorityUtils.NO_AUTHORITIES));

    assertThat(resolver.requireActor()).isEqualTo(firstActor);
  }
}
