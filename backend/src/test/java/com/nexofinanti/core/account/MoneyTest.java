package com.nexofinanti.core.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.nexofinanti.core.account.domain.CurrencyCode;
import com.nexofinanti.core.account.domain.Money;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class MoneyTest {
  @Test
  void preservesExactDecimalValueAndCurrency() {
    Money money = new Money(new BigDecimal("123456789012345.6789"), CurrencyCode.EUR);

    assertThat(money.amount()).isEqualByComparingTo("123456789012345.6789");
    assertThat(money.currency()).isEqualTo(CurrencyCode.EUR);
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
    assertThat(new Money(BigDecimal.ONE.scaleByPowerOfTen(-16_383), CurrencyCode.EUR).amount())
        .isEqualByComparingTo(BigDecimal.ONE.scaleByPowerOfTen(-16_383));
  }

  @Test
  void rejectsAmountsOutsidePostgresNumericPrecisionLimits() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Money(BigDecimal.ONE.scaleByPowerOfTen(131_072), CurrencyCode.EUR));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Money(BigDecimal.ONE.scaleByPowerOfTen(-16_384), CurrencyCode.EUR));
  }
}
