package com.nexofinanti.core.transaction.application;

import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.shared.api.AuditLog;
import com.nexofinanti.core.shared.api.ConflictException;
import com.nexofinanti.core.shared.api.IdempotencyRepository;
import com.nexofinanti.core.shared.api.RequestFingerprint;
import com.nexofinanti.core.shared.api.ResourceNotFoundException;
import com.nexofinanti.core.transaction.domain.FinancialCategory;
import com.nexofinanti.core.transaction.domain.TransactionType;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {
  private static final String CREATE_SCOPE = "category.create";
  private final CategoryRepository categories;
  private final IdempotencyRepository idempotency;
  private final AuditLog audit;
  private final Clock clock;

  public CategoryService(
      CategoryRepository categories,
      IdempotencyRepository idempotency,
      AuditLog audit,
      Clock clock) {
    this.categories = categories;
    this.idempotency = idempotency;
    this.audit = audit;
    this.clock = clock;
  }

  @Transactional
  public FinancialCategory create(ActorId owner, String key, String name, TransactionType type) {
    if (type != TransactionType.INCOME && type != TransactionType.EXPENSE)
      throw new IllegalArgumentException("Category type must be income or expense");
    String fingerprint = RequestFingerprint.of("category.create", name, type.name());
    IdempotencyRepository.Claim claim = idempotency.claim(owner, CREATE_SCOPE, key, fingerprint);
    if (!claim.acquired()) {
      if (!"CATEGORY".equals(claim.resourceType())) throw new ConflictException();
      return categories.find(claim.resourceId(), owner).orElseThrow(ResourceNotFoundException::new);
    }
    Instant now = clock.instant();
    FinancialCategory category = new FinancialCategory(UUID.randomUUID(), owner, name, type, now);
    categories.insert(category);
    audit.record(owner, "CATEGORY_CREATED", "CATEGORY", category.id(), now);
    idempotency.complete(owner, CREATE_SCOPE, key, "CATEGORY", category.id());
    return category;
  }

  @Transactional(readOnly = true)
  public List<FinancialCategory> list(ActorId owner) {
    return categories.findAllCategories(owner);
  }
}
