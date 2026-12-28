package com.nexofinanti.core.shared.api;

public final class IdempotencyKey {
  private static final int MAX_LENGTH = 128;

  private IdempotencyKey() {}

  public static String requireValid(String key) {
    if (key == null || key.isBlank() || key.length() > MAX_LENGTH) {
      throw new IllegalArgumentException(
          "Idempotency-Key must be non-blank and at most 128 characters");
    }
    return key;
  }
}
