package com.nexofinanti.core.transaction.domain;

import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.identity.ActorId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

public record FinancialTransaction(
    UUID id,
    ActorId ownerId,
    UUID accountId,
    TransactionType type,
    Money amount,
    LocalDate occurredOn,
    String description,
    UUID categoryId,
    UUID reversalOfId,
    String correctionReason,
    UUID transferId,
    Instant createdAt) {

  public FinancialTransaction {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(ownerId, "ownerId");
    Objects.requireNonNull(accountId, "accountId");
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(amount, "amount");
    Objects.requireNonNull(occurredOn, "occurredOn");
    Objects.requireNonNull(createdAt, "createdAt");
    if (!amount.isPositive()) {
      throw new IllegalArgumentException("Posted transaction amount must be positive");
    }
    if (description == null || description.isBlank() || description.length() > 500) {
      throw new IllegalArgumentException("Description must contain 1 to 500 characters");
    }
    if (type == TransactionType.REVERSAL) {
      if (reversalOfId == null) {
        throw new IllegalArgumentException("A reversal must reference its original transaction");
      }
      if (correctionReason == null
          || correctionReason.isBlank()
          || correctionReason.length() > 500) {
        throw new IllegalArgumentException("A reversal requires a reason of 1 to 500 characters");
      }
    } else if (reversalOfId != null || correctionReason != null) {
      throw new IllegalArgumentException("Only reversals may reference a corrected transaction");
    }
    if ((type == TransactionType.TRANSFER_IN || type == TransactionType.TRANSFER_OUT)
        != (transferId != null)) {
      throw new IllegalArgumentException("Transfer legs must reference a transfer aggregate");
    }
    if ((type == TransactionType.TRANSFER_IN || type == TransactionType.TRANSFER_OUT)
        && categoryId != null) {
      throw new IllegalArgumentException("Transfer legs cannot have a category");
    }
  }
}
