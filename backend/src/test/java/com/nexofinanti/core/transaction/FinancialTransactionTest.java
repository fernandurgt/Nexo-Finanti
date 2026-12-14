package com.nexofinanti.core.transaction;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.nexofinanti.core.account.domain.CurrencyCode;
import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.transaction.domain.FinancialTransaction;
import com.nexofinanti.core.transaction.domain.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FinancialTransactionTest {
  @Test
  void acceptsPositiveIncomeMagnitude() {
    assertThatCode(() -> transaction(TransactionType.INCOME, new BigDecimal("10.25"), null, null))
        .doesNotThrowAnyException();
  }

  @Test
  void rejectsZeroAndNegativePostedAmounts() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> transaction(TransactionType.EXPENSE, BigDecimal.ZERO, null, null));
    assertThatIllegalArgumentException()
        .isThrownBy(
            () -> transaction(TransactionType.EXPENSE, new BigDecimal("-0.01"), null, null));
  }

  @Test
  void rejectsPostedAmountsWithNonZeroPrecisionBeyondTwoDigits() {
    assertThatIllegalArgumentException()
        .isThrownBy(
            () -> transaction(TransactionType.EXPENSE, new BigDecimal("10.234"), null, null));
  }

  @Test
  void reversalRequiresReferenceAndReason() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> transaction(TransactionType.REVERSAL, BigDecimal.ONE, null, null));
    assertThatCode(
            () ->
                transaction(
                    TransactionType.REVERSAL, BigDecimal.ONE, UUID.randomUUID(), "Duplicate entry"))
        .doesNotThrowAnyException();
  }

  private FinancialTransaction transaction(
      TransactionType type, BigDecimal amount, UUID reversalOf, String reason) {
    return new FinancialTransaction(
        UUID.randomUUID(),
        new ActorId("user-a"),
        UUID.randomUUID(),
        type,
        new Money(amount, CurrencyCode.EUR),
        LocalDate.of(2026, 1, 1),
        "Test transaction",
        null,
        reversalOf,
        reason,
        null,
        Instant.parse("2026-01-01T00:00:00Z"));
  }
}
