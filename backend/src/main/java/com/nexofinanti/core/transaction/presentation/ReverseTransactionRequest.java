package com.nexofinanti.core.transaction.presentation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record ReverseTransactionRequest(
    @NotNull LocalDate occurredOn, @NotBlank @Size(max = 500) String reason) {}
