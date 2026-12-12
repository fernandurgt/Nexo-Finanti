package com.nexofinanti.core.shared.api;

import com.nexofinanti.core.identity.ActorId;
import java.util.UUID;

public interface IdempotencyRepository {
  Claim claim(ActorId owner, String scope, String key, String fingerprint);

  void complete(ActorId owner, String scope, String key, String resourceType, UUID resourceId);

  record Claim(boolean acquired, String resourceType, UUID resourceId) {
    public static Claim newClaim() {
      return new Claim(true, null, null);
    }

    public static Claim replay(String resourceType, UUID resourceId) {
      return new Claim(false, resourceType, resourceId);
    }
  }
}
