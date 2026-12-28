package com.nexofinanti.core.transaction.application;

import com.nexofinanti.core.transaction.domain.FinancialTransaction;
import java.util.List;

public record TransactionPage(List<FinancialTransaction> items, int page, int size, long total) {
  public TransactionPage {
    items = List.copyOf(items);
  }
}
