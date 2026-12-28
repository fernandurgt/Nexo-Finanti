package com.nexofinanti.core.transaction.application;

import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.transaction.domain.FinancialCategory;
import com.nexofinanti.core.transaction.domain.TransactionType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository {
  void insert(FinancialCategory category);

  List<FinancialCategory> findAllCategories(ActorId ownerId);

  Optional<FinancialCategory> find(UUID categoryId, ActorId ownerId);

  boolean exists(UUID categoryId, ActorId ownerId, TransactionType type);
}
