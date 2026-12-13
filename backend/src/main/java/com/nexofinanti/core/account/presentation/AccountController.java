package com.nexofinanti.core.account.presentation;

import com.nexofinanti.core.account.application.AccountService;
import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.identity.CurrentActor;
import com.nexofinanti.core.shared.api.IdempotencyKey;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {
  private final AccountService accounts;
  private final CurrentActor currentActor;

  public AccountController(AccountService accounts, CurrentActor currentActor) {
    this.accounts = accounts;
    this.currentActor = currentActor;
  }

  @PostMapping
  public ResponseEntity<AccountResponse> create(
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody CreateAccountRequest request) {
    key = IdempotencyKey.requireValid(key);
    var account =
        accounts.create(
            currentActor.requireActor(),
            key,
            request.name(),
            request.type(),
            request.currency(),
            Money.parseDecimal(request.openingBalance()));
    var response = AccountResponse.from(accounts.get(currentActor.requireActor(), account.id()));
    return ResponseEntity.created(URI.create("/api/v1/accounts/" + account.id())).body(response);
  }

  @GetMapping
  public List<AccountResponse> list() {
    return accounts.list(currentActor.requireActor()).stream().map(AccountResponse::from).toList();
  }

  @GetMapping("/{accountId}/balance")
  public BalanceResponse balance(@PathVariable UUID accountId) {
    var account = accounts.get(currentActor.requireActor(), accountId);
    return new BalanceResponse(
        account.account().openingBalance().currency().name(),
        Money.canonicalString(account.balance()));
  }

  public record BalanceResponse(String currency, String amount) {}

  @GetMapping("/{accountId}")
  public AccountResponse get(@PathVariable UUID accountId) {
    return AccountResponse.from(accounts.get(currentActor.requireActor(), accountId));
  }
}
