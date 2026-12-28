package com.nexofinanti.core.shared.api;

import com.nexofinanti.core.identity.ActorId;
import java.time.Instant;
import java.util.UUID;

public interface AuditLog {
  void record(
      ActorId actor, String action, String resourceType, UUID resourceId, Instant occurredAt);
}
