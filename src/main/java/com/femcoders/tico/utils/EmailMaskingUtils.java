package com.femcoders.tico.utils;

public final class EmailMaskingUtils {

  private EmailMaskingUtils() {
  }

  public static String maskEmail(String email) {
    if (email == null || !email.contains("@"))
      return "***";
    int at = email.indexOf('@');
    return email.charAt(0) + "***" + email.substring(at);
  }
}
