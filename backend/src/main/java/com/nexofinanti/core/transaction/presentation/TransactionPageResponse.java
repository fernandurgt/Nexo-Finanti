package com.nexofinanti.core.transaction.presentation;

import com.nexofinanti.core.transaction.application.TransactionPage;
import java.util.List;

public record TransactionPageResponse(
    List<TransactionResponse> items, int page, int size, long total) {
  public TransactionPageResponse {
    items = List.copyOf(items);
  }

  public static TransactionPageResponse from(TransactionPage page) {
    return new TransactionPageResponse(
        page.items().stream().map(TransactionResponse::from).toList(),
        page.page(),
        page.size(),
        page.total());
  }
}
