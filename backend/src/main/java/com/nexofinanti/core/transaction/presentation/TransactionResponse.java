package com.nexofinanti.core.transaction.presentation;

import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.transaction.domain.FinancialTransaction;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record TransactionResponse(
    UUID id,
    UUID accountId,
    String type,
    String amount,
    String currency,
    LocalDate occurredOn,
    String description,
    UUID categoryId,
    UUID reversalOfId,
    String correctionReason,
    UUID transferId,
    Instant createdAt) {
  public static TransactionResponse from(FinancialTransaction transaction) {
    return new TransactionResponse(
        transaction.id(),
        transaction.accountId(),
        transaction.type().name(),
        Money.canonicalString(transaction.amount().amount()),
        transaction.amount().currency().name(),
        transaction.occurredOn(),
        transaction.description(),
        transaction.categoryId(),
        transaction.reversalOfId(),
        transaction.correctionReason(),
        transaction.transferId(),
        transaction.createdAt());
  }
}
