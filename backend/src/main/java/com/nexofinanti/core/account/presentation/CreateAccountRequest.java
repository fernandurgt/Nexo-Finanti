package com.nexofinanti.core.account.presentation;

import com.nexofinanti.core.account.domain.CurrencyCode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CreateAccountRequest(
    @NotBlank @Size(max = 120) String name,
    @NotBlank @Pattern(regexp = "[A-Z][A-Z0-9_]{0,31}") String type,
    @NotNull CurrencyCode currency,
    @NotNull BigDecimal openingBalance) {}
