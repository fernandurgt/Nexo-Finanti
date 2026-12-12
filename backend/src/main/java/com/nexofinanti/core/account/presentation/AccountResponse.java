package com.nexofinanti.core.account.presentation;

import com.nexofinanti.core.account.application.AccountView;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AccountResponse(
    UUID id,
    String name,
    String type,
    String currency,
    BigDecimal openingBalance,
    BigDecimal balance,
    Instant createdAt) {
  public static AccountResponse from(AccountView view) {
    var account = view.account();
    return new AccountResponse(
        account.id(),
        account.name(),
        account.type(),
        account.openingBalance().currency().name(),
        account.openingBalance().amount(),
        view.balance(),
        account.createdAt());
  }
}
