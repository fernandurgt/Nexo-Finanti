package com.nexofinanti.core.transfer;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.nexofinanti.core.account.domain.CurrencyCode;
import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.transfer.domain.FinancialTransfer;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TransferTest {
  @Test
  void rejectsSameAccount() {
    UUID accountId = UUID.randomUUID();
    assertThatIllegalArgumentException()
        .isThrownBy(() -> transfer(accountId, accountId, new BigDecimal("1.00")));
  }

  @Test
  void rejectsNonPositiveAmount() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> transfer(UUID.randomUUID(), UUID.randomUUID(), BigDecimal.ZERO));
  }

  @Test
  void rejectsExcessPrecision() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> transfer(UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("1.001")));
  }

  private static FinancialTransfer transfer(UUID source, UUID destination, BigDecimal amount) {
    return new FinancialTransfer(
        UUID.randomUUID(),
        new ActorId("transfer-test"),
        source,
        destination,
        new Money(amount, CurrencyCode.EUR),
        LocalDate.of(2026, 12, 1),
        "Transfer",
        Instant.parse("2026-12-01T00:00:00Z"),
        UUID.randomUUID(),
        UUID.randomUUID());
  }
}
