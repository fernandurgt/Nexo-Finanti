package com.nexofinanti.core.shared.api;

public class ConflictException extends RuntimeException {
  public ConflictException() {
    super("The request conflicts with the current resource state");
  }
}
