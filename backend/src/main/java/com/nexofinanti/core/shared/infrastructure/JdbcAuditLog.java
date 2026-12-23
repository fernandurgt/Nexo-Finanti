package com.nexofinanti.core.shared.infrastructure;

import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.shared.api.AuditLog;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcAuditLog implements AuditLog {
  private final JdbcTemplate jdbc;

  public JdbcAuditLog(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void record(
      ActorId actor, String action, String resourceType, UUID resourceId, Instant occurredAt) {
    jdbc.update(
        "INSERT INTO audit_events (id, owner_id, action, resource_type, resource_id, occurred_at) VALUES (?, ?, ?, ?, ?, ?)",
        UUID.randomUUID(),
        actor.value(),
        action,
        resourceType,
        resourceId,
        Timestamp.from(occurredAt));
  }
}
