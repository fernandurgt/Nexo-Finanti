package com.nexofinanti.core.account.application;

import com.nexofinanti.core.account.domain.CurrencyCode;
import com.nexofinanti.core.account.domain.FinancialAccount;
import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.shared.api.AuditLog;
import com.nexofinanti.core.shared.api.ConflictException;
import com.nexofinanti.core.shared.api.IdempotencyRepository;
import com.nexofinanti.core.shared.api.RequestFingerprint;
import com.nexofinanti.core.shared.api.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
  private static final String CREATE_SCOPE = "account.create";
  private final AccountRepository accounts;
  private final IdempotencyRepository idempotency;
  private final AuditLog auditLog;
  private final Clock clock;

  public AccountService(
      AccountRepository accounts,
      IdempotencyRepository idempotency,
      AuditLog auditLog,
      Clock clock) {
    this.accounts = accounts;
    this.idempotency = idempotency;
    this.auditLog = auditLog;
    this.clock = clock;
  }

  @Transactional
  public FinancialAccount create(
      ActorId owner,
      String key,
      String name,
      String type,
      CurrencyCode currency,
      java.math.BigDecimal openingBalance) {
    Money openingMoney = new Money(openingBalance, currency);
    String fingerprint =
        RequestFingerprint.of(
            "account.create", name, type, currency.name(), canonical(openingBalance));
    IdempotencyRepository.Claim claim = idempotency.claim(owner, CREATE_SCOPE, key, fingerprint);
    if (!claim.acquired()) {
      if (!"ACCOUNT".equals(claim.resourceType())) {
        throw new ConflictException();
      }
      return accounts
          .findAccount(claim.resourceId(), owner)
          .orElseThrow(ResourceNotFoundException::new);
    }

    Instant now = clock.instant();
    FinancialAccount account =
        new FinancialAccount(UUID.randomUUID(), owner, name, type, openingMoney, now);
    accounts.insert(account);
    auditLog.record(owner, "ACCOUNT_CREATED", "ACCOUNT", account.id(), now);
    idempotency.complete(owner, CREATE_SCOPE, key, "ACCOUNT", account.id());
    return account;
  }

  @Transactional(readOnly = true)
  public List<AccountView> list(ActorId owner) {
    return accounts.findAll(owner).stream()
        .map(account -> new AccountView(account, accounts.balance(account.id(), owner)))
        .toList();
  }

  @Transactional(readOnly = true)
  public AccountView get(ActorId owner, UUID id) {
    FinancialAccount account =
        accounts.findAccount(id, owner).orElseThrow(ResourceNotFoundException::new);
    return new AccountView(account, accounts.balance(id, owner));
  }

  private static String canonical(java.math.BigDecimal amount) {
    return amount.stripTrailingZeros().toPlainString();
  }
}
