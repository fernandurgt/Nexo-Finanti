package com.nexofinanti.core.account.application;

import com.nexofinanti.core.account.domain.FinancialAccount;
import java.math.BigDecimal;

public record AccountView(FinancialAccount account, BigDecimal balance) {}
