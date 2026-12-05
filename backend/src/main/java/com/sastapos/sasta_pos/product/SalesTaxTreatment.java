package com.sastapos.sasta_pos.product;

import com.sastapos.sasta_pos.util.BadRequestException;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The one sales tax treatment of a product ({@link TaxClassification}) and what it means for the
 * rate, the FBR sale type and the fields the product must carry. Shelf prices include tax: the
 * treatment only decides how much of the price is sales tax.
 *
 * <p>Mirrored on the device by {@code frontend/src/app/shared/tax/tax-treatment.ts}; keep
 * both in step.
 */
public final class SalesTaxTreatment {

    /** Standard sales tax rate (Sales Tax Act 1990 s. 3(1)), percent. Also used by 3rd Schedule goods. */
    public static final BigDecimal STANDARD_RATE = new BigDecimal("18.0000");

    private SalesTaxTreatment() {
    }

    /** Sales tax rate in percent (e.g. 18.0000) for a product's treatment. */
    public static BigDecimal ratePercent(final TaxClassification classification, final BigDecimal reducedRate) {
        return switch (orStandard(classification)) {
            case STANDARD_RATED, THIRD_SCHEDULE -> STANDARD_RATE;
            case REDUCED_RATED -> reducedRate == null ? BigDecimal.ZERO.setScale(4)
                    : reducedRate.setScale(4, RoundingMode.HALF_UP);
            case ZERO_RATED, EXEMPT -> BigDecimal.ZERO.setScale(4);
        };
    }

    /** FBR "saleType" (transaction type description, DI API v1.12 annexure). */
    public static String fbrSaleType(final TaxClassification classification) {
        return switch (orStandard(classification)) {
            case STANDARD_RATED -> "Goods at standard rate (default)";
            case THIRD_SCHEDULE -> "3rd Schedule Goods";
            case REDUCED_RATED -> "Goods at Reduced Rate";
            case ZERO_RATED -> "Goods at zero-rate";
            case EXEMPT -> "Exempt goods";
        };
    }

    /** FBR "rate" text: "18%", "17.5%", "0%" or "Exempt". */
    public static String fbrRate(final TaxClassification classification, final BigDecimal ratePercent) {
        if (orStandard(classification) == TaxClassification.EXEMPT) {
            return "Exempt";
        }
        final BigDecimal rate = ratePercent == null ? BigDecimal.ZERO : ratePercent;
        return rate.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%";
    }

    /**
     * Sandbox scenario for a sale to an end consumer by a retailer, by treatment (DI API v1.12 §7):
     * SN026 standard, SN027 3rd Schedule, SN028 reduced; SN007 zero-rated and SN006 exempt.
     */
    public static String retailScenario(final TaxClassification classification) {
        return switch (orStandard(classification)) {
            case STANDARD_RATED -> "SN026";
            case THIRD_SCHEDULE -> "SN027";
            case REDUCED_RATED -> "SN028";
            case ZERO_RATED -> "SN007";
            case EXEMPT -> "SN006";
        };
    }

    /** Rejects a product whose treatment is missing the fields FBR needs for it. */
    public static void validate(final TaxClassification classification, final BigDecimal reducedRate,
            final BigDecimal retailPrice, final String sroScheduleNo, final String sroItemSerialNo) {
        switch (orStandard(classification)) {
            case STANDARD_RATED -> {
            }
            case THIRD_SCHEDULE -> {
                if (retailPrice == null || retailPrice.signum() <= 0) {
                    throw new BadRequestException(
                            "retailPrice (printed retail price) must be greater than zero for 3rd Schedule goods");
                }
            }
            case REDUCED_RATED -> {
                if (reducedRate == null || reducedRate.signum() <= 0 || reducedRate.compareTo(STANDARD_RATE) >= 0) {
                    throw new BadRequestException("salesTaxRate must be greater than 0 and less than "
                            + STANDARD_RATE.stripTrailingZeros().toPlainString() + " for reduced-rate goods");
                }
                requireSro(sroScheduleNo, sroItemSerialNo, "reduced-rate");
            }
            case ZERO_RATED -> requireSro(sroScheduleNo, sroItemSerialNo, "zero-rated");
            case EXEMPT -> requireSro(sroScheduleNo, sroItemSerialNo, "exempt");
        }
    }

    /** Tax basis implied by the treatment: 3rd Schedule goods are taxed on the printed retail price. */
    public static TaxBasis taxBasis(final TaxClassification classification) {
        return orStandard(classification) == TaxClassification.THIRD_SCHEDULE
                ? TaxBasis.RETAIL_PRICE : TaxBasis.TRANSACTION_VALUE;
    }

    private static void requireSro(final String sroScheduleNo, final String sroItemSerialNo, final String label) {
        if (sroScheduleNo == null || sroScheduleNo.isBlank()) {
            throw new BadRequestException("sroScheduleNo is required for " + label + " goods");
        }
        if (sroItemSerialNo == null || sroItemSerialNo.isBlank()) {
            throw new BadRequestException("sroItemSerialNo is required for " + label + " goods");
        }
    }

    private static TaxClassification orStandard(final TaxClassification classification) {
        return classification == null ? TaxClassification.STANDARD_RATED : classification;
    }

}
