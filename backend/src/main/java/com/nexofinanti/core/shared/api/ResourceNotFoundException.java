package com.nexofinanti.core.shared.api;

public final class ResourceNotFoundException extends RuntimeException {
  public ResourceNotFoundException() {
    super("The requested resource was not found");
  }
}
