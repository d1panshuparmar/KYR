package com.kyr.security;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Masks personal identifiers before text leaves our server (LLM calls, logs).
 * The legal analysis does not need someone's Aadhaar, PAN, phone or card number.
 */
public final class PiiRedactor {

    private static final Map<String, Pattern> PATTERNS = new LinkedHashMap<>();
    static {
        PATTERNS.put("[EMAIL]", Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"));
        PATTERNS.put("[CARD]", Pattern.compile("\\b(?:\\d[ -]?){13,19}\\b"));
        PATTERNS.put("[AADHAAR]", Pattern.compile("\\b[2-9]\\d{3}[ -]?\\d{4}[ -]?\\d{4}\\b"));
        PATTERNS.put("[PAN]", Pattern.compile("\\b[A-Z]{5}\\d{4}[A-Z]\\b"));
        PATTERNS.put("[PHONE]", Pattern.compile("(?<!\\d)(?:\\+?91[ -]?)?[6-9]\\d{9}(?!\\d)"));
        PATTERNS.put("[IFSC]", Pattern.compile("\\b[A-Z]{4}0[A-Z0-9]{6}\\b"));
        PATTERNS.put("[ACCOUNT_NO]", Pattern.compile("(?i)(?<=a/c|account|acct)[\\s:#no.]*\\d{9,18}"));
    }

    private PiiRedactor() {}

    public static String redact(String text) {
        if (text == null) return null;
        String out = text;
        for (var e : PATTERNS.entrySet()) {
            Matcher m = e.getValue().matcher(out);
            out = m.replaceAll(Matcher.quoteReplacement(e.getKey()));
        }
        return out;
    }
}
