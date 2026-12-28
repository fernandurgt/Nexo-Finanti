package com.nexofinanti.core.identity;

public final class UnauthenticatedActorException extends RuntimeException {
  public UnauthenticatedActorException() {
    super("An authenticated actor is required");
  }
}
