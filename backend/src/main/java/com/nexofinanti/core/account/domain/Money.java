package com.nexofinanti.core.account.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.regex.Pattern;

public record Money(BigDecimal amount, CurrencyCode currency) {
  public static final String DECIMAL_STRING_REGEX = "-?[0-9]+(?:\\.[0-9]{1,2})?";

  private static final int MAX_INTEGER_DIGITS = 131_072;
  private static final int MAX_FRACTIONAL_DIGITS = 16_383;
  private static final Pattern DECIMAL_STRING_PATTERN =
      Pattern.compile("^" + DECIMAL_STRING_REGEX + "$");

  public Money {
    Objects.requireNonNull(currency, "currency");
    amount = normalize(amount);
  }

  public static BigDecimal parseDecimal(String value) {
    if (value == null || !DECIMAL_STRING_PATTERN.matcher(value).matches()) {
      throw new IllegalArgumentException("Invalid monetary amount");
    }
    return new BigDecimal(value);
  }

  public static String canonicalString(BigDecimal value) {
    return normalize(value).toPlainString();
  }

  private static BigDecimal normalize(BigDecimal amount) {
    Objects.requireNonNull(amount, "amount");
    BigDecimal normalized = amount.stripTrailingZeros();
    long fractionalDigits = Math.max((long) normalized.scale(), 0);
    long integerDigits = Math.max((long) normalized.precision() - normalized.scale(), 0);
    if (fractionalDigits > MAX_FRACTIONAL_DIGITS || integerDigits > MAX_INTEGER_DIGITS) {
      throw new IllegalArgumentException("Monetary amount exceeds PostgreSQL NUMERIC limits");
    }
    try {
      return amount.setScale(2, RoundingMode.UNNECESSARY);
    } catch (ArithmeticException exception) {
      throw new IllegalArgumentException(
          "EUR monetary amounts cannot have non-zero precision beyond two decimal places",
          exception);
    }
  }

  public boolean isPositive() {
    return amount.signum() > 0;
  }
}
