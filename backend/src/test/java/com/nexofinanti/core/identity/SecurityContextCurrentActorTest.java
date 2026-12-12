package com.nexofinanti.core.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

class SecurityContextCurrentActorTest {
  private final SecurityContextCurrentActor currentActor = new SecurityContextCurrentActor();

  @AfterEach
  void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void usesAuthenticatedPrincipalAsActor() {
    var authentication =
        UsernamePasswordAuthenticationToken.authenticated(
            "identity-subject-123", "ignored", AuthorityUtils.createAuthorityList("ROLE_USER"));
    SecurityContextHolder.getContext().setAuthentication(authentication);

    assertThat(currentActor.requireActor()).isEqualTo(new ActorId("identity-subject-123"));
  }

  @Test
  void rejectsMissingAnonymousAndUnauthenticatedPrincipals() {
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
  }
}
