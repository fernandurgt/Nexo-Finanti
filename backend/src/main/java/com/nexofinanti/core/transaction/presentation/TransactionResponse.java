package com.nexofinanti.core.transaction.presentation;

import com.nexofinanti.core.transaction.domain.FinancialTransaction;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record TransactionResponse(
    UUID id,
    UUID accountId,
    String type,
    BigDecimal amount,
    String currency,
    LocalDate occurredOn,
    String description,
    UUID categoryId,
    UUID reversalOfId,
    Instant createdAt) {
  public static TransactionResponse from(FinancialTransaction transaction) {
    return new TransactionResponse(
        transaction.id(),
        transaction.accountId(),
        transaction.type().name(),
        transaction.amount().amount(),
        transaction.amount().currency().name(),
        transaction.occurredOn(),
        transaction.description(),
        transaction.categoryId(),
        transaction.reversalOfId(),
        transaction.createdAt());
  }
}
