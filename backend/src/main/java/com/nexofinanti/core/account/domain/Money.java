package com.nexofinanti.core.account.domain;

import java.math.BigDecimal;
import java.util.Objects;

public record Money(BigDecimal amount, CurrencyCode currency) {
  private static final int MAX_INTEGER_DIGITS = 131_072;
  private static final int MAX_FRACTIONAL_DIGITS = 16_383;

  public Money {
    Objects.requireNonNull(amount, "amount");
    Objects.requireNonNull(currency, "currency");
    BigDecimal normalized = amount.stripTrailingZeros();
    int fractionalDigits = Math.max(normalized.scale(), 0);
    int integerDigits = Math.max(normalized.precision() - normalized.scale(), 0);
    if (fractionalDigits > MAX_FRACTIONAL_DIGITS || integerDigits > MAX_INTEGER_DIGITS) {
      throw new IllegalArgumentException("Monetary amount exceeds PostgreSQL NUMERIC limits");
    }
  }

  public boolean isPositive() {
    return amount.signum() > 0;
  }
}
