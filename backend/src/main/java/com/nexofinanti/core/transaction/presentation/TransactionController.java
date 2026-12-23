package com.nexofinanti.core.transaction.presentation;

import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.identity.CurrentActor;
import com.nexofinanti.core.shared.api.IdempotencyKey;
import com.nexofinanti.core.transaction.application.TransactionService;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts/{accountId}/transactions")
public class TransactionController {
  private final TransactionService transactions;
  private final CurrentActor currentActor;

  public TransactionController(TransactionService transactions, CurrentActor currentActor) {
    this.transactions = transactions;
    this.currentActor = currentActor;
  }

  @PostMapping
  public ResponseEntity<TransactionResponse> record(
      @PathVariable UUID accountId,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody CreateTransactionRequest request) {
    key = IdempotencyKey.requireValid(key);
    var transaction =
        transactions.record(
            currentActor.requireActor(),
            accountId,
            key,
            request.type(),
            Money.parseDecimal(request.amount()),
            request.occurredOn(),
            request.description(),
            request.categoryId());
    return ResponseEntity.created(
            URI.create("/api/v1/accounts/" + accountId + "/transactions/" + transaction.id()))
        .body(TransactionResponse.from(transaction));
  }


  @PostMapping("/{transactionId}/reversal")
  public ResponseEntity<TransactionResponse> reverse(
      @PathVariable UUID accountId,
      @PathVariable UUID transactionId,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody ReverseTransactionRequest request) {
    key = IdempotencyKey.requireValid(key);
    var reversal =
        transactions.reverse(
            currentActor.requireActor(),
            accountId,
            transactionId,
            key,
            request.occurredOn(),
            request.reason());
    return ResponseEntity.created(
            URI.create("/api/v1/accounts/" + accountId + "/transactions/" + reversal.id()))
        .body(TransactionResponse.from(reversal));
  }

  @GetMapping
  public TransactionPageResponse history(
      @PathVariable UUID accountId,
      @RequestParam(required = false) LocalDate from,
      @RequestParam(required = false) LocalDate to,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return TransactionPageResponse.from(
        transactions.history(currentActor.requireActor(), accountId, from, to, page, size));
  }
}
