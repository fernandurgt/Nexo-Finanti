package com.nexofinanti.core.transfer.presentation;

import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.shared.api.DecimalStringDeserializer;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;
import tools.jackson.databind.annotation.JsonDeserialize;

public record CreateTransferRequest(
    @NotNull UUID sourceAccountId,
    @NotNull UUID destinationAccountId,
    @NotBlank
        @Pattern(regexp = Money.DECIMAL_STRING_REGEX)
        @DecimalMin(value = "0", inclusive = false)
        @JsonDeserialize(using = DecimalStringDeserializer.class)
        String amount,
    @NotNull LocalDate occurredOn,
    @NotBlank @Size(max = 500) String description) {}
