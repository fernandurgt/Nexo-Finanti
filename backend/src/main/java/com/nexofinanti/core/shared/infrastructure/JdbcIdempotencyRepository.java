package com.nexofinanti.core.shared.infrastructure;

import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.shared.api.ConflictException;
import com.nexofinanti.core.shared.api.IdempotencyConflictException;
import com.nexofinanti.core.shared.api.IdempotencyRepository;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcIdempotencyRepository implements IdempotencyRepository {
  private final JdbcTemplate jdbc;
  private final Clock clock;

  public JdbcIdempotencyRepository(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Override
  public Claim claim(ActorId owner, String scope, String key, String fingerprint) {
    int inserted =
        jdbc.update(
            """
                INSERT INTO idempotency_records (id, owner_id, operation_scope, idempotency_key, request_fingerprint, created_at)
                VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (owner_id, operation_scope, idempotency_key) DO NOTHING
                """,
            UUID.randomUUID(),
            owner.value(),
            scope,
            key,
            fingerprint,
            Timestamp.from(clock.instant()));
    if (inserted == 1) return Claim.newClaim();
    Existing existing =
        jdbc.queryForObject(
            """
                SELECT request_fingerprint, response_type, response_id FROM idempotency_records
                WHERE owner_id = ? AND operation_scope = ? AND idempotency_key = ?
                """,
            (rs, row) ->
                new Existing(rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class)),
            owner.value(),
            scope,
            key);
    if (existing == null || !existing.fingerprint().equals(fingerprint))
      throw new IdempotencyConflictException();
    if (existing.type() == null || existing.id() == null) throw new ConflictException();
    return Claim.replay(existing.type(), existing.id());
  }

  @Override
  public void complete(
      ActorId owner, String scope, String key, String resourceType, UUID resourceId) {
    int updated =
        jdbc.update(
            """
                UPDATE idempotency_records SET response_type = ?, response_id = ?
                WHERE owner_id = ? AND operation_scope = ? AND idempotency_key = ? AND response_id IS NULL
                """,
            resourceType,
            resourceId,
            owner.value(),
            scope,
            key);
    if (updated != 1) throw new ConflictException();
  }

  private record Existing(String fingerprint, String type, UUID id) {}
}
