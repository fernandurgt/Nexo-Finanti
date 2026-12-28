package com.nexofinanti.core.identity;

import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Derives stable internal ownership identifiers from a validated OIDC issuer and subject. */
public final class OidcActorIdentity {
  public ActorId from(String issuer, String subject) {
    if (issuer == null || issuer.isBlank() || subject == null || subject.isBlank()) {
      throw new UnauthenticatedActorException();
    }
    URI issuerUri;
    try {
      issuerUri = URI.create(issuer);
    } catch (IllegalArgumentException exception) {
      throw new UnauthenticatedActorException();
    }
    if (!"https".equalsIgnoreCase(issuerUri.getScheme())
        || issuerUri.getHost() == null
        || subject.codePoints().anyMatch(Character::isISOControl)) {
      throw new UnauthenticatedActorException();
    }

    byte[] issuerBytes = issuer.getBytes(StandardCharsets.UTF_8);
    byte[] subjectBytes = subject.getBytes(StandardCharsets.UTF_8);
    ByteBuffer encoded =
        ByteBuffer.allocate(
            Integer.BYTES + issuerBytes.length + Integer.BYTES + subjectBytes.length);
    encoded
        .putInt(issuerBytes.length)
        .put(issuerBytes)
        .putInt(subjectBytes.length)
        .put(subjectBytes);
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256").digest(encoded.array());
      return new ActorId("oidc:" + HexFormat.of().formatHex(digest));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is required by the Java runtime", exception);
    }
  }
}
