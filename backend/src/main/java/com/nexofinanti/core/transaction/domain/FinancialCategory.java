package com.nexofinanti.core.transaction.domain;

import com.nexofinanti.core.identity.ActorId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record FinancialCategory(
    UUID id, ActorId ownerId, String name, TransactionType type, Instant createdAt) {
  public FinancialCategory {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(ownerId, "ownerId");
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(createdAt, "createdAt");
    if (type == TransactionType.REVERSAL)
      throw new IllegalArgumentException("A reversal is not a category type");
    if (name == null || name.isBlank() || name.length() > 100)
      throw new IllegalArgumentException("Category name must contain 1 to 100 characters");
  }
}
