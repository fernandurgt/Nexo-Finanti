package com.nexofinanti.core.account.presentation;

import com.nexofinanti.core.account.application.AccountView;
import com.nexofinanti.core.account.domain.Money;
import java.time.Instant;
import java.util.UUID;

public record AccountResponse(
    UUID id,
    String name,
    String type,
    String currency,
    String openingBalance,
    String balance,
    Instant createdAt) {
  public static AccountResponse from(AccountView view) {
    var account = view.account();
    return new AccountResponse(
        account.id(),
        account.name(),
        account.type(),
        account.openingBalance().currency().name(),
        Money.canonicalString(account.openingBalance().amount()),
        Money.canonicalString(view.balance()),
        account.createdAt());
  }
}
