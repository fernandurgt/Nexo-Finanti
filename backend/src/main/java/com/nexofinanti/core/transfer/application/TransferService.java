package com.nexofinanti.core.transfer.application;

import com.nexofinanti.core.account.application.AccountRepository;
import com.nexofinanti.core.account.domain.FinancialAccount;
import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.shared.api.AuditLog;
import com.nexofinanti.core.shared.api.ConflictException;
import com.nexofinanti.core.shared.api.IdempotencyRepository;
import com.nexofinanti.core.shared.api.RequestFingerprint;
import com.nexofinanti.core.shared.api.ResourceNotFoundException;
import com.nexofinanti.core.transaction.application.TransactionRepository;
import com.nexofinanti.core.transaction.domain.FinancialTransaction;
import com.nexofinanti.core.transaction.domain.TransactionType;
import com.nexofinanti.core.transfer.domain.FinancialTransfer;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferService {
  private static final String CREATE_SCOPE = "transfer.create";
  private final AccountRepository accounts;
  private final TransactionRepository transactions;
  private final TransferRepository transfers;
  private final IdempotencyRepository idempotency;
  private final AuditLog auditLog;
  private final Clock clock;

  public TransferService(
      AccountRepository accounts,
      TransactionRepository transactions,
      TransferRepository transfers,
      IdempotencyRepository idempotency,
      AuditLog auditLog,
      Clock clock) {
    this.accounts = accounts;
    this.transactions = transactions;
    this.transfers = transfers;
    this.idempotency = idempotency;
    this.auditLog = auditLog;
    this.clock = clock;
  }

  @Transactional
  public FinancialTransfer post(
      ActorId owner,
      String key,
      UUID sourceAccountId,
      UUID destinationAccountId,
      BigDecimal amount,
      LocalDate occurredOn,
      String description) {
    if (sourceAccountId.equals(destinationAccountId)) {
      throw new IllegalArgumentException("Transfer source and destination must differ");
    }
    FinancialAccount source =
        accounts.findAccount(sourceAccountId, owner).orElseThrow(ResourceNotFoundException::new);
    FinancialAccount destination =
        accounts
            .findAccount(destinationAccountId, owner)
            .orElseThrow(ResourceNotFoundException::new);
    if (source.openingBalance().currency() != destination.openingBalance().currency()) {
      throw new IllegalArgumentException("Transfer accounts must use the same currency");
    }
    Money transferMoney = new Money(amount, source.openingBalance().currency());
    if (!transferMoney.isPositive()) {
      throw new IllegalArgumentException("Transfer amount must be positive");
    }
    String fingerprint =
        RequestFingerprint.of(
            "transfer.create",
            sourceAccountId.toString(),
            destinationAccountId.toString(),
            transferMoney.amount().toPlainString(),
            transferMoney.currency().name(),
            occurredOn.toString(),
            description);
    IdempotencyRepository.Claim claim = idempotency.claim(owner, CREATE_SCOPE, key, fingerprint);
    if (!claim.acquired()) {
      if (!"TRANSFER".equals(claim.resourceType())) {
        throw new ConflictException();
      }
      return transfers.find(claim.resourceId(), owner).orElseThrow(ResourceNotFoundException::new);
    }

    var now = clock.instant();
    UUID transferId = UUID.randomUUID();
    UUID sourceTransactionId = UUID.randomUUID();
    UUID destinationTransactionId = UUID.randomUUID();
    var transfer =
        new FinancialTransfer(
            transferId,
            owner,
            sourceAccountId,
            destinationAccountId,
            transferMoney,
            occurredOn,
            description,
            now,
            sourceTransactionId,
            destinationTransactionId);
    transfers.insert(transfer);
    transactions.insert(
        new FinancialTransaction(
            sourceTransactionId,
            owner,
            sourceAccountId,
            TransactionType.TRANSFER_OUT,
            transferMoney,
            occurredOn,
            description,
            null,
            null,
            null,
            transferId,
            now));
    transactions.insert(
        new FinancialTransaction(
            destinationTransactionId,
            owner,
            destinationAccountId,
            TransactionType.TRANSFER_IN,
            transferMoney,
            occurredOn,
            description,
            null,
            null,
            null,
            transferId,
            now));
    auditLog.record(owner, "TRANSFER_POSTED", "TRANSFER", transferId, now);
    idempotency.complete(owner, CREATE_SCOPE, key, "TRANSFER", transferId);
    return transfer;
  }
}
