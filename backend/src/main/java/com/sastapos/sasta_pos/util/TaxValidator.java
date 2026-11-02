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

    public static String validateNtn(final String ntn, final boolean required) {
        if (!StringUtils.hasText(ntn)) {
            if (required) {
                throw new BadRequestException("ntn must not be blank");
            }
            return null;
        }
        final String trimmed = ntn.trim();
        // Standard Pakistan NTN is 7 numeric digits followed by optional hyphen and 1 check digit (e.g. 1234567-8),
        // or up to 15 digits in corporate/system registrations.
        final String digits = trimmed.replaceAll("[^0-9]", "");
        if (digits.length() < 7 || digits.length() > 15 || !trimmed.matches("^[0-9A-Za-z-]{7,17}$")) {
            throw new BadRequestException("Invalid NTN format '" + ntn + "'. Expected 7-8 numeric digits (e.g. 1234567-8)");
        }
        return trimmed;
    }

    public static String validateStrn(final String strn, final boolean required) {
        if (!StringUtils.hasText(strn)) {
            if (required) {
                throw new BadRequestException("STRN is required when salesTaxRegistrationStatus is REGISTERED");
            }
            return null;
        }
        final String trimmed = strn.trim();
        final String digits = trimmed.replaceAll("[^0-9]", "");
        if (digits.length() < 7 || digits.length() > 15 || !trimmed.matches("^[0-9-]{7,17}$")) {
            throw new BadRequestException("Invalid STRN format '" + strn + "'. Expected 7 to 13 digits (e.g. 9876543-2 or 3277876123456)");
        }
        return trimmed;
    }

    public static String validateCnic(final String cnic, final boolean required) {
        if (!StringUtils.hasText(cnic)) {
            if (required) {
                throw new BadRequestException("CNIC is required for unregistered wholesale buyers");
            }
            return null;
        }
        final String trimmed = cnic.trim();
        final String digits = trimmed.replaceAll("[^0-9]", "");
        if (digits.length() != 13 || !trimmed.matches("^[0-9]{5}-?[0-9]{7}-?[0-9]$|^[0-9]{13}$")) {
            throw new BadRequestException("CNIC must be exactly 13 numeric digits (e.g. 35202-1234567-1 or 3520212345671)");
        }
        return trimmed;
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
