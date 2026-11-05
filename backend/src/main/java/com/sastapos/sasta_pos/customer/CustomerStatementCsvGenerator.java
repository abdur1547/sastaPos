package com.sastapos.sasta_pos.customer;

import com.sastapos.sasta_pos.customer.dto.CustomerStatementDTO;
import java.io.ByteArrayOutputStream;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;

public final class CustomerStatementCsvGenerator {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private CustomerStatementCsvGenerator() {
    }

    public static byte[] generate(final CustomerStatementDTO statement) {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        // UTF-8 BOM
        baos.write(0xEF);
        baos.write(0xBB);
        baos.write(0xBF);

        try (PrintWriter writer = new PrintWriter(baos, true, StandardCharsets.UTF_8)) {
            // 1. Header / Store Info
            writer.println(String.join(",", csvCell("Store Name"), csvCell(safe(statement.store().name()))));
            writer.println(String.join(",", csvCell("NTN"), csvCell(safe(statement.store().ntn())), csvCell("STRN"), csvCell(safe(statement.store().strn()))));
            if (statement.store().address() != null && !statement.store().address().isBlank()) {
                writer.println(String.join(",", csvCell("Address"), csvCell(statement.store().address())));
            }
            writer.println();

            // 2. Customer Info & Period
            writer.println(csvCell("--- CUSTOMER ACCOUNT STATEMENT ---"));
            writer.println(String.join(",", csvCell("Customer Name"), csvCell(safe(statement.customer().name()))));
            if (statement.customer().phoneNumber() != null && !statement.customer().phoneNumber().isBlank()) {
                writer.println(String.join(",", csvCell("Phone"), csvCell(statement.customer().phoneNumber())));
            }
            if (statement.customer().ntn() != null && !statement.customer().ntn().isBlank()) {
                writer.println(String.join(",", csvCell("NTN"), csvCell(statement.customer().ntn())));
            }
            final String fromStr = statement.fromDate() != null ? statement.fromDate().format(DATE_TIME_FORMATTER) : "All Time";
            final String toStr = statement.toDate() != null ? statement.toDate().format(DATE_TIME_FORMATTER) : "Present";
            writer.println(String.join(",", csvCell("Period"), csvCell(fromStr + " to " + toStr)));
            writer.println(String.join(",", csvCell("Generated At"), csvCell(statement.generatedAt() != null ? statement.generatedAt().format(DATE_TIME_FORMATTER) : "")));
            writer.println();

            // 3. Balance Summary Callout
            final CustomerStatementDTO.StatementSummaryDTO sum = statement.summary();
            writer.println(csvCell("--- ACCOUNT BALANCE SUMMARY ---"));
            writer.println(String.join(",", csvCell("Account Status"), csvCell(safe(sum.balanceCallout()))));
            writer.println(String.join(",", csvCell("Opening Balance (Rs)"), csvCell(formatMoney(sum.openingBalance()))));
            writer.println(String.join(",", csvCell("Total Debits / Charges (Rs)"), csvCell(formatMoney(sum.totalDebits()))));
            writer.println(String.join(",", csvCell("Total Credits / Payments (Rs)"), csvCell(formatMoney(sum.totalCredits()))));
            writer.println(String.join(",", csvCell("Closing Balance (Rs)"), csvCell(formatMoney(sum.closingBalance()))));
            writer.println();

            // 4. Statement Transactions Table
            writer.println(csvCell("--- CHRONOLOGICAL STATEMENT TRANSACTIONS ---"));
            writer.println(String.join(",",
                    csvCell("Date & Time"),
                    csvCell("Transaction Type"),
                    csvCell("Reference #"),
                    csvCell("Description"),
                    csvCell("Debit (Rs)"),
                    csvCell("Credit (Rs)"),
                    csvCell("Running Balance (Rs)"),
                    csvCell("Status")
            ));

            if (statement.entries().isEmpty()) {
                writer.println(csvCell("No ledger transactions found for this period."));
            } else {
                for (final CustomerStatementDTO.StatementEntryDTO entry : statement.entries()) {
                    final String occurredAt = entry.occurredAt() != null ? entry.occurredAt().format(DATE_TIME_FORMATTER) : "";
                    writer.println(String.join(",",
                            csvCell(occurredAt),
                            csvCell(entry.type() != null ? entry.type().name() : ""),
                            csvCell(safe(entry.referenceNumber())),
                            csvCell(safe(entry.description())),
                            csvCell(entry.debit() != null ? formatMoney(entry.debit()) : ""),
                            csvCell(entry.credit() != null ? formatMoney(entry.credit()) : ""),
                            csvCell(entry.runningBalance() != null ? formatMoney(entry.runningBalance()) : ""),
                            csvCell(Boolean.TRUE.equals(entry.voided()) ? "VOIDED" : "POSTED")
                    ));
                }
            }
        }
        return baos.toByteArray();
    }

    private static String safe(final String value) {
        return value == null ? "" : value;
    }

    private static String formatMoney(final BigDecimal amount) {
        if (amount == null) {
            return "0.00";
        }
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String csvCell(final String value) {
        if (value == null) {
            return "\"\"";
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
