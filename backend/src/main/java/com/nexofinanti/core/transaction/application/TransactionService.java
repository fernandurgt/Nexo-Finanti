package com.nexofinanti.core.transaction.application;

import com.nexofinanti.core.account.application.AccountRepository;
import com.nexofinanti.core.account.domain.FinancialAccount;
import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.shared.api.AuditLog;
import com.nexofinanti.core.shared.api.ConflictException;
import com.nexofinanti.core.shared.api.IdempotencyRepository;
import com.nexofinanti.core.shared.api.RequestFingerprint;
import com.nexofinanti.core.shared.api.ResourceNotFoundException;
import com.nexofinanti.core.transaction.domain.FinancialTransaction;
import com.nexofinanti.core.transaction.domain.TransactionType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransactionService {
  private static final String CREATE_SCOPE = "transaction.create";
  private static final String REVERSE_SCOPE = "transaction.reverse";
  private final AccountRepository accounts;
  private final TransactionRepository transactions;
  private final CategoryRepository categories;
  private final IdempotencyRepository idempotency;
  private final AuditLog auditLog;
  private final Clock clock;

  public TransactionService(
      AccountRepository accounts,
      TransactionRepository transactions,
      CategoryRepository categories,
      IdempotencyRepository idempotency,
      AuditLog auditLog,
      Clock clock) {
    this.accounts = accounts;
    this.transactions = transactions;
    this.categories = categories;
    this.idempotency = idempotency;
    this.auditLog = auditLog;
    this.clock = clock;
  }

  @Transactional
  public FinancialTransaction record(
      ActorId owner,
      UUID accountId,
      String key,
      TransactionType type,
      BigDecimal amount,
      LocalDate occurredOn,
      String description,
      UUID categoryId) {
    if (type != TransactionType.INCOME && type != TransactionType.EXPENSE) {
      throw new IllegalArgumentException(
          "Only income and expense transactions can be posted through this operation");
    }
    FinancialAccount account =
        accounts.findAccount(accountId, owner).orElseThrow(ResourceNotFoundException::new);
    Money transactionMoney = new Money(amount, account.openingBalance().currency());
    if (categoryId != null && !categories.exists(categoryId, owner, type)) {
      throw new ResourceNotFoundException();
    }
    String fingerprint =
        RequestFingerprint.of(
            "transaction.create",
            accountId.toString(),
            type.name(),
            transactionMoney.amount().toPlainString(),
            account.openingBalance().currency().name(),
            occurredOn.toString(),
            description,
            categoryId == null ? "" : categoryId.toString());
    IdempotencyRepository.Claim claim = idempotency.claim(owner, CREATE_SCOPE, key, fingerprint);
    if (!claim.acquired()) {
      if (!"TRANSACTION".equals(claim.resourceType())) {
        throw new ConflictException();
      }
      return transactions
          .findTransactionByIdempotencyResponse(claim.resourceId(), owner)
          .orElseThrow(ResourceNotFoundException::new);
    }

    FinancialTransaction transaction =
        new FinancialTransaction(
            UUID.randomUUID(),
            owner,
            accountId,
            type,
            transactionMoney,
            occurredOn,
            description,
            categoryId,
            null,
            null,
            null,
            clock.instant());
    transactions.insert(transaction);
    auditLog.record(
        owner, "TRANSACTION_POSTED", "TRANSACTION", transaction.id(), transaction.createdAt());
    idempotency.complete(owner, CREATE_SCOPE, key, "TRANSACTION", transaction.id());
    return transaction;
  }

  @Transactional
  public FinancialTransaction reverse(
      ActorId owner,
      UUID accountId,
      UUID transactionId,
      String key,
      LocalDate occurredOn,
      String reason) {
    if (occurredOn == null || reason == null || reason.isBlank() || reason.trim().length() > 500) {
      throw new IllegalArgumentException(
          "A reversal requires a date and a reason of 1 to 500 characters");
    }
    String normalizedReason = reason.trim();
    FinancialTransaction original =
        transactions
            .findTransaction(transactionId, owner)
            .orElseThrow(ResourceNotFoundException::new);
    if (!original.accountId().equals(accountId)) {
      throw new ResourceNotFoundException();
    }
    if (original.type() != TransactionType.INCOME && original.type() != TransactionType.EXPENSE) {
      throw new ConflictException();
    }

    String fingerprint =
        RequestFingerprint.of(
            "transaction.reverse",
            original.id().toString(),
            occurredOn.toString(),
            normalizedReason);
    IdempotencyRepository.Claim claim = idempotency.claim(owner, REVERSE_SCOPE, key, fingerprint);
    if (!claim.acquired()) {
      if (!"TRANSACTION".equals(claim.resourceType())) {
        throw new ConflictException();
      }
      return transactions
          .findTransactionByIdempotencyResponse(claim.resourceId(), owner)
          .orElseThrow(ResourceNotFoundException::new);
    }
    if (transactions.hasReversal(owner, original.id())) {
      throw new ConflictException();
    }

    var now = clock.instant();
    FinancialTransaction reversal =
        new FinancialTransaction(
            UUID.randomUUID(),
            owner,
            original.accountId(),
            TransactionType.REVERSAL,
            original.amount(),
            occurredOn,
            original.description(),
            null,
            original.id(),
            normalizedReason,
            null,
            now);
    transactions.insert(reversal);
    auditLog.record(owner, "TRANSACTION_REVERSED", "TRANSACTION_REVERSAL", reversal.id(), now);
    idempotency.complete(owner, REVERSE_SCOPE, key, "TRANSACTION", reversal.id());
    return reversal;
  }

  @Transactional(readOnly = true)
  public TransactionPage history(
      ActorId owner, UUID accountId, LocalDate from, LocalDate to, int page, int size) {
    if (page < 0 || size < 1 || size > 200 || (from != null && to != null && from.isAfter(to))) {
      throw new IllegalArgumentException("Invalid history range or pagination");
    }
    if (accounts.findAccount(accountId, owner).isEmpty()) {
      throw new ResourceNotFoundException();
    }
    long offset = (long) page * size;
    List<FinancialTransaction> items =
        transactions.findForAccount(owner, accountId, from, to, size, offset);
    return new TransactionPage(
        items, page, size, transactions.countForAccount(owner, accountId, from, to));
  }

  @Transactional(readOnly = true)
  public BigDecimal balance(ActorId owner, UUID accountId) {
    if (accounts.findAccount(accountId, owner).isEmpty()) {
      throw new ResourceNotFoundException();
    }
    return accounts.balance(accountId, owner);
  }
}
