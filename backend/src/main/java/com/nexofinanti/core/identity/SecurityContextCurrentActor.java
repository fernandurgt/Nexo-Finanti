package com.nexofinanti.core.identity;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public final class SecurityContextCurrentActor implements CurrentActor {
  @Override
  public ActorId requireActor() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null
        || !authentication.isAuthenticated()
        || authentication instanceof AnonymousAuthenticationToken
        || !(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
      throw new UnauthenticatedActorException();
    }
    var token = jwtAuthentication.getToken();
    if (token == null) {
      throw new UnauthenticatedActorException();
    }
    var issuer = token.getIssuer();
    if (issuer == null) {
      throw new UnauthenticatedActorException();
    }
    return new OidcActorIdentity().from(issuer.toExternalForm(), token.getSubject());
  }
}
