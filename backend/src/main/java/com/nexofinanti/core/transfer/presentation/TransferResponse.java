package com.nexofinanti.core.transfer.presentation;

import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.transfer.domain.FinancialTransfer;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record TransferResponse(
    UUID transferId,
    UUID sourceAccountId,
    UUID destinationAccountId,
    String amount,
    String currency,
    LocalDate occurredOn,
    String description,
    Instant createdAt,
    UUID sourceTransactionId,
    UUID destinationTransactionId) {
  public static TransferResponse from(FinancialTransfer transfer) {
    return new TransferResponse(
        transfer.id(),
        transfer.sourceAccountId(),
        transfer.destinationAccountId(),
        Money.canonicalString(transfer.amount().amount()),
        transfer.amount().currency().name(),
        transfer.occurredOn(),
        transfer.description(),
        transfer.createdAt(),
        transfer.sourceTransactionId(),
        transfer.destinationTransactionId());
  }
}
