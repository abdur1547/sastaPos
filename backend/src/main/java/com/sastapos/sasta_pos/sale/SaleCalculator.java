package com.sastapos.sasta_pos.sale;

import com.sastapos.sasta_pos.customer.AtlStatus;
import com.sastapos.sasta_pos.customer.BuyerType;
import com.sastapos.sasta_pos.customer.Customer;
import com.sastapos.sasta_pos.payment.PaymentMethod;
import com.sastapos.sasta_pos.product.FedCalculationType;
import com.sastapos.sasta_pos.product.Product;
import com.sastapos.sasta_pos.product.SalesTaxTreatment;
import com.sastapos.sasta_pos.product.TaxBasis;
import com.sastapos.sasta_pos.product.TaxClassification;
import com.sastapos.sasta_pos.sale.dto.CalculateSaleItemRequestDTO;
import com.sastapos.sasta_pos.sale.dto.CreateSaleRequestDTO;
import com.sastapos.sasta_pos.sale.dto.SaleItemRequestDTO;
import com.sastapos.sasta_pos.sale.dto.SalePaymentRequestDTO;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.TaxpayerCategory;
import com.sastapos.sasta_pos.util.BadRequestException;
import com.sastapos.sasta_pos.util.ConflictException;
import com.sastapos.sasta_pos.vendor.TaxRegistrationStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.sastapos.sasta_pos.util.MoneyLimits.MAX_AMOUNT;

/** Pure Pakistan wholesale sale and tax arithmetic; no persistence. */
public final class SaleCalculator {

    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    public static final BigDecimal HUNDRED = new BigDecimal("100");
    public static final BigDecimal FURTHER_TAX_RATE = new BigDecimal("4.0000");
    public static final BigDecimal ST_WHT_RATIO = new BigDecimal("0.20");

    public record CalculationItem(
            UUID productId,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal lineDiscount,
            TaxBasis taxBasis,
            BigDecimal retailPrice,
            BigDecimal itemTotal
    ) {}

    public record Line(
            Product product,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal discountAmount,
            BigDecimal taxableAmount,
            TaxBasis taxBasis,
            BigDecimal retailPrice,
            BigDecimal taxBase,
            BigDecimal salesTaxRate,
            BigDecimal salesTaxAmount,
            BigDecimal furtherTaxRate,
            BigDecimal furtherTaxAmount,
            BigDecimal extraTaxRate,
            BigDecimal extraTaxAmount,
            BigDecimal fedRate,
            BigDecimal fedAmount,
            BigDecimal salesTaxWithheldRate,
            BigDecimal salesTaxWithheldAmount,
            BigDecimal incomeTaxWithheldRate,
            BigDecimal incomeTaxWithheldAmount,
            BigDecimal totalTaxAmount,
            BigDecimal lineTotal,
            TaxPricingMode taxPricingMode,
            BigDecimal lineSubtotal,
            BigDecimal fbrQuantity,
            String taxDetailsJson
    ) {
        public BigDecimal taxRate() {
            return salesTaxRate;
        }

        public BigDecimal taxable() {
            return taxableAmount;
        }

        public BigDecimal tax() {
            return salesTaxAmount;
        }
    }

    public record Totals(
            List<Line> lines,
            TaxPricingMode taxPricingMode,
            BigDecimal subtotal,
            BigDecimal discount,
            BigDecimal taxable,
            BigDecimal salesTax,
            BigDecimal furtherTax,
            BigDecimal extraTax,
            BigDecimal fed,
            BigDecimal salesTaxWithheld,
            BigDecimal incomeTaxWithheld,
            BigDecimal total,
            BigDecimal netPayable,
            BigDecimal paid,
            String customerRegistrationStatus,
            boolean furtherTaxApplies
    ) {
        public BigDecimal tax() {
            return salesTax;
        }
    }

    private SaleCalculator() {
    }

    public static Totals computeTotals(final CreateSaleRequestDTO request, final List<SaleItemRequestDTO> items,
            final List<SalePaymentRequestDTO> payments, final Map<UUID, Product> products,
            final Store store, final Customer customer) {
        final List<CalculationItem> calcItems = items.stream().map(i -> new CalculationItem(
                i.getProductId(),
                i.getQuantity(),
                i.getUnitPrice(),
                i.getLineDiscount(),
                i.getTaxBasis(),
                i.getRetailPrice(),
                i.getItemTotal()
        )).toList();
        final TaxPricingMode mode = request.getTaxPricingMode() != null ? request.getTaxPricingMode() : TaxPricingMode.TAX_INCLUSIVE;
        return calculate(mode, request.getDiscount(), calcItems, payments, products, store, customer);
    }

    public static Totals calculate(final TaxPricingMode pricingMode, final BigDecimal invoiceDiscount,
            final List<CalculateSaleItemRequestDTO> items, final Map<UUID, Product> products,
            final Store store, final Customer customer) {
        final List<CalculationItem> calcItems = items.stream().map(i -> new CalculationItem(
                i.getProductId(),
                i.getQuantity(),
                i.getUnitPrice(),
                i.getLineDiscount(),
                i.getTaxBasis(),
                i.getRetailPrice(),
                null
        )).toList();
        return calculate(pricingMode, invoiceDiscount, calcItems, List.of(), products, store, customer);
    }

    private static Totals calculate(final TaxPricingMode pricingMode, final BigDecimal rawInvoiceDiscount,
            final List<CalculationItem> items, final List<SalePaymentRequestDTO> payments,
            final Map<UUID, Product> products, final Store store, final Customer customer) {

        // Shelf prices include tax (Phase 2): inclusive unless a caller explicitly asks otherwise.
        final TaxPricingMode mode = pricingMode != null ? pricingMode : TaxPricingMode.TAX_INCLUSIVE;
        final boolean isStoreRegistered = store != null
                && store.getSalesTaxRegistrationStatus() == TaxRegistrationStatus.REGISTERED;

        // 1. Initial line subtotal & price normalization
        final int n = items.size();
        final List<BigDecimal> quantities = new ArrayList<>(n);
        final List<BigDecimal> exclusiveUnitPrices = new ArrayList<>(n);
        final List<BigDecimal> lineSubtotals = new ArrayList<>(n);
        final List<BigDecimal> lineDiscounts = new ArrayList<>(n);
        final List<BigDecimal> netLineValues = new ArrayList<>(n);
        final List<BigDecimal> salesTaxRates = new ArrayList<>(n);

        BigDecimal subtotal = ZERO;

        for (final CalculationItem item : items) {
            final Product product = products.get(item.productId());
            if (product == null) {
                throw new BadRequestException("Product not found: " + item.productId());
            }

            final BigDecimal quantity = item.quantity().setScale(2, RoundingMode.HALF_UP);
            if (quantity.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BadRequestException("quantity of product '" + product.getName() + "' must be greater than zero");
            }
            if (product.getUnitsOfMeasure() != null
                    && !Boolean.TRUE.equals(product.getUnitsOfMeasure().getAllowsFraction())
                    && quantity.stripTrailingZeros().scale() > 0) {
                throw new BadRequestException("quantity of product '" + product.getName()
                        + "' must be a whole number for unit of measure '"
                        + product.getUnitsOfMeasure().getName() + "'");
            }

            // Sales tax rate r determination for this product
            final BigDecimal r = determineSalesTaxRate(isStoreRegistered, product);
            salesTaxRates.add(r);

            final BigDecimal quotedUnitPrice = item.unitPrice() != null ? item.unitPrice() : product.getUnitPrice();
            final BigDecimal exclusiveUnitPrice;
            final BigDecimal lineSubtotal;

            if (mode == TaxPricingMode.TAX_INCLUSIVE) {
                // The shelf price is what the customer pays; tax is taken out of it per line below,
                // after discounts, exactly like the device (sale-calculator.ts).
                exclusiveUnitPrice = quotedUnitPrice.setScale(2, RoundingMode.HALF_UP);
                lineSubtotal = quotedUnitPrice.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
            } else {
                exclusiveUnitPrice = quotedUnitPrice.setScale(2, RoundingMode.HALF_UP);
                lineSubtotal = exclusiveUnitPrice.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
            }

            if (lineSubtotal.compareTo(MAX_AMOUNT) > 0) {
                throw new BadRequestException("Line total of product '" + product.getName() + "' is too large");
            }

            // Validate itemTotal against quoted price if provided
            if (item.itemTotal() != null) {
                final BigDecimal expectedItemTotal = quotedUnitPrice.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
                if (expectedItemTotal.compareTo(item.itemTotal().setScale(2, RoundingMode.HALF_UP)) != 0) {
                    throw new BadRequestException("itemTotal of product '" + product.getName() + "' must be "
                            + expectedItemTotal.toPlainString() + " (unitPrice " + quotedUnitPrice.toPlainString() + " x quantity "
                            + quantity.toPlainString() + ") but was " + item.itemTotal().toPlainString());
                }
            }

            final BigDecimal lineDiscount = item.lineDiscount() != null
                    ? item.lineDiscount().setScale(2, RoundingMode.HALF_UP)
                    : ZERO;
            if (lineDiscount.signum() < 0) {
                throw new BadRequestException("lineDiscount of product '" + product.getName() + "' cannot be negative");
            }
            if (lineDiscount.compareTo(lineSubtotal) > 0) {
                throw new BadRequestException("lineDiscount of product '" + product.getName()
                        + "' cannot exceed line subtotal (" + lineSubtotal.toPlainString() + ")");
            }

            final BigDecimal netLineValue = lineSubtotal.subtract(lineDiscount);

            quantities.add(quantity);
            exclusiveUnitPrices.add(exclusiveUnitPrice);
            lineSubtotals.add(lineSubtotal);
            lineDiscounts.add(lineDiscount);
            netLineValues.add(netLineValue);

            subtotal = subtotal.add(lineSubtotal);
        }

        // 2. Invoice-level discount proportional allocation with stable remainder absorption
        final BigDecimal invoiceDiscount = rawInvoiceDiscount == null ? ZERO : rawInvoiceDiscount.setScale(2, RoundingMode.HALF_UP);
        if (invoiceDiscount.signum() < 0) {
            throw new BadRequestException("discount cannot be negative");
        }
        final BigDecimal totalLineDiscounts = lineDiscounts.stream().reduce(ZERO, BigDecimal::add);
        final BigDecimal totalDiscount = invoiceDiscount.add(totalLineDiscounts);
        if (totalDiscount.compareTo(subtotal) > 0) {
            throw new BadRequestException("discount (" + totalDiscount.toPlainString()
                    + ") cannot exceed the subtotal (" + subtotal.toPlainString() + ")");
        }

        final BigDecimal sumNetLineValue = netLineValues.stream().reduce(ZERO, BigDecimal::add);
        final List<BigDecimal> allocatedDiscounts = new ArrayList<>(n);
        if (invoiceDiscount.signum() == 0 || sumNetLineValue.signum() == 0) {
            for (int i = 0; i < n; i++) {
                allocatedDiscounts.add(ZERO);
            }
        } else {
            BigDecimal accumulated = ZERO;
            for (int i = 0; i < n - 1; i++) {
                // Truncated, remainder on the last line: same split as the device's allocateDiscount.
                final BigDecimal alloc = invoiceDiscount.multiply(netLineValues.get(i))
                        .divide(sumNetLineValue, 2, RoundingMode.DOWN);
                allocatedDiscounts.add(alloc);
                accumulated = accumulated.add(alloc);
            }
            allocatedDiscounts.add(invoiceDiscount.subtract(accumulated));
        }

        // 3. Line-by-line tax components
        final List<Line> lines = new ArrayList<>(n);
        BigDecimal taxableAmountSum = ZERO;
        BigDecimal salesTaxSum = ZERO;
        BigDecimal furtherTaxSum = ZERO;
        BigDecimal extraTaxSum = ZERO;
        BigDecimal fedSum = ZERO;
        BigDecimal salesTaxWithheldSum = ZERO;
        BigDecimal incomeTaxWithheldSum = ZERO;

        final boolean customerUnregistered = (customer == null
                || customer.getSalesTaxRegistrationStatus() == TaxRegistrationStatus.UNREGISTERED);
        final boolean notEndConsumer = (customer == null || customer.getBuyerType() != BuyerType.END_CONSUMER);
        final boolean isWhtAgent = customer != null && Boolean.TRUE.equals(customer.getIsWithholdingAgent());

        for (int i = 0; i < n; i++) {
            final CalculationItem item = items.get(i);
            final Product product = products.get(item.productId());
            final BigDecimal quantity = quantities.get(i);
            final BigDecimal exclusiveUnitPrice = exclusiveUnitPrices.get(i);
            final BigDecimal lineSubtotal = lineSubtotals.get(i);
            final BigDecimal itemDiscountAmount = lineDiscounts.get(i).add(allocatedDiscounts.get(i));
            final BigDecimal netLineAmount = lineSubtotal.subtract(itemDiscountAmount);

            // Third Schedule goods are taxed on the printed retail price
            final TaxBasis taxBasis = item.taxBasis() != null ? item.taxBasis()
                    : SalesTaxTreatment.taxBasis(product.getTaxClassification());
            final BigDecimal retailPrice = item.retailPrice() != null ? item.retailPrice() : product.getRetailPrice();
            final BigDecimal taxBase;
            if (taxBasis == TaxBasis.RETAIL_PRICE) {
                if (retailPrice == null || retailPrice.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new BadRequestException("retailPrice must be greater than zero when taxBasis is RETAIL_PRICE");
                }
                taxBase = retailPrice.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
            } else {
                taxBase = netLineAmount;
            }

            // FED is charged by manufacturers/importers; a retailer's tax-inclusive shelf price never adds it.
            final boolean fedApplicable = mode == TaxPricingMode.TAX_EXCLUSIVE
                    && Boolean.TRUE.equals(product.getFedApplicable());
            final BigDecimal fedRate = (fedApplicable && product.getFedRate() != null)
                    ? product.getFedRate().setScale(4, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(4);
            BigDecimal fedAmount = ZERO;
            if (fedApplicable && fedRate.signum() > 0) {
                BigDecimal fedBase = taxBase;
                if (product.getFedCalculationType() == FedCalculationType.PERCENTAGE_OF_RETAIL_PRICE && retailPrice != null) {
                    fedBase = retailPrice.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
                }
                fedAmount = fedBase.multiply(fedRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            }

            final BigDecimal salesTaxRate = salesTaxRates.get(i);
            final BigDecimal salesTaxAmount;
            final BigDecimal taxableAmount;
            if (mode == TaxPricingMode.TAX_INCLUSIVE) {
                // Tax is inside the amount paid (or inside the printed retail price for 3rd Schedule goods).
                salesTaxAmount = includedTax(taxBase, salesTaxRate);
                taxableAmount = netLineAmount.subtract(salesTaxAmount);
                if (taxableAmount.signum() < 0) {
                    throw new BadRequestException("Discount on '" + product.getName()
                            + "' leaves less than the sales tax on its printed retail price");
                }
            } else {
                // Duty mode compounding into sales tax base
                final BigDecimal stTaxBase = taxBase.add(fedAmount);
                salesTaxAmount = stTaxBase.multiply(salesTaxRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
                taxableAmount = netLineAmount;
            }

            // Further Tax
            final boolean notThirdScheduleOrExemptOrZero = (taxBasis != TaxBasis.RETAIL_PRICE
                    && product.getTaxClassification() != TaxClassification.THIRD_SCHEDULE
                    && product.getTaxClassification() != TaxClassification.EXEMPT
                    && product.getTaxClassification() != TaxClassification.ZERO_RATED);

            // Like FED, further tax is never added on top of a tax-inclusive shelf price: retail sales to
            // end consumers (FBR SN026-SN028) carry none.
            final boolean furtherTaxAppliesToLine = mode == TaxPricingMode.TAX_EXCLUSIVE
                    && isStoreRegistered
                    && customerUnregistered
                    && notThirdScheduleOrExemptOrZero
                    && notEndConsumer;

            final BigDecimal furtherTaxRate = furtherTaxAppliesToLine
                    ? FURTHER_TAX_RATE
                    : BigDecimal.ZERO.setScale(4);
            final BigDecimal furtherTaxAmount = furtherTaxAppliesToLine
                    ? taxableAmount.multiply(furtherTaxRate).divide(HUNDRED, 2, RoundingMode.HALF_UP)
                    : ZERO;

            // Extra Tax
            final BigDecimal extraTaxRate = BigDecimal.ZERO.setScale(4);
            final BigDecimal extraTaxAmount = ZERO;

            // Total tax & line total
            final BigDecimal totalTaxAmount = salesTaxAmount.add(furtherTaxAmount).add(extraTaxAmount).add(fedAmount);
            final BigDecimal lineTotal = taxableAmount.add(totalTaxAmount);

            // Withholding Taxes
            BigDecimal salesTaxWithheldRate = BigDecimal.ZERO.setScale(4);
            BigDecimal salesTaxWithheldAmount = ZERO;
            BigDecimal incomeTaxWithheldRate = BigDecimal.ZERO.setScale(4);
            BigDecimal incomeTaxWithheldAmount = ZERO;

            if (isWhtAgent) {
                if (salesTaxAmount.signum() > 0) {
                    salesTaxWithheldRate = new BigDecimal("20.0000");
                    salesTaxWithheldAmount = salesTaxAmount.multiply(ST_WHT_RATIO).setScale(2, RoundingMode.HALF_UP);
                }

                final boolean isCompany = store != null && store.getTaxpayerCategory() == TaxpayerCategory.COMPANY;
                final boolean isAtl = customer.getAtlStatus() == AtlStatus.ACTIVE;
                final BigDecimal itRate;
                if (isCompany) {
                    itRate = isAtl ? new BigDecimal("5.0000") : new BigDecimal("10.0000");
                } else {
                    itRate = isAtl ? new BigDecimal("5.5000") : new BigDecimal("11.0000");
                }
                incomeTaxWithheldRate = itRate;
                incomeTaxWithheldAmount = taxableAmount.multiply(itRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            }

            // Every unit is an FBR unit, so the FBR quantity is the sold quantity.
            final BigDecimal fbrQuantity = quantity.setScale(4, RoundingMode.HALF_UP);

            final String taxDetailsJson = createTaxDetailsJson(taxBasis, taxBase, salesTaxRate, salesTaxAmount,
                    furtherTaxRate, furtherTaxAmount, extraTaxRate, extraTaxAmount, fedRate, fedAmount,
                    salesTaxWithheldRate, salesTaxWithheldAmount, incomeTaxWithheldRate, incomeTaxWithheldAmount,
                    totalTaxAmount);

            lines.add(new Line(
                    product, quantity, exclusiveUnitPrice, itemDiscountAmount, taxableAmount,
                    taxBasis, retailPrice, taxBase, salesTaxRate, salesTaxAmount,
                    furtherTaxRate, furtherTaxAmount, extraTaxRate, extraTaxAmount,
                    fedRate, fedAmount, salesTaxWithheldRate, salesTaxWithheldAmount,
                    incomeTaxWithheldRate, incomeTaxWithheldAmount, totalTaxAmount,
                    lineTotal, mode, lineSubtotal, fbrQuantity, taxDetailsJson
            ));

            taxableAmountSum = taxableAmountSum.add(taxableAmount);
            salesTaxSum = salesTaxSum.add(salesTaxAmount);
            furtherTaxSum = furtherTaxSum.add(furtherTaxAmount);
            extraTaxSum = extraTaxSum.add(extraTaxAmount);
            fedSum = fedSum.add(fedAmount);
            salesTaxWithheldSum = salesTaxWithheldSum.add(salesTaxWithheldAmount);
            incomeTaxWithheldSum = incomeTaxWithheldSum.add(incomeTaxWithheldAmount);
        }

        final BigDecimal totalAmount = taxableAmountSum.add(salesTaxSum).add(furtherTaxSum).add(extraTaxSum).add(fedSum);
        if (totalAmount.compareTo(MAX_AMOUNT) > 0) {
            throw new BadRequestException("Sale total is too large");
        }

        final BigDecimal netPayableAmount = totalAmount.subtract(salesTaxWithheldSum).subtract(incomeTaxWithheldSum);

        BigDecimal paid = ZERO;
        for (final SalePaymentRequestDTO payment : payments) {
            if (payment.getMethod() == PaymentMethod.CREDIT) {
                throw new BadRequestException("payments[].method must be CASH or BANK; CREDIT is derived by the backend");
            }
            paid = paid.add(payment.getAmount().setScale(2, RoundingMode.HALF_UP));
        }

        final String customerStatus = customer != null
                ? customer.getSalesTaxRegistrationStatus().name()
                : TaxRegistrationStatus.UNREGISTERED.name();
        final boolean furtherTaxApplies = furtherTaxSum.compareTo(BigDecimal.ZERO) > 0;

        return new Totals(
                lines, mode, subtotal, totalDiscount, taxableAmountSum,
                salesTaxSum, furtherTaxSum, extraTaxSum, fedSum,
                salesTaxWithheldSum, incomeTaxWithheldSum,
                totalAmount, netPayableAmount, paid, customerStatus, furtherTaxApplies
        );
    }

    private static BigDecimal determineSalesTaxRate(final boolean isStoreRegistered, final Product product) {
        if (!isStoreRegistered) {
            return BigDecimal.ZERO.setScale(4);
        }
        return SalesTaxTreatment.ratePercent(product.getTaxClassification(), product.getSalesTaxRate());
    }

    /** Sales tax contained in a tax-inclusive amount: amount - amount x 100 / (100 + rate), half-up. */
    static BigDecimal includedTax(final BigDecimal inclusiveAmount, final BigDecimal ratePercent) {
        if (ratePercent.signum() <= 0) {
            return ZERO;
        }
        final BigDecimal value = inclusiveAmount.multiply(HUNDRED)
                .divide(HUNDRED.add(ratePercent), 2, RoundingMode.HALF_UP);
        return inclusiveAmount.setScale(2, RoundingMode.HALF_UP).subtract(value);
    }

    private static String createTaxDetailsJson(final TaxBasis taxBasis, final BigDecimal taxBase,
            final BigDecimal salesTaxRate, final BigDecimal salesTaxAmount,
            final BigDecimal furtherTaxRate, final BigDecimal furtherTaxAmount,
            final BigDecimal extraTaxRate, final BigDecimal extraTaxAmount,
            final BigDecimal fedRate, final BigDecimal fedAmount,
            final BigDecimal salesTaxWithheldRate, final BigDecimal salesTaxWithheldAmount,
            final BigDecimal incomeTaxWithheldRate, final BigDecimal incomeTaxWithheldAmount,
            final BigDecimal totalTaxAmount) {
        return """
                {"taxBasis":"%s","taxBase":%s,"salesTaxRate":%s,"salesTaxAmount":%s,"furtherTaxRate":%s,"furtherTaxAmount":%s,"extraTaxRate":%s,"extraTaxAmount":%s,"fedRate":%s,"fedAmount":%s,"salesTaxWithheldRate":%s,"salesTaxWithheldAmount":%s,"incomeTaxWithheldRate":%s,"incomeTaxWithheldAmount":%s,"totalTaxAmount":%s}"""
                .formatted(
                        taxBasis != null ? taxBasis.name() : "TRANSACTION_VALUE",
                        taxBase.toPlainString(),
                        salesTaxRate.toPlainString(),
                        salesTaxAmount.toPlainString(),
                        furtherTaxRate.toPlainString(),
                        furtherTaxAmount.toPlainString(),
                        extraTaxRate.toPlainString(),
                        extraTaxAmount.toPlainString(),
                        fedRate.toPlainString(),
                        fedAmount.toPlainString(),
                        salesTaxWithheldRate.toPlainString(),
                        salesTaxWithheldAmount.toPlainString(),
                        incomeTaxWithheldRate.toPlainString(),
                        incomeTaxWithheldAmount.toPlainString(),
                        totalTaxAmount.toPlainString()
                );
    }

    public static void validateAgainstClient(final CreateSaleRequestDTO request, final Totals totals,
            final boolean completing) {
        if (request.getTotalPrice().setScale(2, RoundingMode.HALF_UP).compareTo(totals.total()) != 0) {
            throw new BadRequestException("totalPrice must be " + totals.total().toPlainString()
                    + " (taxable + tax) but was " + request.getTotalPrice().toPlainString());
        }
        if (request.getNetPayable() != null
                && request.getNetPayable().setScale(2, RoundingMode.HALF_UP).compareTo(totals.netPayable()) != 0) {
            throw new BadRequestException("netPayable must be " + totals.netPayable().toPlainString()
                    + " but was " + request.getNetPayable().toPlainString());
        }
        if (request.getTotalPaidPrice().setScale(2, RoundingMode.HALF_UP).compareTo(totals.paid()) != 0) {
            throw new BadRequestException("totalPaidPrice must equal the sum of payments ("
                    + totals.paid().toPlainString() + ") but was " + request.getTotalPaidPrice().toPlainString());
        }
        final int isExceeding = totals.paid().compareTo(totals.netPayable());
        if (isExceeding > 0) {
            throw new BadRequestException("Payments (" + totals.paid().toPlainString()
                    + ") cannot exceed the net payable (" + totals.netPayable().toPlainString() + ")");
        }
        if (completing && request.getSaleType() == SaleType.DEBIT && isExceeding != 0) {
            throw new BadRequestException("A DEBIT sale must be fully paid: payments are "
                    + totals.paid().toPlainString() + " but the net payable is " + totals.netPayable().toPlainString());
        }
    }

    public static void requireStock(final List<Line> lines) {
        for (final Line line : lines) {
            final BigDecimal available = line.product().getStockQuantity();
            if (available.compareTo(line.quantity()) < 0) {
                throw new ConflictException("Insufficient stock for product '" + line.product().getName()
                        + "' (" + line.product().getId() + "): available " + available.toPlainString()
                        + ", requested " + line.quantity().toPlainString());
            }
        }
    }
}
