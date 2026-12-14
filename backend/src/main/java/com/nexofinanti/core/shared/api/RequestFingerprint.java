package com.nexofinanti.core.shared.api;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class RequestFingerprint {
  private RequestFingerprint() {}

  public static String of(String... fields) {
    try {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      try (DataOutputStream output = new DataOutputStream(bytes)) {
        for (String field : fields) {
          output.writeUTF(field == null ? "" : field);
        }
      }
      byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray());
      return java.util.HexFormat.of().formatHex(digest);
    } catch (IOException | NoSuchAlgorithmException exception) {
      throw new IllegalStateException("Unable to fingerprint an idempotent request", exception);
    }
  }
}
