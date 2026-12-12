package com.nexofinanti.core.transaction.presentation;

import com.nexofinanti.core.transaction.domain.TransactionType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CategoryRequest(
    @NotBlank @Size(max = 100) String name, @NotNull TransactionType type) {}
