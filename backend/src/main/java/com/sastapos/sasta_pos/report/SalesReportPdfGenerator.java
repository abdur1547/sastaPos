package com.sastapos.sasta_pos.report;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.Map;

public final class SalesReportPdfGenerator {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final Color COLOR_PRIMARY = new Color(20, 184, 166);
    private static final Color COLOR_DARK = new Color(21, 32, 51);
    private static final Color COLOR_MUTED = new Color(100, 116, 139);
    private static final Color COLOR_BG_HEADER = new Color(241, 245, 249);
    private static final Color COLOR_BG_ROW_ALT = new Color(248, 250, 252);
    private static final Color COLOR_BORDER = new Color(226, 232, 240);

    private static final Font FONT_TITLE = new Font(Font.HELVETICA, 16, Font.BOLD, COLOR_DARK);
    private static final Font FONT_SUBTITLE = new Font(Font.HELVETICA, 10, Font.NORMAL, COLOR_MUTED);
    private static final Font FONT_HEADER_BOLD = new Font(Font.HELVETICA, 9, Font.BOLD, COLOR_DARK);
    private static final Font FONT_CELL = new Font(Font.HELVETICA, 8, Font.NORMAL, COLOR_DARK);
    private static final Font FONT_CELL_BOLD = new Font(Font.HELVETICA, 8, Font.BOLD, COLOR_DARK);
    private static final Font FONT_CELL_MUTED = new Font(Font.HELVETICA, 8, Font.NORMAL, COLOR_MUTED);
    private static final Font FONT_SUMMARY_LABEL = new Font(Font.HELVETICA, 7, Font.BOLD, COLOR_MUTED);
    private static final Font FONT_SUMMARY_VAL = new Font(Font.HELVETICA, 11, Font.BOLD, COLOR_DARK);

    private SalesReportPdfGenerator() {
    }

    public static byte[] generate(final SalesReportDTO report) {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        final Document document = new Document(PageSize.A4.rotate(), 24, 24, 24, 24);

        try {
            PdfWriter.getInstance(document, baos);
            document.open();

            // 1. Header & Store Info
            final PdfPTable headerTable = new PdfPTable(2);
            headerTable.setWidthPercentage(100);
            headerTable.setWidths(new float[]{60, 40});

            final PdfPCell storeCell = new PdfPCell();
            storeCell.setBorder(Rectangle.NO_BORDER);
            storeCell.addElement(new Paragraph(report.store().name(), FONT_TITLE));
            final String ntnStr = "NTN: " + safe(report.store().ntn()) + (report.store().strn() != null && !report.store().strn().isBlank() ? " | STRN: " + report.store().strn() : "");
            storeCell.addElement(new Paragraph(ntnStr, FONT_SUBTITLE));
            if (report.store().address() != null && !report.store().address().isBlank()) {
                storeCell.addElement(new Paragraph(report.store().address(), FONT_SUBTITLE));
            }
            headerTable.addCell(storeCell);

            final PdfPCell metaCell = new PdfPCell();
            metaCell.setBorder(Rectangle.NO_BORDER);
            metaCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
            final Paragraph pReportTitle = new Paragraph("SALES REPORT", new Font(Font.HELVETICA, 14, Font.BOLD, COLOR_PRIMARY));
            pReportTitle.setAlignment(Element.ALIGN_RIGHT);
            metaCell.addElement(pReportTitle);
            final Paragraph pPeriod = new Paragraph("Period: " + report.fromDate() + " to " + report.toDate(), FONT_SUBTITLE);
            pPeriod.setAlignment(Element.ALIGN_RIGHT);
            metaCell.addElement(pPeriod);
            final Paragraph pGen = new Paragraph("Generated: " + (report.generatedAt() != null ? report.generatedAt().format(DATE_TIME_FORMATTER) : ""), FONT_CELL_MUTED);
            pGen.setAlignment(Element.ALIGN_RIGHT);
            metaCell.addElement(pGen);
            headerTable.addCell(metaCell);

            document.add(headerTable);
            document.add(new Paragraph(" "));

            // 2. Applied Filters (if any)
            if (report.appliedFilters() != null && !report.appliedFilters().isEmpty()) {
                final PdfPTable filterTable = new PdfPTable(1);
                filterTable.setWidthPercentage(100);
                final StringBuilder sb = new StringBuilder("Applied Filters: ");
                boolean first = true;
                for (final Map.Entry<String, String> entry : report.appliedFilters().entrySet()) {
                    if (!first) {
                        sb.append(" | ");
                    }
                    sb.append(entry.getKey()).append(": ").append(entry.getValue());
                    first = false;
                }
                final PdfPCell filterCell = new PdfPCell(new Phrase(sb.toString(), FONT_CELL_MUTED));
                filterCell.setBackgroundColor(COLOR_BG_ROW_ALT);
                filterCell.setBorderColor(COLOR_BORDER);
                filterCell.setPadding(6);
                filterTable.addCell(filterCell);
                document.add(filterTable);
                document.add(new Paragraph(" "));
            }

            // 3. Summary Cards
            final SalesReportDTO.SalesReportSummaryDTO s = report.summary();
            final PdfPTable summaryTable = new PdfPTable(5);
            summaryTable.setWidthPercentage(100);
            summaryTable.setWidths(new float[]{20, 20, 20, 20, 20});

            addSummaryCard(summaryTable, "TOTAL SALES", "Rs " + formatMoney(s.totalSalesAmount()), s.totalSalesCount() + " sales");
            addSummaryCard(summaryTable, "CASH COLLECTED", "Rs " + formatMoney(s.cashCollected()), "Cash receipts");
            addSummaryCard(summaryTable, "CREDIT ADDED", "Rs " + formatMoney(s.creditAdded()), "Receivables");
            addSummaryCard(summaryTable, "DISCOUNTS GIVEN", "Rs " + formatMoney(s.totalDiscount()), "Trade discounts");
            addSummaryCard(summaryTable, "TAX COLLECTED", "Rs " + formatMoney(s.totalTax()), "Sales tax & further");

            document.add(summaryTable);
            document.add(new Paragraph(" "));

            // 4. Sales Table
            final PdfPTable salesTable = new PdfPTable(8);
            salesTable.setWidthPercentage(100);
            salesTable.setWidths(new float[]{5, 15, 15, 20, 15, 10, 10, 10});

            // Header row
            addTableHeader(salesTable, "#", Element.ALIGN_CENTER);
            addTableHeader(salesTable, "Invoice Number", Element.ALIGN_LEFT);
            addTableHeader(salesTable, "Date & Time", Element.ALIGN_LEFT);
            addTableHeader(salesTable, "Customer", Element.ALIGN_LEFT);
            addTableHeader(salesTable, "Cashier", Element.ALIGN_LEFT);
            addTableHeader(salesTable, "Total", Element.ALIGN_RIGHT);
            addTableHeader(salesTable, "Paid", Element.ALIGN_RIGHT);
            addTableHeader(salesTable, "Remaining", Element.ALIGN_RIGHT);

            if (report.sales().isEmpty()) {
                final PdfPCell emptyCell = new PdfPCell(new Phrase("No sales recorded for this period.", FONT_CELL_MUTED));
                emptyCell.setColspan(8);
                emptyCell.setPadding(12);
                emptyCell.setHorizontalAlignment(Element.ALIGN_CENTER);
                emptyCell.setBorderColor(COLOR_BORDER);
                salesTable.addCell(emptyCell);
            } else {
                for (final SalesReportDTO.SaleReportItemDTO sale : report.sales()) {
                    // Sale row
                    final String soldAt = sale.soldAt() != null ? sale.soldAt().format(DATE_TIME_FORMATTER) : "";
                    addTableCell(salesTable, String.valueOf(sale.index()), FONT_CELL_BOLD, COLOR_BG_HEADER, Element.ALIGN_CENTER);
                    addTableCell(salesTable, sale.invoiceNumber(), FONT_CELL_BOLD, COLOR_BG_HEADER, Element.ALIGN_LEFT);
                    addTableCell(salesTable, soldAt, FONT_CELL, COLOR_BG_HEADER, Element.ALIGN_LEFT);
                    addTableCell(salesTable, safe(sale.customerName()), FONT_CELL, COLOR_BG_HEADER, Element.ALIGN_LEFT);
                    addTableCell(salesTable, safe(sale.cashierName()), FONT_CELL, COLOR_BG_HEADER, Element.ALIGN_LEFT);
                    addTableCell(salesTable, "Rs " + formatMoney(sale.totalAmount()), FONT_CELL_BOLD, COLOR_BG_HEADER, Element.ALIGN_RIGHT);
                    addTableCell(salesTable, "Rs " + formatMoney(sale.totalPaid()), FONT_CELL, COLOR_BG_HEADER, Element.ALIGN_RIGHT);
                    addTableCell(salesTable, "Rs " + formatMoney(sale.remaining()), FONT_CELL, COLOR_BG_HEADER, Element.ALIGN_RIGHT);

                    // Indented item rows
                    if (sale.items() != null && !sale.items().isEmpty()) {
                        for (final SalesReportDTO.SaleLineItemDTO item : sale.items()) {
                            final PdfPCell blank = new PdfPCell();
                            blank.setBorderColor(COLOR_BORDER);
                            blank.setBackgroundColor(Color.WHITE);
                            salesTable.addCell(blank);

                            final String itemDesc = (item.pctCode() != null && !item.pctCode().isBlank() ? "[" + item.pctCode() + "] " : "")
                                    + safe(item.productName()) + " (Qty: " + item.quantity() + " @ " + item.unitPrice()
                                    + (item.discountAmount().signum() > 0 ? " less Disc: " + item.discountAmount() : "")
                                    + " Tax: " + item.taxRate() + "%)";
                            final PdfPCell itemCell = new PdfPCell(new Phrase("  ↳ " + itemDesc, FONT_CELL_MUTED));
                            itemCell.setColspan(5);
                            itemCell.setBorderColor(COLOR_BORDER);
                            itemCell.setPadding(4);
                            salesTable.addCell(itemCell);

                            final PdfPCell totalCell = new PdfPCell(new Phrase("Rs " + formatMoney(item.lineTotal()), FONT_CELL));
                            totalCell.setColspan(2);
                            totalCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
                            totalCell.setBorderColor(COLOR_BORDER);
                            totalCell.setPadding(4);
                            salesTable.addCell(totalCell);
                        }
                    }
                }
            }

            document.add(salesTable);
            document.add(new Paragraph(" "));

            // 5. Returns & Refunds Strip
            if (report.refunds() != null && !report.refunds().isEmpty()) {
                final Paragraph pRefundHeading = new Paragraph("Returns & Refunds", FONT_HEADER_BOLD);
                document.add(pRefundHeading);

                final PdfPTable refundTable = new PdfPTable(6);
                refundTable.setWidthPercentage(100);
                refundTable.setWidths(new float[]{15, 15, 20, 25, 15, 10});

                addTableHeader(refundTable, "Original Invoice", Element.ALIGN_LEFT);
                addTableHeader(refundTable, "Date & Time", Element.ALIGN_LEFT);
                addTableHeader(refundTable, "Customer", Element.ALIGN_LEFT);
                addTableHeader(refundTable, "Reason", Element.ALIGN_LEFT);
                addTableHeader(refundTable, "Amount", Element.ALIGN_RIGHT);
                addTableHeader(refundTable, "Type", Element.ALIGN_CENTER);

                for (final SalesReportDTO.RefundReportItemDTO refund : report.refunds()) {
                    final String dt = refund.eventDate() != null ? refund.eventDate().format(DATE_TIME_FORMATTER) : "";
                    addTableCell(refundTable, safe(refund.originalInvoiceNumber()), FONT_CELL, Color.WHITE, Element.ALIGN_LEFT);
                    addTableCell(refundTable, dt, FONT_CELL, Color.WHITE, Element.ALIGN_LEFT);
                    addTableCell(refundTable, safe(refund.customerName()), FONT_CELL, Color.WHITE, Element.ALIGN_LEFT);
                    addTableCell(refundTable, safe(refund.reason()), FONT_CELL, Color.WHITE, Element.ALIGN_LEFT);
                    addTableCell(refundTable, "Rs " + formatMoney(refund.amount()), FONT_CELL_BOLD, Color.WHITE, Element.ALIGN_RIGHT);
                    addTableCell(refundTable, safe(refund.type()), FONT_CELL, Color.WHITE, Element.ALIGN_CENTER);
                }

                document.add(refundTable);
                document.add(new Paragraph(" "));
            }

            // 6. Grand Totals Row
            final PdfPTable totalsTable = new PdfPTable(4);
            totalsTable.setWidthPercentage(100);
            totalsTable.setWidths(new float[]{25, 25, 25, 25});

            addGrandTotalCell(totalsTable, "Total Items Sold", String.valueOf(s.totalItemsCount()));
            addGrandTotalCell(totalsTable, "Total Taxable Value", "Rs " + formatMoney(s.totalTaxableAmount()));
            addGrandTotalCell(totalsTable, "Total Tax Collected", "Rs " + formatMoney(s.totalTax()));
            addGrandTotalCell(totalsTable, "Grand Total Sales", "Rs " + formatMoney(s.totalSalesAmount()));

            document.add(totalsTable);

            document.close();
        } catch (final Exception e) {
            throw new RuntimeException("Failed to generate Sales Report PDF", e);
        }

        return baos.toByteArray();
    }

    private static void addSummaryCard(final PdfPTable table, final String label, final String value, final String hint) {
        final PdfPCell cell = new PdfPCell();
        cell.setBorderColor(COLOR_BORDER);
        cell.setBackgroundColor(Color.WHITE);
        cell.setPadding(8);

        final Paragraph pLabel = new Paragraph(label, FONT_SUMMARY_LABEL);
        final Paragraph pVal = new Paragraph(value, FONT_SUMMARY_VAL);
        final Paragraph pHint = new Paragraph(hint, FONT_CELL_MUTED);

        cell.addElement(pLabel);
        cell.addElement(pVal);
        cell.addElement(pHint);

        table.addCell(cell);
    }

    private static void addTableHeader(final PdfPTable table, final String title, final int alignment) {
        final PdfPCell cell = new PdfPCell(new Phrase(title, FONT_HEADER_BOLD));
        cell.setBackgroundColor(COLOR_BG_HEADER);
        cell.setBorderColor(COLOR_BORDER);
        cell.setPadding(6);
        cell.setHorizontalAlignment(alignment);
        table.addCell(cell);
    }

    private static void addTableCell(final PdfPTable table, final String text, final Font font, final Color bg, final int alignment) {
        final PdfPCell cell = new PdfPCell(new Phrase(text != null ? text : "", font));
        cell.setBackgroundColor(bg);
        cell.setBorderColor(COLOR_BORDER);
        cell.setPadding(5);
        cell.setHorizontalAlignment(alignment);
        table.addCell(cell);
    }

    private static void addGrandTotalCell(final PdfPTable table, final String label, final String value) {
        final PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(COLOR_BG_HEADER);
        cell.setBorderColor(COLOR_BORDER);
        cell.setPadding(6);

        final Paragraph pLabel = new Paragraph(label, FONT_SUMMARY_LABEL);
        final Paragraph pVal = new Paragraph(value, FONT_CELL_BOLD);
        cell.addElement(pLabel);
        cell.addElement(pVal);

        table.addCell(cell);
    }

    private static String safe(final String value) {
        return value == null ? "" : value;
    }

    private static String formatMoney(final BigDecimal amount) {
        if (amount == null) {
            return "0.00";
        }
        return amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}

