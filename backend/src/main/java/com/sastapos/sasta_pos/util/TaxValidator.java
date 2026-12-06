package com.sastapos.sasta_pos.util;

import java.util.Set;
import org.springframework.util.StringUtils;

public final class TaxValidator {

    private static final Set<String> VALID_PROVINCES = Set.of(
            "PB", "SD", "KP", "BA", "ICT", "AJK", "GB"
    );

    private TaxValidator() {
    }

    public static String validateProvinceCode(final String code, final boolean required) {
        if (!StringUtils.hasText(code)) {
            if (required) {
                throw new BadRequestException("Province code is required");
            }
            return null;
        }
        final String upper = code.trim().toUpperCase();
        if (!VALID_PROVINCES.contains(upper)) {
            throw new BadRequestException("Invalid province code '" + code + "'");
        }
        return upper;
    }

    /** NTN as FBR DI takes it: 7-digit NTN, or a 13-digit CNIC for an individual. Digits only. */
    public static final String NTN_PATTERN = "^([0-9]{7}|[0-9]{13})$";
    /** CNIC: 13 digits, stored without dashes. */
    public static final String CNIC_PATTERN = "^[0-9]{13}$";
    /** Sales tax registration number: 13 digits, stored without dashes. */
    public static final String STRN_PATTERN = "^[0-9]{13}$";

    public static final String NTN_MESSAGE = "must be 7 digits (NTN) or 13 digits (CNIC)";
    public static final String CNIC_MESSAGE = "must be 13 digits";
    public static final String STRN_MESSAGE = "must be 13 digits";

    /** Removes the dashes and spaces people type in IDs; letters are kept so they fail the check. */
    public static String stripSeparators(final String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        return raw.replaceAll("[\\s-]", "");
    }

    /**
     * Normalizes a tax ID to digits and checks it, returning null when blank. Throws
     * {@link IllegalArgumentException} with a user-facing message when the value does not fit.
     */
    public static String normalize(final String field, final String raw, final String pattern, final String message) {
        final String value = stripSeparators(raw);
        if (value == null) {
            return null;
        }
        if (!value.matches(pattern)) {
            throw new IllegalArgumentException(field + " " + message + ", got '" + raw.trim() + "'");
        }
        return value;
    }

    public static String validateNtn(final String ntn, final boolean required) {
        return validate("NTN", ntn, required, "NTN is required", NTN_PATTERN, NTN_MESSAGE);
    }

    public static String validateStrn(final String strn, final boolean required) {
        return validate("STRN", strn, required, "STRN is required when salesTaxRegistrationStatus is REGISTERED",
                STRN_PATTERN, STRN_MESSAGE);
    }

    public static String validateCnic(final String cnic, final boolean required) {
        return validate("CNIC", cnic, required, "CNIC is required", CNIC_PATTERN, CNIC_MESSAGE);
    }

    private static String validate(final String field, final String raw, final boolean required,
            final String requiredMessage, final String pattern, final String message) {
        final String value;
        try {
            value = normalize(field, raw, pattern, message);
        } catch (final IllegalArgumentException e) {
            throw new BadRequestException(e.getMessage());
        }
        if (value == null && required) {
            throw new BadRequestException(requiredMessage);
        }
        return value;
    }

    public static String validatePctCode(final String pctCode) {
        if (!StringUtils.hasText(pctCode)) {
            throw new BadRequestException("pctCode must not be blank");
        }
        final String trimmed = pctCode.trim();
        final String digits = trimmed.replaceAll("[^0-9]", "");
        if (digits.length() != 8 || !trimmed.matches("^[0-9]{4}\\.?[0-9]{4}$")) {
            throw new BadRequestException("pctCode must be an 8-digit Pakistan Customs Tariff code (e.g. 0902.4010 or 09024010)");
        }
        return trimmed;
    }
}
