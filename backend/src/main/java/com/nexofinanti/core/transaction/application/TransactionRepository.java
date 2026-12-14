package com.nexofinanti.core.transaction.application;

import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.transaction.domain.FinancialTransaction;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransactionRepository {
  void insert(FinancialTransaction transaction);

  Optional<FinancialTransaction> findTransaction(UUID transactionId, ActorId ownerId);

  Optional<FinancialTransaction> findTransactionByIdempotencyResponse(
      UUID transactionId, ActorId ownerId);

  List<FinancialTransaction> findForAccount(
      ActorId ownerId, UUID accountId, LocalDate from, LocalDate to, int limit, long offset);

  long countForAccount(ActorId ownerId, UUID accountId, LocalDate from, LocalDate to);

  boolean hasReversal(ActorId ownerId, UUID transactionId);

  BigDecimal balance(UUID accountId, ActorId ownerId);
}
