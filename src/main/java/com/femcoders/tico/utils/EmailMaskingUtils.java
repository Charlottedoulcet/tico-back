package com.femcoders.tico.utils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class EmailMaskingUtils {

  private static final Pattern EMAIL_IN_TEXT = Pattern
      .compile("(?:\"[^\"]*\"|[^\\s@<>\"',;()]+)@[^\\s@<>\"',;()]+");
  private static final int MAX_CAUSE_DEPTH = 5;

  private EmailMaskingUtils() {
  }

  public static String maskEmail(String email) {
    if (email == null)
      return "***";
    int at = email.indexOf('@');
    if (at < 1 || at == email.length() - 1)
      return "***";
    return email.charAt(0) + "***" + email.substring(at);
  }

  public static String describeCause(Throwable throwable) {
    return describeCause(throwable, null);
  }

  /**
   * Describes a failure for logs: class and message of the exception and of its causes,
   * with the known recipient and any other email address in a message masked.
   */
  public static String describeCause(Throwable throwable, String recipient) {
    StringBuilder sb = new StringBuilder();
    Throwable current = throwable;
    for (int depth = 0; current != null && depth < MAX_CAUSE_DEPTH; depth++) {
      if (depth > 0)
        sb.append(" <- ");
      sb.append(current.getClass().getSimpleName());
      if (current.getMessage() != null) {
        sb.append(": ").append(maskAddressesIn(current.getMessage(), recipient));
      }
      current = current.getCause();
    }
    return sb.toString();
  }

  private static String maskAddressesIn(String text, String recipient) {
    String masked = EMAIL_IN_TEXT.matcher(text)
        .replaceAll(match -> Matcher.quoteReplacement(maskEmail(match.group())));
    if (recipient == null || recipient.isBlank())
      return masked;
    return Pattern.compile(Pattern.quote(recipient), Pattern.CASE_INSENSITIVE).matcher(masked)
        .replaceAll(Matcher.quoteReplacement(maskEmail(recipient)));
  }
}
