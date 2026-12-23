package com.nexofinanti.core.transfer.domain;

import com.nexofinanti.core.account.domain.CurrencyCode;
import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.identity.ActorId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

public record FinancialTransfer(
    UUID id,
    ActorId ownerId,
    UUID sourceAccountId,
    UUID destinationAccountId,
    Money amount,
    LocalDate occurredOn,
    String description,
    Instant createdAt,
    UUID sourceTransactionId,
    UUID destinationTransactionId) {
  public FinancialTransfer {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(ownerId, "ownerId");
    Objects.requireNonNull(sourceAccountId, "sourceAccountId");
    Objects.requireNonNull(destinationAccountId, "destinationAccountId");
    Objects.requireNonNull(amount, "amount");
    Objects.requireNonNull(occurredOn, "occurredOn");
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(sourceTransactionId, "sourceTransactionId");
    Objects.requireNonNull(destinationTransactionId, "destinationTransactionId");
    if (sourceAccountId.equals(destinationAccountId)) {
      throw new IllegalArgumentException("Transfer source and destination must differ");
    }
    if (amount.currency() != CurrencyCode.EUR || !amount.isPositive()) {
      throw new IllegalArgumentException("A transfer requires a positive EUR amount");
    }
    if (description == null || description.isBlank() || description.length() > 500) {
      throw new IllegalArgumentException("Description must contain 1 to 500 characters");
    }
    if (sourceTransactionId.equals(destinationTransactionId)) {
      throw new IllegalArgumentException("Transfer legs must have distinct transaction IDs");
    }
  }
}
