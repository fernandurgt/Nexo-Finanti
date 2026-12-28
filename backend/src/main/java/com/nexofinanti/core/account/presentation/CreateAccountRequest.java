package com.nexofinanti.core.account.presentation;

import com.nexofinanti.core.account.domain.CurrencyCode;
import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.shared.api.DecimalStringDeserializer;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

public record CreateAccountRequest(
    @NotBlank @Size(max = 120) String name,
    @NotBlank @Pattern(regexp = "[A-Z][A-Z0-9_]{0,31}") String type,
    @NotNull CurrencyCode currency,
    @NotBlank
        @Pattern(regexp = Money.DECIMAL_STRING_REGEX)
        @JsonDeserialize(using = DecimalStringDeserializer.class)
        String openingBalance) {}
