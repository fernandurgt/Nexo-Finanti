package com.nexofinanti.core.transaction.presentation;

import com.nexofinanti.core.identity.CurrentActor;
import com.nexofinanti.core.shared.api.IdempotencyKey;
import com.nexofinanti.core.transaction.application.CategoryService;
import com.nexofinanti.core.transaction.domain.FinancialCategory;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/categories")
public class CategoryController {
  private final CategoryService categories;
  private final CurrentActor currentActor;

  public CategoryController(CategoryService categories, CurrentActor currentActor) {
    this.categories = categories;
    this.currentActor = currentActor;
  }

  @PostMapping
  public ResponseEntity<CategoryResponse> create(
      @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody CategoryRequest request) {
    key = IdempotencyKey.requireValid(key);
    FinancialCategory category =
        categories.create(currentActor.requireActor(), key, request.name(), request.type());
    return ResponseEntity.created(URI.create("/api/v1/categories/" + category.id()))
        .body(CategoryResponse.from(category));
  }

  @GetMapping
  public List<CategoryResponse> list() {
    return categories.list(currentActor.requireActor()).stream()
        .map(CategoryResponse::from)
        .toList();
  }

  public record CategoryResponse(UUID id, String name, String type, Instant createdAt) {
    static CategoryResponse from(FinancialCategory category) {
      return new CategoryResponse(
          category.id(), category.name(), category.type().name(), category.createdAt());
    }
  }
}
