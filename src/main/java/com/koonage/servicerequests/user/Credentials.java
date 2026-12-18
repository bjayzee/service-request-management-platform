package com.koonage.servicerequests.user;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import com.koonage.servicerequests.common.error.BadRequestException;

/** Shared normalisation and policy rules for e-mail addresses and passwords. */
public final class Credentials {

    /** 8-72 characters with at least one letter and one digit. */
    public static final String PASSWORD_PATTERN = "^(?=.*\\p{L})(?=.*\\d).{8,72}$";
    public static final String PASSWORD_MESSAGE = "must be 8-72 characters and contain at least one letter and one digit";

    /** BCrypt only uses the first 72 bytes of its input. */
    private static final int BCRYPT_MAX_BYTES = 72;

    private Credentials() {
    }

    public static String normalizeEmail(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    public static void requireHashablePassword(String field, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new BadRequestException(field, "must not exceed 72 bytes when UTF-8 encoded");
        }
    }

    public static boolean meetsLengthLimit(String password) {
        return password != null && password.getBytes(StandardCharsets.UTF_8).length <= BCRYPT_MAX_BYTES;
    }

    public static boolean meetsPolicy(String password) {
        return password != null && password.matches(PASSWORD_PATTERN) && meetsLengthLimit(password);
    }
}
