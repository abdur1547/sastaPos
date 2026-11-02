package com.sastapos.sasta_pos.tax_ledger;

import com.sastapos.sasta_pos.customer.Customer;
import com.sastapos.sasta_pos.product.Product;
import com.sastapos.sasta_pos.sale.Sale;
import com.sastapos.sasta_pos.sale.SaleCalculator;
import com.sastapos.sasta_pos.sale_item.SaleItem;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.TaxpayerCategory;
import com.sastapos.sasta_pos.tax_ledger.dto.AnnexureAReportDTO;
import com.sastapos.sasta_pos.tax_ledger.dto.AnnexureCReportDTO;
import com.sastapos.sasta_pos.tax_ledger.dto.TaxSummaryDTO;
import com.sastapos.sasta_pos.tax_ledger.dto.WithholdingStatementReportDTO;
import com.sastapos.sasta_pos.util.BadRequestException;
import com.sastapos.sasta_pos.vendor.TaxRegistrationStatus;
import java.io.ByteArrayOutputStream;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class TaxLedgerService {

    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATETIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final TaxLedgerRepository taxLedgerRepository;

    /**
     * Appends append-only subledger entries for a completed sale across all active tax components.
     */
    @Transactional
    public List<TaxLedger> recordSale(final Sale sale, final Customer customer, final SaleCalculator.Totals totals) {
        final Store store = sale.getStore();
        final String taxPeriod = sale.getSoldAt().format(DateTimeFormatter.ofPattern("yyyy-MM"));
        final OffsetDateTime occurredAt = sale.getSoldAt().atOffset(ZoneOffset.UTC);

        final PartyType partyType = customer != null ? PartyType.CUSTOMER : PartyType.ANONYMOUS;
        final UUID partyId = customer != null ? customer.getId() : null;
        final String partyName = customer != null ? customer.getName() : "Counter Sale / Walk-in Customer";
        final String partyNtn = customer != null ? customer.getNtn() : null;
        final String partyStrn = customer != null ? customer.getStrn() : null;
        final String partyCnic = customer != null ? customer.getCnic() : null;
        final TaxRegistrationStatus registrationStatus = customer != null && customer.getSalesTaxRegistrationStatus() != null
                ? customer.getSalesTaxRegistrationStatus() : TaxRegistrationStatus.UNREGISTERED;
        final String buyerType = customer != null && customer.getBuyerType() != null
                ? customer.getBuyerType().name() : "END_CONSUMER";
        final String partyProvince = customer != null && customer.getProvinceCode() != null
                ? customer.getProvinceCode() : (store != null && store.getSellerProvinceCode() != null ? store.getSellerProvinceCode() : "PB");

        final List<TaxLedger> entries = new ArrayList<>();

        for (int i = 0; i < totals.lines().size(); i++) {
            final SaleCalculator.Line line = totals.lines().get(i);
            final SaleItem item = sale.getSaleItems().get(i);
            final Product product = line.product();
            final String pctCode = product != null && product.getPctCode() != null ? product.getPctCode() : item.getPctCode();
            final String saleType = product != null && product.getTaxClassification() != null
                    ? product.getTaxClassification().name()
                    : (item.getTaxClassification() != null ? item.getTaxClassification().name() : "STANDARD_RATED");

            // 1. Standard / Reduced / MRP Sales Tax
            final TaxLedger stEntry = new TaxLedger();
            stEntry.setStore(store);
            stEntry.setTaxPeriod(taxPeriod);
            stEntry.setTransactionType(TaxLedgerTransactionType.SALE);
            stEntry.setDirection(TaxLedgerDirection.OUTPUT);
            stEntry.setDocumentId(sale.getId());
            stEntry.setDocumentItemId(item.getId());
            stEntry.setInvoiceNumber(sale.getInvoiceNumber());
            stEntry.setPartyType(partyType);
            stEntry.setPartyId(partyId);
            stEntry.setPartyName(partyName);
            stEntry.setPartyNtn(partyNtn);
            stEntry.setPartyStrn(partyStrn);
            stEntry.setPartyCnic(partyCnic);
            stEntry.setPartyRegistrationStatus(registrationStatus);
            stEntry.setBuyerType(buyerType);
            stEntry.setPartyProvince(partyProvince);
            stEntry.setPctCode(pctCode);
            stEntry.setSaleType(saleType);
            stEntry.setTaxType("SALES_TAX");
            stEntry.setTaxRate(line.salesTaxRate() != null ? line.salesTaxRate() : ZERO);
            stEntry.setTaxableBase(line.taxableAmount() != null ? line.taxableAmount() : ZERO);
            stEntry.setTaxAmount(line.salesTaxAmount() != null ? line.salesTaxAmount() : ZERO);
            stEntry.setIsRecoverable(true);
            stEntry.setIsInadmissible(false);
            stEntry.setOccurredAt(occurredAt);
            entries.add(stEntry);

            // 2. Further Tax (Section 3(1A))
            if (line.furtherTaxAmount() != null && line.furtherTaxAmount().compareTo(BigDecimal.ZERO) > 0) {
                final TaxLedger ftEntry = copyBase(stEntry);
                ftEntry.setTaxType("FURTHER_TAX");
                ftEntry.setTaxRate(line.furtherTaxRate() != null ? line.furtherTaxRate() : new BigDecimal("4.0000"));
                ftEntry.setTaxableBase(line.taxableAmount() != null ? line.taxableAmount() : ZERO);
                ftEntry.setTaxAmount(line.furtherTaxAmount());
                entries.add(ftEntry);
            }

            // 3. Extra Tax (Section 3(5))
            if (line.extraTaxAmount() != null && line.extraTaxAmount().compareTo(BigDecimal.ZERO) > 0) {
                final TaxLedger etEntry = copyBase(stEntry);
                etEntry.setTaxType("EXTRA_TAX");
                etEntry.setTaxRate(line.extraTaxRate() != null ? line.extraTaxRate() : ZERO);
                etEntry.setTaxableBase(line.taxableAmount() != null ? line.taxableAmount() : ZERO);
                etEntry.setTaxAmount(line.extraTaxAmount());
                entries.add(etEntry);
            }

            // 4. Federal Excise Duty (FED)
            if (line.fedAmount() != null && line.fedAmount().compareTo(BigDecimal.ZERO) > 0) {
                final TaxLedger fedEntry = copyBase(stEntry);
                fedEntry.setTaxType("FED");
                fedEntry.setTaxRate(line.fedRate() != null ? line.fedRate() : ZERO);
                fedEntry.setTaxableBase(line.taxableAmount() != null ? line.taxableAmount() : ZERO);
                fedEntry.setTaxAmount(line.fedAmount());
                entries.add(fedEntry);
            }

            // 5. Sales Tax Withheld at Source (11th Schedule)
            if (line.salesTaxWithheldAmount() != null && line.salesTaxWithheldAmount().compareTo(BigDecimal.ZERO) > 0) {
                final TaxLedger stwEntry = copyBase(stEntry);
                stwEntry.setTaxType("SALES_TAX_WITHHELD");
                stwEntry.setTaxRate(line.salesTaxWithheldRate() != null ? line.salesTaxWithheldRate() : ZERO);
                stwEntry.setTaxableBase(line.taxableAmount() != null ? line.taxableAmount() : ZERO);
                stwEntry.setTaxAmount(line.salesTaxWithheldAmount());
                entries.add(stwEntry);
            }

            // 6. Income Tax Withheld at Source (Section 153)
            if (line.incomeTaxWithheldAmount() != null && line.incomeTaxWithheldAmount().compareTo(BigDecimal.ZERO) > 0) {
                final TaxLedger itwEntry = copyBase(stEntry);
                itwEntry.setTaxType("INCOME_TAX_WITHHELD");
                itwEntry.setTaxRate(line.incomeTaxWithheldRate() != null ? line.incomeTaxWithheldRate() : ZERO);
                itwEntry.setTaxableBase(line.taxableAmount() != null ? line.taxableAmount() : ZERO);
                itwEntry.setTaxAmount(line.incomeTaxWithheldAmount());
                entries.add(itwEntry);
            }
        }

        return taxLedgerRepository.saveAll(entries);
    }

    /**
     * Records reversing entries in tax_ledgers upon voiding a sale.
     */
    @Transactional
    public List<TaxLedger> recordSaleVoidReversal(final Sale sale, final Store store, final String reason) {
        final List<TaxLedger> originalEntries = taxLedgerRepository.findByDocumentIdAndDirectionAndTransactionType(
                sale.getId(), TaxLedgerDirection.OUTPUT, TaxLedgerTransactionType.SALE);

        final OffsetDateTime occurredAt = sale.getVoidedAt() != null
                ? sale.getVoidedAt() : OffsetDateTime.now(ZoneOffset.UTC);

        final List<TaxLedger> reversalEntries = new ArrayList<>();
        for (final TaxLedger orig : originalEntries) {
            final TaxLedger rev = new TaxLedger();
            rev.setStore(store);
            rev.setTaxPeriod(orig.getTaxPeriod());
            rev.setTransactionType(TaxLedgerTransactionType.VOID_SALE);
            rev.setDirection(TaxLedgerDirection.OUTPUT);
            rev.setDocumentId(sale.getId());
            rev.setDocumentItemId(orig.getDocumentItemId());
            rev.setInvoiceNumber(orig.getInvoiceNumber());
            rev.setPartyType(orig.getPartyType());
            rev.setPartyId(orig.getPartyId());
            rev.setPartyName(orig.getPartyName());
            rev.setPartyNtn(orig.getPartyNtn());
            rev.setPartyStrn(orig.getPartyStrn());
            rev.setPartyCnic(orig.getPartyCnic());
            rev.setPartyRegistrationStatus(orig.getPartyRegistrationStatus());
            rev.setBuyerType(orig.getBuyerType());
            rev.setPartyProvince(orig.getPartyProvince());
            rev.setPctCode(orig.getPctCode());
            rev.setSaleType(orig.getSaleType());
            rev.setTaxType(orig.getTaxType());
            rev.setTaxRate(orig.getTaxRate());
            rev.setTaxableBase(orig.getTaxableBase().negate());
            rev.setTaxAmount(orig.getTaxAmount().negate());
            rev.setIsRecoverable(orig.getIsRecoverable());
            rev.setIsInadmissible(orig.getIsInadmissible());
            rev.setInadmissibleReason("Void reversal: " + reason);
            rev.setReversalOfTaxEntryId(orig.getId());
            rev.setOccurredAt(occurredAt);
            reversalEntries.add(rev);
        }

        return taxLedgerRepository.saveAll(reversalEntries);
    }

    /**
     * Records purchase input tax entry into tax_ledgers (UC 7b input).
     */
    @Transactional
    public TaxLedger recordInputTax(
            final Store store,
            final String taxPeriod,
            final TaxLedgerTransactionType transactionType,
            final UUID documentId,
            final UUID documentItemId,
            final String invoiceNumber,
            final PartyType partyType,
            final UUID partyId,
            final String partyName,
            final String partyNtn,
            final String partyStrn,
            final TaxRegistrationStatus registrationStatus,
            final String pctCode,
            final BigDecimal taxRate,
            final BigDecimal taxableBase,
            final BigDecimal taxAmount,
            final boolean isRecoverable,
            final boolean isInadmissible,
            final String inadmissibleReason,
            final OffsetDateTime occurredAt
    ) {
        final TaxLedger entry = new TaxLedger();
        entry.setStore(store);
        entry.setTaxPeriod(taxPeriod);
        entry.setTransactionType(transactionType != null ? transactionType : TaxLedgerTransactionType.PURCHASE);
        entry.setDirection(TaxLedgerDirection.INPUT);
        entry.setDocumentId(documentId != null ? documentId : UUID.randomUUID());
        entry.setDocumentItemId(documentItemId);
        entry.setInvoiceNumber(invoiceNumber);
        entry.setPartyType(partyType != null ? partyType : PartyType.VENDOR);
        entry.setPartyId(partyId);
        entry.setPartyName(partyName);
        entry.setPartyNtn(partyNtn);
        entry.setPartyStrn(partyStrn);
        entry.setPartyRegistrationStatus(registrationStatus != null ? registrationStatus : TaxRegistrationStatus.UNREGISTERED);
        entry.setPctCode(pctCode);
        entry.setTaxType("SALES_TAX");
        entry.setTaxRate(taxRate != null ? taxRate : ZERO);
        entry.setTaxableBase(taxableBase != null ? taxableBase : ZERO);
        entry.setTaxAmount(taxAmount != null ? taxAmount : ZERO);
        entry.setIsRecoverable(isRecoverable);
        entry.setIsInadmissible(isInadmissible);
        entry.setInadmissibleReason(inadmissibleReason);
        entry.setOccurredAt(occurredAt != null ? occurredAt : OffsetDateTime.now(ZoneOffset.UTC));

        return taxLedgerRepository.save(entry);
    }

    /**
     * Computes UC 7c Monthly Sales Tax Return Summary & Reconciliation.
     */
    @Transactional(readOnly = true)
    public TaxSummaryDTO calculateTaxSummary(final Store store, final String taxPeriod) {
        final List<TaxLedger> ledgers = taxLedgerRepository.findByStoreIdAndTaxPeriodOrderByOccurredAtAsc(
                store.getId(), taxPeriod);

        // 1. Total Output Tax (A)
        BigDecimal totalOutputTax = ZERO;
        BigDecimal furtherTaxPayable = ZERO;
        BigDecimal salesTaxWithheldByBuyers = ZERO;

        // 2. Total Eligible Input Tax (B)
        BigDecimal totalEligibleInputTax = ZERO;

        for (final TaxLedger l : ledgers) {
            if (l.getDirection() == TaxLedgerDirection.OUTPUT) {
                if ("SALES_TAX".equalsIgnoreCase(l.getTaxType())) {
                    totalOutputTax = totalOutputTax.add(l.getTaxAmount());
                } else if ("FURTHER_TAX".equalsIgnoreCase(l.getTaxType())) {
                    furtherTaxPayable = furtherTaxPayable.add(l.getTaxAmount());
                } else if ("SALES_TAX_WITHHELD".equalsIgnoreCase(l.getTaxType())
                        || "SALES_TAX_WITHHOLDING".equalsIgnoreCase(l.getTaxType())) {
                    salesTaxWithheldByBuyers = salesTaxWithheldByBuyers.add(l.getTaxAmount());
                }
            } else if (l.getDirection() == TaxLedgerDirection.INPUT) {
                if ("SALES_TAX".equalsIgnoreCase(l.getTaxType()) && Boolean.TRUE.equals(l.getIsRecoverable())
                        && !Boolean.TRUE.equals(l.getIsInadmissible())) {
                    totalEligibleInputTax = totalEligibleInputTax.add(l.getTaxAmount());
                }
            }
        }

        totalOutputTax = totalOutputTax.setScale(2, RoundingMode.HALF_UP);
        furtherTaxPayable = furtherTaxPayable.setScale(2, RoundingMode.HALF_UP);
        salesTaxWithheldByBuyers = salesTaxWithheldByBuyers.setScale(2, RoundingMode.HALF_UP);
        totalEligibleInputTax = totalEligibleInputTax.setScale(2, RoundingMode.HALF_UP);

        // 3. Section 8B 90% Restriction
        final TaxpayerCategory taxpayerCategory = store.getTaxpayerCategory() != null
                ? store.getTaxpayerCategory() : TaxpayerCategory.INDIVIDUAL;

        final BigDecimal section8bCapPercentage;
        final BigDecimal maxAllowableInputTax;
        final BigDecimal inputTaxCarriedForward;

        if (taxpayerCategory == TaxpayerCategory.COMPANY) {
            section8bCapPercentage = new BigDecimal("100.00");
            maxAllowableInputTax = totalEligibleInputTax;
            inputTaxCarriedForward = ZERO;
        } else {
            section8bCapPercentage = new BigDecimal("90.00");
            final BigDecimal cap = totalOutputTax.multiply(new BigDecimal("0.90")).setScale(2, RoundingMode.HALF_UP);
            maxAllowableInputTax = totalEligibleInputTax.compareTo(cap) < 0 ? totalEligibleInputTax : cap;
            inputTaxCarriedForward = totalEligibleInputTax.subtract(maxAllowableInputTax).max(BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP);
        }

        // 4. Net Sales Tax Payable (D) = max(0.00, A - C)
        final BigDecimal netSalesTaxPayable = totalOutputTax.subtract(maxAllowableInputTax).max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);

        // 7. Net Payable to FBR (Challan Amount) = D + E - F
        final BigDecimal netPayableToFBR = netSalesTaxPayable.add(furtherTaxPayable)
                .subtract(salesTaxWithheldByBuyers).setScale(2, RoundingMode.HALF_UP);

        return TaxSummaryDTO.builder()
                .taxPeriod(taxPeriod)
                .storeStrn(store.getStrn() != null ? store.getStrn() : "")
                .taxpayerCategory(taxpayerCategory.name())
                .totalOutputTax(totalOutputTax)
                .totalEligibleInputTax(totalEligibleInputTax)
                .section8bCapPercentage(section8bCapPercentage)
                .maxAllowableInputTax(maxAllowableInputTax)
                .inputTaxCarriedForward(inputTaxCarriedForward)
                .netSalesTaxPayable(netSalesTaxPayable)
                .furtherTaxPayable(furtherTaxPayable)
                .salesTaxWithheldByBuyers(salesTaxWithheldByBuyers)
                .netPayableToFBR(netPayableToFBR)
                .build();
    }

    /**
     * Builds structured data for UC 7a FBR Annexure C (Sales Tax Register).
     */
    @Transactional(readOnly = true)
    public AnnexureCReportDTO buildAnnexureC(final Store store, final String taxPeriod) {
        final List<TaxLedger> ledgers = taxLedgerRepository.findByStoreIdAndTaxPeriodAndDirectionOrderByOccurredAtAsc(
                store.getId(), taxPeriod, TaxLedgerDirection.OUTPUT);

        // Group by (documentId, coalesce(documentItemId, id), transactionType)
        final Map<String, List<TaxLedger>> grouped = new LinkedHashMap<>();
        for (final TaxLedger l : ledgers) {
            final String key = l.getDocumentId().toString() + "_"
                    + (l.getDocumentItemId() != null ? l.getDocumentItemId().toString() : l.getId().toString())
                    + "_" + l.getTransactionType().name();
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(l);
        }

        final List<AnnexureCReportDTO.Row> rows = new ArrayList<>();

        BigDecimal totalRegisteredTaxable = ZERO;
        BigDecimal totalRegisteredSalesTax = ZERO;
        BigDecimal totalUnregisteredTaxable = ZERO;
        BigDecimal totalUnregisteredSalesTax = ZERO;
        BigDecimal totalUnregisteredFurtherTax = ZERO;
        BigDecimal totalThirdScheduleTaxable = ZERO;
        BigDecimal totalThirdScheduleSalesTax = ZERO;
        BigDecimal totalExemptZeroRatedTaxable = ZERO;
        BigDecimal totalOutputSalesTax = ZERO;
        BigDecimal totalFurtherTax = ZERO;

        for (final List<TaxLedger> group : grouped.values()) {
            final TaxLedger primary = group.stream()
                    .filter(e -> "SALES_TAX".equalsIgnoreCase(e.getTaxType()))
                    .findFirst()
                    .orElse(group.get(0));

            final TaxRegistrationStatus regStatus = primary.getPartyRegistrationStatus();
            final String buyerId = primary.getPartyNtn() != null && !primary.getPartyNtn().isBlank()
                    ? primary.getPartyNtn()
                    : (primary.getPartyCnic() != null ? primary.getPartyCnic() : "");
            final String buyerStrn = primary.getPartyStrn() != null ? primary.getPartyStrn() : "";
            final String buyerName = primary.getPartyName() != null ? primary.getPartyName() : "";
            final String buyerType = primary.getBuyerType() != null ? primary.getBuyerType() : "END_CONSUMER";
            final String buyerProvince = primary.getPartyProvince() != null ? primary.getPartyProvince() : "PB";

            final String docType;
            if (primary.getTransactionType() == TaxLedgerTransactionType.SALE) {
                docType = "Sale Invoice";
            } else if (primary.getTransactionType() == TaxLedgerTransactionType.VOID_SALE
                    || primary.getTransactionType() == TaxLedgerTransactionType.SALE_RETURN) {
                docType = "Credit Note";
            } else {
                docType = primary.getTransactionType().name();
            }

            final String docNum = primary.getInvoiceNumber();
            final String docDate = primary.getOccurredAt() != null
                    ? primary.getOccurredAt().format(DATE_FORMATTER) : "";
            final String pctCode = primary.getPctCode() != null ? primary.getPctCode() : "";
            final String saleType = primary.getSaleType() != null ? primary.getSaleType() : "Standard";

            BigDecimal salesTaxRate = ZERO;
            BigDecimal taxableValue = ZERO;
            BigDecimal salesTax = ZERO;
            BigDecimal furtherTax = ZERO;
            BigDecimal extraTax = ZERO;
            BigDecimal salesTaxWithheld = ZERO;

            for (final TaxLedger l : group) {
                if ("SALES_TAX".equalsIgnoreCase(l.getTaxType())) {
                    salesTaxRate = l.getTaxRate();
                    taxableValue = l.getTaxableBase();
                    salesTax = salesTax.add(l.getTaxAmount());
                } else if ("FURTHER_TAX".equalsIgnoreCase(l.getTaxType())) {
                    furtherTax = furtherTax.add(l.getTaxAmount());
                } else if ("EXTRA_TAX".equalsIgnoreCase(l.getTaxType())) {
                    extraTax = extraTax.add(l.getTaxAmount());
                } else if ("SALES_TAX_WITHHELD".equalsIgnoreCase(l.getTaxType())
                        || "SALES_TAX_WITHHOLDING".equalsIgnoreCase(l.getTaxType())) {
                    salesTaxWithheld = salesTaxWithheld.add(l.getTaxAmount());
                }
            }

            if (taxableValue.compareTo(BigDecimal.ZERO) == 0 && !group.isEmpty()) {
                taxableValue = group.get(0).getTaxableBase();
            }

            final BigDecimal totalInvoiceValue = taxableValue.add(salesTax).add(furtherTax).add(extraTax)
                    .setScale(2, RoundingMode.HALF_UP);

            rows.add(AnnexureCReportDTO.Row.builder()
                    .buyerRegistrationStatus(regStatus != null ? regStatus.name() : "UNREGISTERED")
                    .buyerIdentifier(buyerId)
                    .buyerStrn(buyerStrn)
                    .buyerName(buyerName)
                    .buyerType(buyerType)
                    .buyerProvince(buyerProvince)
                    .documentType(docType)
                    .documentNumber(docNum)
                    .documentDate(docDate)
                    .pctCode(pctCode)
                    .saleType(saleType)
                    .taxRate(salesTaxRate)
                    .taxableValue(taxableValue)
                    .salesTax(salesTax)
                    .furtherTax(furtherTax)
                    .extraTax(extraTax)
                    .salesTaxWithheld(salesTaxWithheld)
                    .totalInvoiceValue(totalInvoiceValue)
                    .build());

            // Accumulate summary totals
            if (regStatus == TaxRegistrationStatus.REGISTERED) {
                totalRegisteredTaxable = totalRegisteredTaxable.add(taxableValue);
                totalRegisteredSalesTax = totalRegisteredSalesTax.add(salesTax);
            } else {
                totalUnregisteredTaxable = totalUnregisteredTaxable.add(taxableValue);
                totalUnregisteredSalesTax = totalUnregisteredSalesTax.add(salesTax);
                totalUnregisteredFurtherTax = totalUnregisteredFurtherTax.add(furtherTax);
            }

            if (saleType.toUpperCase(Locale.ROOT).contains("THIRD")) {
                totalThirdScheduleTaxable = totalThirdScheduleTaxable.add(taxableValue);
                totalThirdScheduleSalesTax = totalThirdScheduleSalesTax.add(salesTax);
            }

            if (saleType.toUpperCase(Locale.ROOT).contains("EXEMPT")
                    || saleType.toUpperCase(Locale.ROOT).contains("ZERO")
                    || salesTaxRate.compareTo(BigDecimal.ZERO) == 0) {
                totalExemptZeroRatedTaxable = totalExemptZeroRatedTaxable.add(taxableValue);
            }

            totalOutputSalesTax = totalOutputSalesTax.add(salesTax);
            totalFurtherTax = totalFurtherTax.add(furtherTax);
        }

        final AnnexureCReportDTO.Summary summary = AnnexureCReportDTO.Summary.builder()
                .totalRegisteredTaxableValue(totalRegisteredTaxable.setScale(2, RoundingMode.HALF_UP))
                .totalRegisteredSalesTax(totalRegisteredSalesTax.setScale(2, RoundingMode.HALF_UP))
                .totalUnregisteredTaxableValue(totalUnregisteredTaxable.setScale(2, RoundingMode.HALF_UP))
                .totalUnregisteredSalesTax(totalUnregisteredSalesTax.setScale(2, RoundingMode.HALF_UP))
                .totalUnregisteredFurtherTax(totalUnregisteredFurtherTax.setScale(2, RoundingMode.HALF_UP))
                .totalThirdScheduleTaxableValue(totalThirdScheduleTaxable.setScale(2, RoundingMode.HALF_UP))
                .totalThirdScheduleSalesTax(totalThirdScheduleSalesTax.setScale(2, RoundingMode.HALF_UP))
                .totalExemptZeroRatedTaxableValue(totalExemptZeroRatedTaxable.setScale(2, RoundingMode.HALF_UP))
                .totalOutputSalesTaxPayable(totalOutputSalesTax.setScale(2, RoundingMode.HALF_UP))
                .totalFurtherTaxPayable(totalFurtherTax.setScale(2, RoundingMode.HALF_UP))
                .build();

        return AnnexureCReportDTO.builder()
                .taxPeriod(taxPeriod)
                .storeName(store.getName())
                .storeNtn(store.getNtn() != null ? store.getNtn() : "")
                .storeStrn(store.getStrn() != null ? store.getStrn() : "")
                .rows(rows)
                .summary(summary)
                .build();
    }

    /**
     * Builds structured data for UC 7b FBR Annexure A (Purchase Tax Register).
     */
    @Transactional(readOnly = true)
    public AnnexureAReportDTO buildAnnexureA(final Store store, final String taxPeriod) {
        final List<TaxLedger> ledgers = taxLedgerRepository.findByStoreIdAndTaxPeriodAndDirectionOrderByOccurredAtAsc(
                store.getId(), taxPeriod, TaxLedgerDirection.INPUT);

        final List<AnnexureAReportDTO.Row> rows = new ArrayList<>();
        BigDecimal totalPurchaseValue = ZERO;
        BigDecimal totalInputTaxPaid = ZERO;
        BigDecimal totalAdmissibleInputTax = ZERO;
        BigDecimal totalInadmissibleInputTax = ZERO;
        final Map<String, BigDecimal> inadmissibleByReason = new LinkedHashMap<>();

        for (final TaxLedger l : ledgers) {
            final boolean isInadmissible = Boolean.TRUE.equals(l.getIsInadmissible()) || !Boolean.TRUE.equals(l.getIsRecoverable());
            final String admissibilityStatus = isInadmissible ? "Inadmissible" : "Admissible";
            final String inadmissibleReason = l.getInadmissibleReason() != null ? l.getInadmissibleReason() : (isInadmissible ? "Inadmissible under Section 8" : "—");
            final BigDecimal recoverableInputTax = isInadmissible ? ZERO : l.getTaxAmount();

            rows.add(AnnexureAReportDTO.Row.builder()
                    .supplierRegistrationStatus(l.getPartyRegistrationStatus() != null ? l.getPartyRegistrationStatus().name() : "UNREGISTERED")
                    .supplierNtn(l.getPartyNtn() != null ? l.getPartyNtn() : "")
                    .supplierStrn(l.getPartyStrn() != null ? l.getPartyStrn() : "")
                    .supplierName(l.getPartyName() != null ? l.getPartyName() : "")
                    .supplierInvoiceNumber(l.getInvoiceNumber())
                    .invoiceDate(l.getOccurredAt() != null ? l.getOccurredAt().format(DATE_FORMATTER) : "")
                    .pctCode(l.getPctCode() != null ? l.getPctCode() : "")
                    .taxRate(l.getTaxRate())
                    .purchaseValue(l.getTaxableBase())
                    .salesTaxPaid(l.getTaxAmount())
                    .admissibilityStatus(admissibilityStatus)
                    .inadmissibleReason(inadmissibleReason)
                    .recoverableInputTax(recoverableInputTax)
                    .build());

            totalPurchaseValue = totalPurchaseValue.add(l.getTaxableBase());
            totalInputTaxPaid = totalInputTaxPaid.add(l.getTaxAmount());

            if (isInadmissible) {
                totalInadmissibleInputTax = totalInadmissibleInputTax.add(l.getTaxAmount());
                inadmissibleByReason.merge(inadmissibleReason, l.getTaxAmount(), BigDecimal::add);
            } else {
                totalAdmissibleInputTax = totalAdmissibleInputTax.add(l.getTaxAmount());
            }
        }

        final AnnexureAReportDTO.Summary summary = AnnexureAReportDTO.Summary.builder()
                .totalPurchaseValue(totalPurchaseValue.setScale(2, RoundingMode.HALF_UP))
                .totalInputTaxPaid(totalInputTaxPaid.setScale(2, RoundingMode.HALF_UP))
                .totalAdmissibleInputTax(totalAdmissibleInputTax.setScale(2, RoundingMode.HALF_UP))
                .totalInadmissibleInputTax(totalInadmissibleInputTax.setScale(2, RoundingMode.HALF_UP))
                .inadmissibleByReason(inadmissibleByReason)
                .build();

        return AnnexureAReportDTO.builder()
                .taxPeriod(taxPeriod)
                .storeName(store.getName())
                .storeNtn(store.getNtn() != null ? store.getNtn() : "")
                .storeStrn(store.getStrn() != null ? store.getStrn() : "")
                .rows(rows)
                .summary(summary)
                .build();
    }

    /**
     * Builds structured data for UC 7d Withholding Tax Statement.
     */
    @Transactional(readOnly = true)
    public WithholdingStatementReportDTO buildWithholdingStatement(
            final Store store, final String taxPeriod, final String typeParam) {
        final String type = (typeParam == null || typeParam.isBlank()) ? "ALL" : typeParam.trim().toUpperCase(Locale.ROOT);
        if (!type.equals("ALL") && !type.equals("SALES_TAX") && !type.equals("INCOME_TAX")) {
            throw new BadRequestException("type must be ALL, SALES_TAX, or INCOME_TAX");
        }

        final List<TaxLedger> allPeriodLedgers = taxLedgerRepository.findByStoreIdAndTaxPeriodOrderByOccurredAtAsc(
                store.getId(), taxPeriod);

        final List<WithholdingStatementReportDTO.Row> rows = new ArrayList<>();
        int serial = 1;
        BigDecimal totalTaxableBase = ZERO;
        BigDecimal totalSalesTaxWithheld = ZERO;
        BigDecimal totalIncomeTaxWithheld = ZERO;

        for (final TaxLedger l : allPeriodLedgers) {
            final String taxType = l.getTaxType();
            final boolean isSalesTaxWht = "SALES_TAX_WITHHELD".equalsIgnoreCase(taxType)
                    || "SALES_TAX_WITHHOLDING".equalsIgnoreCase(taxType);
            final boolean isIncomeTaxWht = "INCOME_TAX_WITHHELD".equalsIgnoreCase(taxType)
                    || "INCOME_TAX_WITHHOLDING".equalsIgnoreCase(taxType);

            if (!isSalesTaxWht && !isIncomeTaxWht) {
                continue;
            }

            if (type.equals("SALES_TAX") && !isSalesTaxWht) {
                continue;
            }
            if (type.equals("INCOME_TAX") && !isIncomeTaxWht) {
                continue;
            }

            final String whtLabel = isSalesTaxWht
                    ? "Sales Tax Withholding (11th Sched)"
                    : "Income Tax Withholding (Sec 153)";

            final String ntnCnic = l.getPartyNtn() != null && !l.getPartyNtn().isBlank()
                    ? l.getPartyNtn() : (l.getPartyCnic() != null ? l.getPartyCnic() : "");

            rows.add(WithholdingStatementReportDTO.Row.builder()
                    .serialNumber(serial++)
                    .withholdingType(whtLabel)
                    .documentNumber(l.getInvoiceNumber())
                    .documentDate(l.getOccurredAt() != null ? l.getOccurredAt().format(DATE_FORMATTER) : "")
                    .partyType(l.getPartyType() != null ? l.getPartyType().name() : "")
                    .partyName(l.getPartyName() != null ? l.getPartyName() : "")
                    .partyNtnCnic(ntnCnic)
                    .partyStrn(l.getPartyStrn() != null ? l.getPartyStrn() : "")
                    .partyRegistrationStatus(l.getPartyRegistrationStatus() != null ? l.getPartyRegistrationStatus().name() : "")
                    .taxableBase(l.getTaxableBase())
                    .taxRate(l.getTaxRate())
                    .taxAmount(l.getTaxAmount())
                    .build());

            totalTaxableBase = totalTaxableBase.add(l.getTaxableBase());
            if (isSalesTaxWht) {
                totalSalesTaxWithheld = totalSalesTaxWithheld.add(l.getTaxAmount());
            } else {
                totalIncomeTaxWithheld = totalIncomeTaxWithheld.add(l.getTaxAmount());
            }
        }

        final BigDecimal grandTotalWithheld = totalSalesTaxWithheld.add(totalIncomeTaxWithheld).setScale(2, RoundingMode.HALF_UP);

        final WithholdingStatementReportDTO.Summary summary = WithholdingStatementReportDTO.Summary.builder()
                .totalEntries(rows.size())
                .totalTaxableBase(totalTaxableBase.setScale(2, RoundingMode.HALF_UP))
                .totalSalesTaxWithheld(totalSalesTaxWithheld.setScale(2, RoundingMode.HALF_UP))
                .totalIncomeTaxWithheld(totalIncomeTaxWithheld.setScale(2, RoundingMode.HALF_UP))
                .grandTotalWithheld(grandTotalWithheld)
                .build();

        return WithholdingStatementReportDTO.builder()
                .taxPeriod(taxPeriod)
                .statementType(type)
                .storeName(store.getName())
                .storeNtn(store.getNtn() != null ? store.getNtn() : "")
                .storeStrn(store.getStrn() != null ? store.getStrn() : "")
                .rows(rows)
                .summary(summary)
                .build();
    }

    // -------------------------------------------------------------------------
    // Exporters: CSV & PDF
    // -------------------------------------------------------------------------

    public byte[] exportAnnexureC(final Store store, final String taxPeriod, final String format) {
        final AnnexureCReportDTO report = buildAnnexureC(store, taxPeriod);
        if ("PDF".equalsIgnoreCase(format)) {
            return generateAnnexureCPdf(report);
        }
        return generateAnnexureCCsv(report);
    }

    public byte[] exportAnnexureA(final Store store, final String taxPeriod, final String format) {
        final AnnexureAReportDTO report = buildAnnexureA(store, taxPeriod);
        if ("PDF".equalsIgnoreCase(format)) {
            return generateAnnexureAPdf(report);
        }
        return generateAnnexureACsv(report);
    }

    public byte[] exportWithholdingStatement(final Store store, final String taxPeriod, final String type, final String format) {
        final WithholdingStatementReportDTO report = buildWithholdingStatement(store, taxPeriod, type);
        if ("PDF".equalsIgnoreCase(format)) {
            return generateWithholdingStatementPdf(report);
        }
        return generateWithholdingStatementCsv(report);
    }

    private byte[] generateAnnexureCCsv(final AnnexureCReportDTO report) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PrintWriter pw = new PrintWriter(out, true, StandardCharsets.UTF_8)) {
            pw.println("Store: " + csvEscape(report.getStoreName()) + " (NTN: " + csvEscape(report.getStoreNtn()) + ", STRN: " + csvEscape(report.getStoreStrn()) + ")");
            pw.println("Annexure C - Sales Tax Register");
            pw.println("Tax Period: " + report.getTaxPeriod());
            pw.println("Generated At: " + OffsetDateTime.now(ZoneOffset.UTC).format(DATETIME_FORMATTER) + " UTC");
            pw.println();

            pw.println("Buyer Registration Status,Buyer NTN/CNIC,Buyer STRN,Buyer Name,Buyer Type,Buyer Province,Document Type,Document Number,Document Date,HS / PCT Code,Sale Type,Tax Rate,Taxable Value,Sales Tax Applicable,Further Tax,Extra Tax,Sales Tax Withheld at Source,Total Invoice Value");

            for (final AnnexureCReportDTO.Row r : report.getRows()) {
                pw.println(String.join(",",
                        csvEscape(r.getBuyerRegistrationStatus()),
                        csvEscape(r.getBuyerIdentifier()),
                        csvEscape(r.getBuyerStrn()),
                        csvEscape(r.getBuyerName()),
                        csvEscape(r.getBuyerType()),
                        csvEscape(r.getBuyerProvince()),
                        csvEscape(r.getDocumentType()),
                        csvEscape(r.getDocumentNumber()),
                        csvEscape(r.getDocumentDate()),
                        csvEscape(r.getPctCode()),
                        csvEscape(r.getSaleType()),
                        r.getTaxRate().toPlainString(),
                        r.getTaxableValue().toPlainString(),
                        r.getSalesTax().toPlainString(),
                        r.getFurtherTax().toPlainString(),
                        r.getExtraTax().toPlainString(),
                        r.getSalesTaxWithheld().toPlainString(),
                        r.getTotalInvoiceValue().toPlainString()
                ));
            }

            pw.println();
            pw.println("Summary Totals:");
            final AnnexureCReportDTO.Summary s = report.getSummary();
            pw.println("Total Supplies to Registered Persons (Taxable Value)," + s.getTotalRegisteredTaxableValue().toPlainString());
            pw.println("Total Supplies to Registered Persons (Sales Tax)," + s.getTotalRegisteredSalesTax().toPlainString());
            pw.println("Total Supplies to Unregistered Persons (Taxable Value)," + s.getTotalUnregisteredTaxableValue().toPlainString());
            pw.println("Total Supplies to Unregistered Persons (Sales Tax)," + s.getTotalUnregisteredSalesTax().toPlainString());
            pw.println("Total Supplies to Unregistered Persons (Further Tax)," + s.getTotalUnregisteredFurtherTax().toPlainString());
            pw.println("Total Third Schedule Supplies (Taxable Value)," + s.getTotalThirdScheduleTaxableValue().toPlainString());
            pw.println("Total Third Schedule Supplies (Sales Tax)," + s.getTotalThirdScheduleSalesTax().toPlainString());
            pw.println("Total Exempt & Zero-Rated Supplies (Taxable Value)," + s.getTotalExemptZeroRatedTaxableValue().toPlainString());
            pw.println("Total Output Sales Tax Payable," + s.getTotalOutputSalesTaxPayable().toPlainString());
            pw.println("Total Further Tax Payable (non-adjustable)," + s.getTotalFurtherTaxPayable().toPlainString());
        }
        return out.toByteArray();
    }

    private byte[] generateAnnexureCPdf(final AnnexureCReportDTO report) {
        final StringBuilder content = new StringBuilder();
        content.append("Store: ").append(report.getStoreName()).append(" (NTN: ").append(report.getStoreNtn())
                .append(", STRN: ").append(report.getStoreStrn()).append(")\n");
        content.append("Annexure C - Sales Tax Register (Period: ").append(report.getTaxPeriod()).append(")\n\n");

        final AnnexureCReportDTO.Summary s = report.getSummary();
        content.append("SUMMARY TOTALS:\n");
        content.append("  Supplies to Registered Persons: Taxable Rs ").append(s.getTotalRegisteredTaxableValue())
                .append(" | Sales Tax Rs ").append(s.getTotalRegisteredSalesTax()).append("\n");
        content.append("  Supplies to Unregistered Persons: Taxable Rs ").append(s.getTotalUnregisteredTaxableValue())
                .append(" | Sales Tax Rs ").append(s.getTotalUnregisteredSalesTax())
                .append(" | Further Tax Rs ").append(s.getTotalUnregisteredFurtherTax()).append("\n");
        content.append("  Third Schedule Supplies: Taxable Rs ").append(s.getTotalThirdScheduleTaxableValue())
                .append(" | Sales Tax Rs ").append(s.getTotalThirdScheduleSalesTax()).append("\n");
        content.append("  Exempt & Zero-Rated Supplies: Taxable Rs ").append(s.getTotalExemptZeroRatedTaxableValue()).append("\n");
        content.append("  Total Output Sales Tax Payable: Rs ").append(s.getTotalOutputSalesTaxPayable()).append("\n");
        content.append("  Total Further Tax Payable: Rs ").append(s.getTotalFurtherTaxPayable()).append("\n\n");

        content.append("TRANSACTIONS:\n");
        content.append(String.format("%-12s | %-16s | %-11s | %-10s | %-10s | %-10s | %-10s\n",
                "Invoice", "Buyer", "PCT Code", "Taxable", "Sales Tax", "Further Tax", "Total Value"));
        content.append("-".repeat(88)).append("\n");

        for (final AnnexureCReportDTO.Row r : report.getRows()) {
            final String inv = truncate(r.getDocumentNumber(), 12);
            final String buyer = truncate(r.getBuyerName(), 16);
            final String pct = truncate(r.getPctCode(), 11);
            content.append(String.format("%-12s | %-16s | %-11s | %-10s | %-10s | %-10s | %-10s\n",
                    inv, buyer, pct, r.getTaxableValue().toPlainString(), r.getSalesTax().toPlainString(),
                    r.getFurtherTax().toPlainString(), r.getTotalInvoiceValue().toPlainString()));
        }

        return createSimplePdf(content.toString());
    }

    private byte[] generateAnnexureACsv(final AnnexureAReportDTO report) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PrintWriter pw = new PrintWriter(out, true, StandardCharsets.UTF_8)) {
            pw.println("Store: " + csvEscape(report.getStoreName()) + " (NTN: " + csvEscape(report.getStoreNtn()) + ", STRN: " + csvEscape(report.getStoreStrn()) + ")");
            pw.println("Annexure A - Purchase Tax Register");
            pw.println("Tax Period: " + report.getTaxPeriod());
            pw.println("Generated At: " + OffsetDateTime.now(ZoneOffset.UTC).format(DATETIME_FORMATTER) + " UTC");
            pw.println();

            pw.println("Supplier Registration Status,Supplier NTN,Supplier STRN,Supplier Name,Supplier Invoice Number,Invoice Date,HS / PCT Code,Tax Rate,Value of Purchases,Sales Tax Paid,Admissibility Status,Inadmissible Reason,Recoverable Input Tax");

            for (final AnnexureAReportDTO.Row r : report.getRows()) {
                pw.println(String.join(",",
                        csvEscape(r.getSupplierRegistrationStatus()),
                        csvEscape(r.getSupplierNtn()),
                        csvEscape(r.getSupplierStrn()),
                        csvEscape(r.getSupplierName()),
                        csvEscape(r.getSupplierInvoiceNumber()),
                        csvEscape(r.getInvoiceDate()),
                        csvEscape(r.getPctCode()),
                        r.getTaxRate().toPlainString(),
                        r.getPurchaseValue().toPlainString(),
                        r.getSalesTaxPaid().toPlainString(),
                        csvEscape(r.getAdmissibilityStatus()),
                        csvEscape(r.getInadmissibleReason()),
                        r.getRecoverableInputTax().toPlainString()
                ));
            }

            pw.println();
            pw.println("Summary Totals:");
            final AnnexureAReportDTO.Summary s = report.getSummary();
            pw.println("Total Value of Purchases," + s.getTotalPurchaseValue().toPlainString());
            pw.println("Total Input Tax Paid," + s.getTotalInputTaxPaid().toPlainString());
            pw.println("Total Admissible Input Tax," + s.getTotalAdmissibleInputTax().toPlainString());
            pw.println("Total Inadmissible Input Tax," + s.getTotalInadmissibleInputTax().toPlainString());

            if (!s.getInadmissibleByReason().isEmpty()) {
                pw.println("Inadmissible Tax Breakdown by Reason:");
                for (final Map.Entry<String, BigDecimal> entry : s.getInadmissibleByReason().entrySet()) {
                    pw.println("  " + csvEscape(entry.getKey()) + "," + entry.getValue().toPlainString());
                }
            }
        }
        return out.toByteArray();
    }

    private byte[] generateAnnexureAPdf(final AnnexureAReportDTO report) {
        final StringBuilder content = new StringBuilder();
        content.append("Store: ").append(report.getStoreName()).append(" (NTN: ").append(report.getStoreNtn())
                .append(", STRN: ").append(report.getStoreStrn()).append(")\n");
        content.append("Annexure A - Purchase Tax Register (Period: ").append(report.getTaxPeriod()).append(")\n\n");

        final AnnexureAReportDTO.Summary s = report.getSummary();
        content.append("SUMMARY TOTALS:\n");
        content.append("  Total Purchases Value: Rs ").append(s.getTotalPurchaseValue()).append("\n");
        content.append("  Total Input Tax Paid: Rs ").append(s.getTotalInputTaxPaid()).append("\n");
        content.append("  Total Admissible Input Tax: Rs ").append(s.getTotalAdmissibleInputTax()).append("\n");
        content.append("  Total Inadmissible Input Tax: Rs ").append(s.getTotalInadmissibleInputTax()).append("\n");

        if (!s.getInadmissibleByReason().isEmpty()) {
            content.append("  Inadmissible Reason Breakdown:\n");
            for (final Map.Entry<String, BigDecimal> entry : s.getInadmissibleByReason().entrySet()) {
                content.append("    - ").append(entry.getKey()).append(": Rs ").append(entry.getValue()).append("\n");
            }
        }
        content.append("\nPURCHASES:\n");
        content.append(String.format("%-12s | %-16s | %-11s | %-10s | %-10s | %-12s | %-10s\n",
                "Invoice", "Supplier", "PCT Code", "Purchases", "Tax Paid", "Status", "Recoverable"));
        content.append("-".repeat(88)).append("\n");

        for (final AnnexureAReportDTO.Row r : report.getRows()) {
            final String inv = truncate(r.getSupplierInvoiceNumber(), 12);
            final String supp = truncate(r.getSupplierName(), 16);
            final String pct = truncate(r.getPctCode(), 11);
            content.append(String.format("%-12s | %-16s | %-11s | %-10s | %-10s | %-12s | %-10s\n",
                    inv, supp, pct, r.getPurchaseValue().toPlainString(), r.getSalesTaxPaid().toPlainString(),
                    r.getAdmissibilityStatus(), r.getRecoverableInputTax().toPlainString()));
        }

        return createSimplePdf(content.toString());
    }

    private byte[] generateWithholdingStatementCsv(final WithholdingStatementReportDTO report) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PrintWriter pw = new PrintWriter(out, true, StandardCharsets.UTF_8)) {
            pw.println("Store: " + csvEscape(report.getStoreName()) + " (NTN: " + csvEscape(report.getStoreNtn()) + ", STRN: " + csvEscape(report.getStoreStrn()) + ")");
            pw.println("Withholding Tax Statement (Type: " + report.getStatementType() + ")");
            pw.println("Tax Period: " + report.getTaxPeriod());
            pw.println("Generated At: " + OffsetDateTime.now(ZoneOffset.UTC).format(DATETIME_FORMATTER) + " UTC");
            pw.println();

            pw.println("#,Withholding Type,Document Number,Document Date,Party Type,Party Name,Party NTN/CNIC,Party STRN,Party Registration Status,Taxable Base,Tax Rate,Withheld Tax Amount");

            for (final WithholdingStatementReportDTO.Row r : report.getRows()) {
                pw.println(String.join(",",
                        String.valueOf(r.getSerialNumber()),
                        csvEscape(r.getWithholdingType()),
                        csvEscape(r.getDocumentNumber()),
                        csvEscape(r.getDocumentDate()),
                        csvEscape(r.getPartyType()),
                        csvEscape(r.getPartyName()),
                        csvEscape(r.getPartyNtnCnic()),
                        csvEscape(r.getPartyStrn()),
                        csvEscape(r.getPartyRegistrationStatus()),
                        r.getTaxableBase().toPlainString(),
                        r.getTaxRate().toPlainString(),
                        r.getTaxAmount().toPlainString()
                ));
            }

            pw.println();
            pw.println("Summary Totals:");
            final WithholdingStatementReportDTO.Summary s = report.getSummary();
            pw.println("Total Entries," + s.getTotalEntries());
            pw.println("Total Taxable Base," + s.getTotalTaxableBase().toPlainString());
            pw.println("Total Sales Tax Withheld (11th Schedule)," + s.getTotalSalesTaxWithheld().toPlainString());
            pw.println("Total Income Tax Withheld (Section 153)," + s.getTotalIncomeTaxWithheld().toPlainString());
            pw.println("Grand Total Withholding Tax," + s.getGrandTotalWithheld().toPlainString());
        }
        return out.toByteArray();
    }

    private byte[] generateWithholdingStatementPdf(final WithholdingStatementReportDTO report) {
        final StringBuilder content = new StringBuilder();
        content.append("Store: ").append(report.getStoreName()).append(" (NTN: ").append(report.getStoreNtn())
                .append(", STRN: ").append(report.getStoreStrn()).append(")\n");
        content.append("Withholding Tax Statement (Period: ").append(report.getTaxPeriod())
                .append(", Scope: ").append(report.getStatementType()).append(")\n\n");

        final WithholdingStatementReportDTO.Summary s = report.getSummary();
        content.append("SUMMARY TOTALS:\n");
        content.append("  Total Withholding Entries: ").append(s.getTotalEntries()).append("\n");
        content.append("  Total Taxable Base: Rs ").append(s.getTotalTaxableBase()).append("\n");
        content.append("  Total Sales Tax Withheld (11th Sched): Rs ").append(s.getTotalSalesTaxWithheld()).append("\n");
        content.append("  Total Income Tax Withheld (Sec 153): Rs ").append(s.getTotalIncomeTaxWithheld()).append("\n");
        content.append("  Grand Total Tax Withheld: Rs ").append(s.getGrandTotalWithheld()).append("\n\n");

        content.append("WITHHOLDING TRANSACTIONS:\n");
        content.append(String.format("%-3s | %-12s | %-14s | %-22s | %-10s | %-10s\n",
                "#", "Invoice", "Party", "Type", "Base", "Withheld"));
        content.append("-".repeat(88)).append("\n");

        for (final WithholdingStatementReportDTO.Row r : report.getRows()) {
            final String num = String.valueOf(r.getSerialNumber());
            final String inv = truncate(r.getDocumentNumber(), 12);
            final String party = truncate(r.getPartyName(), 14);
            final String wtype = truncate(r.getWithholdingType(), 22);
            content.append(String.format("%-3s | %-12s | %-14s | %-22s | %-10s | %-10s\n",
                    num, inv, party, wtype, r.getTaxableBase().toPlainString(), r.getTaxAmount().toPlainString()));
        }

        return createSimplePdf(content.toString());
    }

    private static byte[] createSimplePdf(final String text) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final PrintWriter pw = new PrintWriter(out, true, StandardCharsets.US_ASCII);

        final StringBuilder streamContent = new StringBuilder();
        streamContent.append("BT\n/F1 9 Tf\n36 780 Td\n12 TL\n");
        for (final String line : text.split("\n")) {
            final String sanitized = line.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
            streamContent.append("(").append(sanitized).append(") '\n");
        }
        streamContent.append("ET\n");

        final byte[] streamBytes = streamContent.toString().getBytes(StandardCharsets.US_ASCII);

        pw.print("%PDF-1.4\n");
        pw.flush();
        final int obj1Offset = out.size();
        pw.print("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        pw.flush();
        final int obj2Offset = out.size();
        pw.print("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");
        pw.flush();
        final int obj3Offset = out.size();
        pw.print("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>\nendobj\n");
        pw.flush();
        final int obj4Offset = out.size();
        pw.print("4 0 obj\n<< /Length " + streamBytes.length + " >>\nstream\n");
        pw.flush();
        out.writeBytes(streamBytes);
        pw.print("endstream\nendobj\n");
        pw.flush();
        final int obj5Offset = out.size();
        pw.print("5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Courier >>\nendobj\n");
        pw.flush();
        final int xrefOffset = out.size();
        pw.print("xref\n0 6\n0000000000 65535 f \n");
        pw.print(String.format(Locale.ROOT, "%010d 00000 n \n", obj1Offset));
        pw.print(String.format(Locale.ROOT, "%010d 00000 n \n", obj2Offset));
        pw.print(String.format(Locale.ROOT, "%010d 00000 n \n", obj3Offset));
        pw.print(String.format(Locale.ROOT, "%010d 00000 n \n", obj4Offset));
        pw.print(String.format(Locale.ROOT, "%010d 00000 n \n", obj5Offset));
        pw.print("trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n" + xrefOffset + "\n%%EOF\n");
        pw.flush();

        return out.toByteArray();
    }

    private static String csvEscape(final String val) {
        if (val == null) return "\"\"";
        return "\"" + val.replace("\"", "\"\"") + "\"";
    }

    private static String truncate(final String str, final int max) {
        if (str == null) return "";
        if (str.length() <= max) return str;
        return str.substring(0, max - 1) + "…";
    }

    private static TaxLedger copyBase(final TaxLedger src) {
        final TaxLedger copy = new TaxLedger();
        copy.setStore(src.getStore());
        copy.setTaxPeriod(src.getTaxPeriod());
        copy.setTransactionType(src.getTransactionType());
        copy.setDirection(src.getDirection());
        copy.setDocumentId(src.getDocumentId());
        copy.setDocumentItemId(src.getDocumentItemId());
        copy.setInvoiceNumber(src.getInvoiceNumber());
        copy.setPartyType(src.getPartyType());
        copy.setPartyId(src.getPartyId());
        copy.setPartyName(src.getPartyName());
        copy.setPartyNtn(src.getPartyNtn());
        copy.setPartyStrn(src.getPartyStrn());
        copy.setPartyCnic(src.getPartyCnic());
        copy.setPartyRegistrationStatus(src.getPartyRegistrationStatus());
        copy.setBuyerType(src.getBuyerType());
        copy.setPartyProvince(src.getPartyProvince());
        copy.setPctCode(src.getPctCode());
        copy.setSaleType(src.getSaleType());
        copy.setIsRecoverable(src.getIsRecoverable());
        copy.setIsInadmissible(src.getIsInadmissible());
        copy.setOccurredAt(src.getOccurredAt());
        return copy;
    }
}
