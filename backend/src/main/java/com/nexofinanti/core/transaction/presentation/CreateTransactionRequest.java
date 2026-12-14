package com.nexofinanti.core.transaction.presentation;

import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.shared.api.DecimalStringDeserializer;
import com.nexofinanti.core.transaction.domain.TransactionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;
import tools.jackson.databind.annotation.JsonDeserialize;

public record CreateTransactionRequest(
    @NotNull TransactionType type,
    @NotBlank
        @Pattern(regexp = Money.DECIMAL_STRING_REGEX)
        @DecimalMin(value = "0", inclusive = false)
        @JsonDeserialize(using = DecimalStringDeserializer.class)
        String amount,
    @NotNull LocalDate occurredOn,
    @NotBlank @Size(max = 500) String description,
    UUID categoryId) {}
