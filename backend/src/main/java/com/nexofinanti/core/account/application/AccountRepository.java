package com.nexofinanti.core.account.application;

import com.nexofinanti.core.account.domain.FinancialAccount;
import com.nexofinanti.core.identity.ActorId;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository {
  void insert(FinancialAccount account);

  Optional<FinancialAccount> findAccount(UUID accountId, ActorId ownerId);

  List<FinancialAccount> findAll(ActorId ownerId);

  BigDecimal balance(UUID accountId, ActorId ownerId);
}
