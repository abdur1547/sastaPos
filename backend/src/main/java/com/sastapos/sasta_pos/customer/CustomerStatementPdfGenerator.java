package com.sastapos.sasta_pos.customer;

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
import com.sastapos.sasta_pos.customer.dto.CustomerStatementDTO;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

public final class CustomerStatementPdfGenerator {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final Color COLOR_PRIMARY = new Color(20, 184, 166);
    private static final Color COLOR_DARK = new Color(21, 32, 51);
    private static final Color COLOR_MUTED = new Color(100, 116, 139);
    private static final Color COLOR_BG_HEADER = new Color(241, 245, 249);
    private static final Color COLOR_BG_ROW_ALT = new Color(248, 250, 252);
    private static final Color COLOR_BORDER = new Color(226, 232, 240);
    private static final Color COLOR_BANNER_AMBER_BG = new Color(254, 243, 199);
    private static final Color COLOR_BANNER_AMBER_TEXT = new Color(146, 64, 14);
    private static final Color COLOR_BANNER_TEAL_BG = new Color(204, 251, 241);
    private static final Color COLOR_BANNER_TEAL_TEXT = new Color(17, 94, 89);

    private static final Font FONT_TITLE = new Font(Font.HELVETICA, 16, Font.BOLD, COLOR_DARK);
    private static final Font FONT_SUBTITLE = new Font(Font.HELVETICA, 10, Font.NORMAL, COLOR_MUTED);
    private static final Font FONT_CUSTOMER_NAME = new Font(Font.HELVETICA, 13, Font.BOLD, COLOR_DARK);
    private static final Font FONT_HEADER_BOLD = new Font(Font.HELVETICA, 9, Font.BOLD, COLOR_DARK);
    private static final Font FONT_CELL = new Font(Font.HELVETICA, 8, Font.NORMAL, COLOR_DARK);
    private static final Font FONT_CELL_BOLD = new Font(Font.HELVETICA, 8, Font.BOLD, COLOR_DARK);
    private static final Font FONT_CELL_MUTED = new Font(Font.HELVETICA, 8, Font.NORMAL, COLOR_MUTED);
    private static final Font FONT_SUMMARY_LABEL = new Font(Font.HELVETICA, 8, Font.BOLD, COLOR_MUTED);
    private static final Font FONT_SUMMARY_VAL = new Font(Font.HELVETICA, 12, Font.BOLD, COLOR_DARK);

    private CustomerStatementPdfGenerator() {
    }

    public static byte[] generate(final CustomerStatementDTO statement) {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        final Document document = new Document(PageSize.A4, 28, 28, 28, 28);

        try {
            PdfWriter.getInstance(document, baos);
            document.open();

            // 1. Header & Store Info
            final PdfPTable headerTable = new PdfPTable(2);
            headerTable.setWidthPercentage(100);
            headerTable.setWidths(new float[]{60, 40});

            final PdfPCell storeCell = new PdfPCell();
            storeCell.setBorder(Rectangle.NO_BORDER);
            storeCell.addElement(new Paragraph(statement.store().name(), FONT_TITLE));
            final String ntnStr = "NTN: " + safe(statement.store().ntn()) + (statement.store().strn() != null && !statement.store().strn().isBlank() ? " | STRN: " + statement.store().strn() : "");
            storeCell.addElement(new Paragraph(ntnStr, FONT_SUBTITLE));
            if (statement.store().address() != null && !statement.store().address().isBlank()) {
                storeCell.addElement(new Paragraph(statement.store().address(), FONT_SUBTITLE));
            }
            headerTable.addCell(storeCell);

            final PdfPCell metaCell = new PdfPCell();
            metaCell.setBorder(Rectangle.NO_BORDER);
            metaCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
            final Paragraph pDocTitle = new Paragraph("ACCOUNT STATEMENT", new Font(Font.HELVETICA, 14, Font.BOLD, COLOR_PRIMARY));
            pDocTitle.setAlignment(Element.ALIGN_RIGHT);
            metaCell.addElement(pDocTitle);

            final String fromStr = statement.fromDate() != null ? statement.fromDate().format(DATE_TIME_FORMATTER) : "Start";
            final String toStr = statement.toDate() != null ? statement.toDate().format(DATE_TIME_FORMATTER) : "Present";
            final Paragraph pPeriod = new Paragraph("Period: " + fromStr + " to " + toStr, FONT_SUBTITLE);
            pPeriod.setAlignment(Element.ALIGN_RIGHT);
            metaCell.addElement(pPeriod);

            final Paragraph pGen = new Paragraph("Date: " + (statement.generatedAt() != null ? statement.generatedAt().format(DATE_TIME_FORMATTER) : ""), FONT_CELL_MUTED);
            pGen.setAlignment(Element.ALIGN_RIGHT);
            metaCell.addElement(pGen);
            headerTable.addCell(metaCell);

            document.add(headerTable);
            document.add(new Paragraph(" "));

            // 2. Customer Info Card
            final PdfPTable customerTable = new PdfPTable(2);
            customerTable.setWidthPercentage(100);
            customerTable.setWidths(new float[]{65, 35});

            final PdfPCell custInfoCell = new PdfPCell();
            custInfoCell.setBorderColor(COLOR_BORDER);
            custInfoCell.setBackgroundColor(COLOR_BG_ROW_ALT);
            custInfoCell.setPadding(8);
            custInfoCell.addElement(new Paragraph("STATEMENT FOR:", FONT_SUMMARY_LABEL));
            custInfoCell.addElement(new Paragraph(statement.customer().name(), FONT_CUSTOMER_NAME));
            if (statement.customer().phoneNumber() != null && !statement.customer().phoneNumber().isBlank()) {
                custInfoCell.addElement(new Paragraph("Phone: " + statement.customer().phoneNumber(), FONT_CELL));
            }
            if (statement.customer().ntn() != null && !statement.customer().ntn().isBlank()) {
                custInfoCell.addElement(new Paragraph("NTN: " + statement.customer().ntn(), FONT_CELL));
            }
            if (statement.customer().address() != null && !statement.customer().address().isBlank()) {
                custInfoCell.addElement(new Paragraph("Address: " + statement.customer().address(), FONT_CELL_MUTED));
            }
            customerTable.addCell(custInfoCell);

            // Plain-Language Balance Callout Box
            final PdfPCell calloutCell = new PdfPCell();
            final boolean owesStore = statement.summary().closingBalance() != null && statement.summary().closingBalance().signum() > 0;
            calloutCell.setBackgroundColor(owesStore ? COLOR_BANNER_AMBER_BG : COLOR_BANNER_TEAL_BG);
            calloutCell.setBorderColor(COLOR_BORDER);
            calloutCell.setPadding(10);
            calloutCell.setHorizontalAlignment(Element.ALIGN_CENTER);

            final Font bannerLabelFont = new Font(Font.HELVETICA, 8, Font.BOLD, owesStore ? COLOR_BANNER_AMBER_TEXT : COLOR_BANNER_TEAL_TEXT);
            final Font bannerValFont = new Font(Font.HELVETICA, 12, Font.BOLD, owesStore ? COLOR_BANNER_AMBER_TEXT : COLOR_BANNER_TEAL_TEXT);

            final Paragraph pCalloutLabel = new Paragraph("CURRENT STATUS", bannerLabelFont);
            pCalloutLabel.setAlignment(Element.ALIGN_CENTER);
            final Paragraph pCalloutVal = new Paragraph(statement.summary().balanceCallout(), bannerValFont);
            pCalloutVal.setAlignment(Element.ALIGN_CENTER);

            calloutCell.addElement(pCalloutLabel);
            calloutCell.addElement(pCalloutVal);
            customerTable.addCell(calloutCell);

            document.add(customerTable);
            document.add(new Paragraph(" "));

            // 3. Summary Row
            final PdfPTable summaryTable = new PdfPTable(4);
            summaryTable.setWidthPercentage(100);
            summaryTable.setWidths(new float[]{25, 25, 25, 25});

            addSummaryCard(summaryTable, "OPENING BALANCE", "Rs " + formatMoney(statement.summary().openingBalance()));
            addSummaryCard(summaryTable, "TOTAL DEBITS (CHARGES)", "Rs " + formatMoney(statement.summary().totalDebits()));
            addSummaryCard(summaryTable, "TOTAL CREDITS (PAYMENTS)", "Rs " + formatMoney(statement.summary().totalCredits()));
            addSummaryCard(summaryTable, "CLOSING BALANCE", "Rs " + formatMoney(statement.summary().closingBalance()));

            document.add(summaryTable);
            document.add(new Paragraph(" "));

            // 4. Chronological Transactions Table
            final PdfPTable txTable = new PdfPTable(7);
            txTable.setWidthPercentage(100);
            txTable.setWidths(new float[]{18, 14, 16, 24, 14, 14, 16});

            addTableHeader(txTable, "Date & Time", Element.ALIGN_LEFT);
            addTableHeader(txTable, "Type", Element.ALIGN_CENTER);
            addTableHeader(txTable, "Reference #", Element.ALIGN_LEFT);
            addTableHeader(txTable, "Description", Element.ALIGN_LEFT);
            addTableHeader(txTable, "Debit (Rs)", Element.ALIGN_RIGHT);
            addTableHeader(txTable, "Credit (Rs)", Element.ALIGN_RIGHT);
            addTableHeader(txTable, "Balance (Rs)", Element.ALIGN_RIGHT);

            if (statement.entries().isEmpty()) {
                final PdfPCell emptyCell = new PdfPCell(new Phrase("No transactions found for the specified period.", FONT_CELL_MUTED));
                emptyCell.setColspan(7);
                emptyCell.setPadding(12);
                emptyCell.setHorizontalAlignment(Element.ALIGN_CENTER);
                emptyCell.setBorderColor(COLOR_BORDER);
                txTable.addCell(emptyCell);
            } else {
                boolean alt = false;
                for (final CustomerStatementDTO.StatementEntryDTO entry : statement.entries()) {
                    final Color rowBg = alt ? COLOR_BG_ROW_ALT : Color.WHITE;
                    alt = !alt;

                    final String dt = entry.occurredAt() != null ? entry.occurredAt().format(DATE_TIME_FORMATTER) : "";
                    addTableCell(txTable, dt, FONT_CELL, rowBg, Element.ALIGN_LEFT);
                    addTableCell(txTable, entry.type() != null ? entry.type().name() : "", FONT_CELL, rowBg, Element.ALIGN_CENTER);
                    addTableCell(txTable, safe(entry.referenceNumber()), FONT_CELL, rowBg, Element.ALIGN_LEFT);
                    addTableCell(txTable, safe(entry.description()), FONT_CELL, rowBg, Element.ALIGN_LEFT);
                    addTableCell(txTable, entry.debit() != null ? formatMoney(entry.debit()) : "—", FONT_CELL, rowBg, Element.ALIGN_RIGHT);
                    addTableCell(txTable, entry.credit() != null ? formatMoney(entry.credit()) : "—", FONT_CELL, rowBg, Element.ALIGN_RIGHT);
                    addTableCell(txTable, entry.runningBalance() != null ? formatMoney(entry.runningBalance()) : "0.00", FONT_CELL_BOLD, rowBg, Element.ALIGN_RIGHT);
                }
            }

            document.add(txTable);
            document.add(new Paragraph(" "));

            // 5. Closing / Signatures section
            final PdfPTable footerTable = new PdfPTable(2);
            footerTable.setWidthPercentage(100);
            footerTable.setWidths(new float[]{50, 50});

            final PdfPCell noteCell = new PdfPCell(new Phrase("This is a computer generated account statement.\nPlease contact us within 7 days for any reconciliation queries.", FONT_CELL_MUTED));
            noteCell.setBorder(Rectangle.NO_BORDER);
            footerTable.addCell(noteCell);

            final PdfPCell signCell = new PdfPCell();
            signCell.setBorder(Rectangle.NO_BORDER);
            signCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
            final Paragraph pSign = new Paragraph("\n\n__________________________\nAuthorized Signature / Stamp", FONT_CELL_MUTED);
            pSign.setAlignment(Element.ALIGN_RIGHT);
            signCell.addElement(pSign);
            footerTable.addCell(signCell);

            document.add(footerTable);

            document.close();
        } catch (final Exception e) {
            throw new RuntimeException("Failed to generate Customer Statement PDF", e);
        }

        return baos.toByteArray();
    }

    private static void addSummaryCard(final PdfPTable table, final String label, final String value) {
        final PdfPCell cell = new PdfPCell();
        cell.setBorderColor(COLOR_BORDER);
        cell.setBackgroundColor(COLOR_BG_ROW_ALT);
        cell.setPadding(6);

        final Paragraph pLabel = new Paragraph(label, FONT_SUMMARY_LABEL);
        final Paragraph pVal = new Paragraph(value, FONT_SUMMARY_VAL);
        cell.addElement(pLabel);
        cell.addElement(pVal);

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

