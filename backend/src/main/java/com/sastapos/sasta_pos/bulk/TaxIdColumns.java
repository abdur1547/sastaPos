package com.sastapos.sasta_pos.bulk;

import com.sastapos.sasta_pos.util.TaxValidator;
import java.util.Map;

/**
 * Normalizes NTN / CNIC / STRN columns of an uploaded row to digits, rejecting the row when a
 * value does not fit. Only columns present in the row are touched, so patches stay partial.
 */
public final class TaxIdColumns {

    private TaxIdColumns() {
    }

    public static void ntn(final Map<String, Object> values, final String column) {
        apply(values, column, TaxValidator.NTN_PATTERN, TaxValidator.NTN_MESSAGE);
    }

    public static void cnic(final Map<String, Object> values, final String column) {
        apply(values, column, TaxValidator.CNIC_PATTERN, TaxValidator.CNIC_MESSAGE);
    }

    public static void strn(final Map<String, Object> values, final String column) {
        apply(values, column, TaxValidator.STRN_PATTERN, TaxValidator.STRN_MESSAGE);
    }

    /** A REGISTERED party must carry an STRN; checked when the row sets both or on insert. */
    public static void requireStrnWhenRegistered(final Map<String, Object> values, final String statusColumn,
            final String strnColumn, final boolean insert) {
        if (!"REGISTERED".equals(values.get(statusColumn))) {
            return;
        }
        if ((insert || values.containsKey(strnColumn)) && values.get(strnColumn) == null) {
            throw new BulkValidationException(strnColumn + " is required when " + statusColumn + " is REGISTERED");
        }
    }

    private static void apply(final Map<String, Object> values, final String column, final String pattern,
            final String message) {
        if (!values.containsKey(column) || values.get(column) == null) {
            return;
        }
        try {
            values.put(column, TaxValidator.normalize(column, values.get(column).toString(), pattern, message));
        } catch (final IllegalArgumentException e) {
            throw new BulkValidationException(e.getMessage());
        }
    }
}
