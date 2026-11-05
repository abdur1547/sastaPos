package com.sastapos.sasta_pos.report;

import java.io.ByteArrayOutputStream;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.Map;

public final class SalesReportCsvGenerator {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private SalesReportCsvGenerator() {
    }

    public static byte[] generate(final SalesReportDTO report) {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        // UTF-8 Byte Order Mark (BOM) so Excel and spreadsheet tools open without delimiter/character misdetection
        baos.write(0xEF);
        baos.write(0xBB);
        baos.write(0xBF);

        try (PrintWriter writer = new PrintWriter(baos, true, StandardCharsets.UTF_8)) {
            // 1. Store & Document Header (matching PDF report header)
            writer.println(String.join(",", csvCell("Store Name"), csvCell(safe(report.store().name()))));
            writer.println(String.join(",", csvCell("NTN"), csvCell(safe(report.store().ntn())), csvCell("STRN"), csvCell(safe(report.store().strn()))));
            if (report.store().address() != null && !report.store().address().isBlank()) {
                writer.println(String.join(",", csvCell("Address"), csvCell(report.store().address())));
            }
            writer.println(String.join(",", csvCell("Report Title"), csvCell("Sales Report & Register")));
            writer.println(String.join(",", csvCell("Period"), csvCell(report.fromDate() + " to " + report.toDate())));
            writer.println(String.join(",", csvCell("Generated At"), csvCell(report.generatedAt() != null ? report.generatedAt().format(DATE_TIME_FORMATTER) : "")));

            if (report.appliedFilters() != null && !report.appliedFilters().isEmpty()) {
                final StringBuilder sb = new StringBuilder();
                boolean first = true;
                for (final Map.Entry<String, String> entry : report.appliedFilters().entrySet()) {
                    if (!first) {
                        sb.append(" | ");
                    }
                    sb.append(entry.getKey()).append(" = ").append(entry.getValue());
                    first = false;
                }
                writer.println(String.join(",", csvCell("Applied Filters"), csvCell(sb.toString())));
            }
            writer.println();

            // 2. Executive Financial Summary (matching the 5 summary cards from PDF)
            final SalesReportDTO.SalesReportSummaryDTO s = report.summary();
            writer.println(csvCell("--- EXECUTIVE FINANCIAL SUMMARY ---"));
            writer.println(String.join(",",
                    csvCell("Metric"),
                    csvCell("Amount (Rs)"),
                    csvCell("Notes / Details")
            ));
            writer.println(String.join(",",
                    csvCell("Total Sales Amount"),
                    csvCell(formatMoney(s.totalSalesAmount())),
                    csvCell(s.totalSalesCount() + " completed sales")
            ));
            writer.println(String.join(",",
                    csvCell("Cash Collected"),
                    csvCell(formatMoney(s.cashCollected())),
                    csvCell("Physical cash receipts")
            ));
            writer.println(String.join(",",
                    csvCell("Credit Added"),
                    csvCell(formatMoney(s.creditAdded())),
                    csvCell("Customer balance receivables")
            ));
            writer.println(String.join(",",
                    csvCell("Discounts Given"),
                    csvCell(formatMoney(s.totalDiscount())),
                    csvCell("Trade discounts allowed")
            ));
            writer.println(String.join(",",
                    csvCell("Tax Collected"),
                    csvCell(formatMoney(s.totalTax())),
                    csvCell("Sales tax & further tax")
            ));
            writer.println();

            // 3. Sales Register & Line-Item Breakdown Table (18 clearly defined columns)
            writer.println(csvCell("--- SALES REGISTER & LINE-ITEM BREAKDOWN ---"));
            writer.println(String.join(",",
                    csvCell("#"),
                    csvCell("Invoice Number"),
                    csvCell("Date & Time"),
                    csvCell("Customer"),
                    csvCell("Cashier"),
                    csvCell("Sale Type"),
                    csvCell("Product Name"),
                    csvCell("PCT Code"),
                    csvCell("Quantity"),
                    csvCell("Unit Price (Rs)"),
                    csvCell("Discount (Rs)"),
                    csvCell("Tax Rate"),
                    csvCell("Taxable Amount (Rs)"),
                    csvCell("Tax Amount (Rs)"),
                    csvCell("Line Total (Rs)"),
                    csvCell("Invoice Total (Rs)"),
                    csvCell("Paid (Rs)"),
                    csvCell("Remaining (Rs)")
            ));

            if (report.sales().isEmpty()) {
                writer.println(csvCell("No sales recorded for this period."));
            } else {
                for (final SalesReportDTO.SaleReportItemDTO sale : report.sales()) {
                    final String soldAtStr = sale.soldAt() != null ? sale.soldAt().format(DATE_TIME_FORMATTER) : "";
                    final String customerStr = formatCustomer(sale.customerName());
                    final String cashierStr = safe(sale.cashierName());
                    final String saleTypeStr = sale.saleType() != null ? sale.saleType().name() : "DEBIT";

                    if (sale.items().isEmpty()) {
                        writer.println(String.join(",",
                                csvCell(String.valueOf(sale.index())),
                                csvCell(sale.invoiceNumber()),
                                csvCell(soldAtStr),
                                csvCell(customerStr),
                                csvCell(cashierStr),
                                csvCell(saleTypeStr),
                                csvCell("No line items"),
                                csvCell("—"),
                                csvCell("0"),
                                csvCell("0.00"),
                                csvCell("0.00"),
                                csvCell("0%"),
                                csvCell("0.00"),
                                csvCell("0.00"),
                                csvCell("0.00"),
                                csvCell(formatMoney(sale.totalAmount())),
                                csvCell(formatMoney(sale.totalPaid())),
                                csvCell(formatMoney(sale.remaining()))
                        ));
                    } else {
                        boolean first = true;
                        for (final SalesReportDTO.SaleLineItemDTO item : sale.items()) {
                            writer.println(String.join(",",
                                    csvCell(first ? String.valueOf(sale.index()) : ""),
                                    csvCell(sale.invoiceNumber()),
                                    csvCell(soldAtStr),
                                    csvCell(customerStr),
                                    csvCell(cashierStr),
                                    csvCell(saleTypeStr),
                                    csvCell(safe(item.productName())),
                                    csvCell(formatPctCode(item.pctCode())),
                                    csvCell(item.quantity() != null ? item.quantity().toPlainString() : "0"),
                                    csvCell(formatMoney(item.unitPrice())),
                                    csvCell(formatMoney(item.discountAmount())),
                                    csvCell(formatTaxRate(item.taxRate())),
                                    csvCell(formatMoney(item.taxableAmount())),
                                    csvCell(formatMoney(item.taxAmount())),
                                    csvCell(formatMoney(item.lineTotal())),
                                    csvCell(first ? formatMoney(sale.totalAmount()) : ""),
                                    csvCell(first ? formatMoney(sale.totalPaid()) : ""),
                                    csvCell(first ? formatMoney(sale.remaining()) : "")
                            ));
                            first = false;
                        }
                    }
                }
            }

            // 4. Returns & Refunds Table
            if (report.refunds() != null && !report.refunds().isEmpty()) {
                writer.println();
                writer.println(csvCell("--- RETURNS & REFUNDS ---"));
                writer.println(String.join(",",
                        csvCell("Original Invoice"),
                        csvCell("Date & Time"),
                        csvCell("Customer"),
                        csvCell("Reason"),
                        csvCell("Refund Amount (Rs)"),
                        csvCell("Type")
                ));
                for (final SalesReportDTO.RefundReportItemDTO refund : report.refunds()) {
                    final String dt = refund.eventDate() != null ? refund.eventDate().format(DATE_TIME_FORMATTER) : "";
                    writer.println(String.join(",",
                            csvCell(safe(refund.originalInvoiceNumber())),
                            csvCell(dt),
                            csvCell(formatCustomer(refund.customerName())),
                            csvCell(safe(refund.reason())),
                            csvCell(formatMoney(refund.amount())),
                            csvCell(safe(refund.type()))
                    ));
                }
            }

            // 5. Grand Totals (matching PDF Section 6)
            writer.println();
            writer.println(csvCell("--- GRAND TOTALS ---"));
            writer.println(String.join(",", csvCell("Total Sales Count"), csvCell(String.valueOf(s.totalSalesCount()))));
            writer.println(String.join(",", csvCell("Total Items Sold"), csvCell(String.valueOf(s.totalItemsCount()))));
            writer.println(String.join(",", csvCell("Total Taxable Value (Rs)"), csvCell(formatMoney(s.totalTaxableAmount()))));
            writer.println(String.join(",", csvCell("Total Discount (Rs)"), csvCell(formatMoney(s.totalDiscount()))));
            writer.println(String.join(",", csvCell("Total Tax Collected (Rs)"), csvCell(formatMoney(s.totalTax()))));
            writer.println(String.join(",", csvCell("Grand Total Sales (Rs)"), csvCell(formatMoney(s.totalSalesAmount()))));
            writer.println(String.join(",", csvCell("Cash Collected (Rs)"), csvCell(formatMoney(s.cashCollected()))));
            writer.println(String.join(",", csvCell("Bank Collected (Rs)"), csvCell(formatMoney(s.bankCollected()))));
            writer.println(String.join(",", csvCell("Credit Added (Rs)"), csvCell(formatMoney(s.creditAdded()))));
        }
        return baos.toByteArray();
    }

    private static String safe(final String value) {
        return value == null ? "" : value;
    }

    private static String formatCustomer(final String name) {
        if (name == null || name.isBlank()) {
            return "Walk-in Customer";
        }
        return name.trim();
    }

    private static String formatPctCode(final String pctCode) {
        if (pctCode == null || pctCode.isBlank()) {
            return "—";
        }
        return pctCode.trim();
    }

    private static String formatMoney(final BigDecimal amount) {
        if (amount == null) {
            return "0.00";
        }
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String formatTaxRate(final BigDecimal rate) {
        if (rate == null || rate.signum() == 0) {
            return "0%";
        }
        BigDecimal pct = rate;
        if (pct.compareTo(BigDecimal.ONE) <= 0) {
            pct = pct.multiply(BigDecimal.valueOf(100));
        }
        return pct.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%";
    }

    private static String csvCell(final String value) {
        if (value == null) {
            return "\"\"";
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
