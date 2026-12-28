package com.nexofinanti.core.identity;

import java.util.Objects;

public record ActorId(String value) {
  public ActorId {
    Objects.requireNonNull(value, "value");
    if (value.isBlank() || value.length() > 255) {
      throw new IllegalArgumentException("Actor identifier must contain 1 to 255 characters");
    }
  }
}
