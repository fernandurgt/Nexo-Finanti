package com.nexofinanti.core.transfer.presentation;

import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.identity.CurrentActor;
import com.nexofinanti.core.shared.api.IdempotencyKey;
import com.nexofinanti.core.transfer.application.TransferService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/transfers")
public class TransferController {
  private final TransferService transfers;
  private final CurrentActor currentActor;

  public TransferController(TransferService transfers, CurrentActor currentActor) {
    this.transfers = transfers;
    this.currentActor = currentActor;
  }

  @PostMapping
  public ResponseEntity<TransferResponse> post(
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody CreateTransferRequest request) {
    var transfer =
        transfers.post(
            currentActor.requireActor(),
            IdempotencyKey.requireValid(key),
            request.sourceAccountId(),
            request.destinationAccountId(),
            Money.parseDecimal(request.amount()),
            request.occurredOn(),
            request.description());
    return ResponseEntity.status(HttpStatus.CREATED).body(TransferResponse.from(transfer));
  }
}
