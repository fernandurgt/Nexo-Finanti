package com.nexofinanti.core.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.nexofinanti.core.account.domain.CurrencyCode;
import com.nexofinanti.core.account.domain.Money;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class MoneyTest {
  @Test
  void normalizesAcceptedEurValuesToExactlyTwoFractionalDigits() {
    assertThat(new Money(new BigDecimal("10"), CurrencyCode.EUR).amount())
        .isEqualTo(new BigDecimal("10.00"));
    assertThat(new Money(new BigDecimal("10.5"), CurrencyCode.EUR).amount())
        .isEqualTo(new BigDecimal("10.50"));
    assertThat(new Money(new BigDecimal("10.50"), CurrencyCode.EUR).amount())
        .isEqualTo(new BigDecimal("10.50"));
    assertThat(new Money(new BigDecimal("10.230"), CurrencyCode.EUR).amount())
        .isEqualTo(new BigDecimal("10.23"));
  }

  @Test
  void rejectsAmountsThatWouldLoseNonZeroPrecision() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Money(new BigDecimal("10.234"), CurrencyCode.EUR));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Money(new BigDecimal("-10.234"), CurrencyCode.EUR));
  }

  @Test
  void reportsPositiveMagnitude() {
    assertThat(new Money(new BigDecimal("0.01"), CurrencyCode.EUR).isPositive()).isTrue();
    assertThat(new Money(BigDecimal.ZERO, CurrencyCode.EUR).isPositive()).isFalse();
    assertThat(new Money(new BigDecimal("-1"), CurrencyCode.EUR).isPositive()).isFalse();
  }

  @Test
  void acceptsAmountsAtPostgresNumericPrecisionLimits() {
    assertThat(new Money(BigDecimal.ONE.scaleByPowerOfTen(131_071), CurrencyCode.EUR).amount())
        .isEqualByComparingTo(BigDecimal.ONE.scaleByPowerOfTen(131_071));
    assertThat(new Money(new BigDecimal("-10.25"), CurrencyCode.EUR).amount())
        .isEqualTo(new BigDecimal("-10.25"));
  }

  @Test
  void rejectsAmountsOutsidePostgresNumericPrecisionLimits() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Money(BigDecimal.ONE.scaleByPowerOfTen(131_072), CurrencyCode.EUR));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Money(BigDecimal.ONE.scaleByPowerOfTen(-3), CurrencyCode.EUR));
  }
}
