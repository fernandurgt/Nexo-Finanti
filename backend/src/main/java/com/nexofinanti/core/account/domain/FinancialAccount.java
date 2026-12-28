package com.nexofinanti.core.account.domain;

import com.nexofinanti.core.identity.ActorId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

public record FinancialAccount(
    UUID id, ActorId ownerId, String name, String type, Money openingBalance, Instant createdAt) {
  private static final Pattern TYPE_CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,31}");

  public FinancialAccount {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(ownerId, "ownerId");
    Objects.requireNonNull(openingBalance, "openingBalance");
    Objects.requireNonNull(createdAt, "createdAt");
    if (name == null || name.isBlank() || name.length() > 120) {
      throw new IllegalArgumentException("Account name must contain 1 to 120 characters");
    }
    if (type == null || !TYPE_CODE.matcher(type).matches()) {
      throw new IllegalArgumentException("Account type must be a valid uppercase code");
    }
  }
}
