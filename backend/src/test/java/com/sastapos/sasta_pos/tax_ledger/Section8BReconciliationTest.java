package com.sastapos.sasta_pos.tax_ledger;

import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.TaxpayerCategory;
import com.sastapos.sasta_pos.tax_ledger.dto.TaxSummaryDTO;
import com.sastapos.sasta_pos.vendor.TaxRegistrationStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class Section8BReconciliationTest {

    @Mock
    private TaxLedgerRepository taxLedgerRepository;

    @InjectMocks
    private TaxLedgerService taxLedgerService;

    private Store store;
    private final UUID storeId = UUID.randomUUID();
    private final String taxPeriod = "2026-10";

    @BeforeEach
    void setUp() {
        store = new Store();
        store.setId(storeId);
        store.setName("Wholesale Mart");
        store.setNtn("1234567-8");
        store.setStrn("1234567890123");
    }

    @Test
    @DisplayName("UC 7c Specification Example: INDIVIDUAL with Section 8B 90% Cap")
    void testSection8BCapIndividualSpecificationExample() {
        // Given: store is INDIVIDUAL
        store.setTaxpayerCategory(TaxpayerCategory.INDIVIDUAL);

        // A = 180,000.00 Output Tax
        final TaxLedger outputSt = createEntry(TaxLedgerDirection.OUTPUT, "SALES_TAX", new BigDecimal("1000000.00"), new BigDecimal("180000.00"), true, false);
        // B = 170,000.00 Eligible Input Tax
        final TaxLedger inputSt = createEntry(TaxLedgerDirection.INPUT, "SALES_TAX", new BigDecimal("944444.44"), new BigDecimal("170000.00"), true, false);
        // E = 15,200.00 Further Tax (Section 3(1A))
        final TaxLedger furtherTax = createEntry(TaxLedgerDirection.OUTPUT, "FURTHER_TAX", new BigDecimal("380000.00"), new BigDecimal("15200.00"), true, false);
        // F = 3,600.00 11th Schedule WHT
        final TaxLedger wht = createEntry(TaxLedgerDirection.OUTPUT, "SALES_TAX_WITHHELD", new BigDecimal("100000.00"), new BigDecimal("3600.00"), true, false);

        when(taxLedgerRepository.findByStoreIdAndTaxPeriodOrderByOccurredAtAsc(storeId, taxPeriod))
                .thenReturn(List.of(outputSt, inputSt, furtherTax, wht));

        // When
        final TaxSummaryDTO summary = taxLedgerService.calculateTaxSummary(store, taxPeriod);

        // Then:
        // Cap = min(170,000, 0.90 * 180,000) = min(170,000, 162,000) = 162,000.00
        // Carried Forward = 170,000 - 162,000 = 8,000.00
        // Net ST Payable (D) = 180,000 - 162,000 = 18,000.00
        // Further Tax (E) = 15,200.00
        // WHT (F) = 3,600.00
        // Net Payable to FBR = 18,000 + 15,200 - 3,600 = 29,600.00
        assertThat(summary.getTaxPeriod()).isEqualTo("2026-10");
        assertThat(summary.getStoreStrn()).isEqualTo("1234567890123");
        assertThat(summary.getTaxpayerCategory()).isEqualTo("INDIVIDUAL");
        assertThat(summary.getTotalOutputTax()).isEqualByComparingTo("180000.00");
        assertThat(summary.getTotalEligibleInputTax()).isEqualByComparingTo("170000.00");
        assertThat(summary.getSection8bCapPercentage()).isEqualByComparingTo("90.00");
        assertThat(summary.getMaxAllowableInputTax()).isEqualByComparingTo("162000.00");
        assertThat(summary.getInputTaxCarriedForward()).isEqualByComparingTo("8000.00");
        assertThat(summary.getNetSalesTaxPayable()).isEqualByComparingTo("18000.00");
        assertThat(summary.getFurtherTaxPayable()).isEqualByComparingTo("15200.00");
        assertThat(summary.getSalesTaxWithheldByBuyers()).isEqualByComparingTo("3600.00");
        assertThat(summary.getNetPayableToFBR()).isEqualByComparingTo("29600.00");
    }

    @Test
    @DisplayName("UC 7c Corporate Taxpayer: COMPANY Bypasses Section 8B 90% Cap")
    void testCompanyBypassesSection8BCap() {
        // Given: store is COMPANY
        store.setTaxpayerCategory(TaxpayerCategory.COMPANY);

        // A = 180,000.00 Output Tax, B = 170,000.00 Eligible Input Tax
        final TaxLedger outputSt = createEntry(TaxLedgerDirection.OUTPUT, "SALES_TAX", new BigDecimal("1000000.00"), new BigDecimal("180000.00"), true, false);
        final TaxLedger inputSt = createEntry(TaxLedgerDirection.INPUT, "SALES_TAX", new BigDecimal("944444.44"), new BigDecimal("170000.00"), true, false);
        final TaxLedger furtherTax = createEntry(TaxLedgerDirection.OUTPUT, "FURTHER_TAX", new BigDecimal("100000.00"), new BigDecimal("4000.00"), true, false);

        when(taxLedgerRepository.findByStoreIdAndTaxPeriodOrderByOccurredAtAsc(storeId, taxPeriod))
                .thenReturn(List.of(outputSt, inputSt, furtherTax));

        // When
        final TaxSummaryDTO summary = taxLedgerService.calculateTaxSummary(store, taxPeriod);

        // Then:
        // Corporate allows 100% of B: maxAllowableInputTax = 170,000.00
        // Carried forward = 0.00
        // Net ST Payable = 180,000 - 170,000 = 10,000.00
        // Net Payable to FBR = 10,000 + 4,000 = 14,000.00
        assertThat(summary.getTaxpayerCategory()).isEqualTo("COMPANY");
        assertThat(summary.getSection8bCapPercentage()).isEqualByComparingTo("100.00");
        assertThat(summary.getMaxAllowableInputTax()).isEqualByComparingTo("170000.00");
        assertThat(summary.getInputTaxCarriedForward()).isEqualByComparingTo("0.00");
        assertThat(summary.getNetSalesTaxPayable()).isEqualByComparingTo("10000.00");
        assertThat(summary.getNetPayableToFBR()).isEqualByComparingTo("14000.00");
    }

    @Test
    @DisplayName("UC 7c AOP Category: Bound by Section 8B 90% Cap")
    void testAopBoundBySection8BCap() {
        store.setTaxpayerCategory(TaxpayerCategory.AOP);

        // A = 100,000.00, B = 95,000.00
        final TaxLedger outputSt = createEntry(TaxLedgerDirection.OUTPUT, "SALES_TAX", new BigDecimal("555555.56"), new BigDecimal("100000.00"), true, false);
        final TaxLedger inputSt = createEntry(TaxLedgerDirection.INPUT, "SALES_TAX", new BigDecimal("527777.78"), new BigDecimal("95000.00"), true, false);

        when(taxLedgerRepository.findByStoreIdAndTaxPeriodOrderByOccurredAtAsc(storeId, taxPeriod))
                .thenReturn(List.of(outputSt, inputSt));

        final TaxSummaryDTO summary = taxLedgerService.calculateTaxSummary(store, taxPeriod);

        // Cap = 0.90 * 100,000 = 90,000.00. C = 90,000.00. Carried forward = 5,000.00
        assertThat(summary.getMaxAllowableInputTax()).isEqualByComparingTo("90000.00");
        assertThat(summary.getInputTaxCarriedForward()).isEqualByComparingTo("5000.00");
        assertThat(summary.getNetSalesTaxPayable()).isEqualByComparingTo("10000.00");
        assertThat(summary.getNetPayableToFBR()).isEqualByComparingTo("10000.00");
    }

    @Test
    @DisplayName("Input Tax Less than 90% Output Tax: Fully Absorbed with Zero Carried Forward")
    void testInputTaxLessThanCapFullyAbsorbed() {
        store.setTaxpayerCategory(TaxpayerCategory.INDIVIDUAL);

        // A = 100,000.00 (90% is 90,000). B = 60,000.00 (less than cap)
        final TaxLedger outputSt = createEntry(TaxLedgerDirection.OUTPUT, "SALES_TAX", new BigDecimal("555555.56"), new BigDecimal("100000.00"), true, false);
        final TaxLedger inputSt = createEntry(TaxLedgerDirection.INPUT, "SALES_TAX", new BigDecimal("333333.33"), new BigDecimal("60000.00"), true, false);

        when(taxLedgerRepository.findByStoreIdAndTaxPeriodOrderByOccurredAtAsc(storeId, taxPeriod))
                .thenReturn(List.of(outputSt, inputSt));

        final TaxSummaryDTO summary = taxLedgerService.calculateTaxSummary(store, taxPeriod);

        assertThat(summary.getMaxAllowableInputTax()).isEqualByComparingTo("60000.00");
        assertThat(summary.getInputTaxCarriedForward()).isEqualByComparingTo("0.00");
        assertThat(summary.getNetSalesTaxPayable()).isEqualByComparingTo("40000.00");
        assertThat(summary.getNetPayableToFBR()).isEqualByComparingTo("40000.00");
    }

    @Test
    @DisplayName("Statutory Rule: Further Tax is Non-Adjustable even when Output Tax is fully covered")
    void testFurtherTaxNonAdjustableMustBePaidInCash() {
        store.setTaxpayerCategory(TaxpayerCategory.INDIVIDUAL);

        // A = 50,000.00 Output Tax, B = 50,000.00 Input Tax, E = 8,000.00 Further Tax
        final TaxLedger outputSt = createEntry(TaxLedgerDirection.OUTPUT, "SALES_TAX", new BigDecimal("277777.78"), new BigDecimal("50000.00"), true, false);
        final TaxLedger inputSt = createEntry(TaxLedgerDirection.INPUT, "SALES_TAX", new BigDecimal("277777.78"), new BigDecimal("50000.00"), true, false);
        final TaxLedger furtherTax = createEntry(TaxLedgerDirection.OUTPUT, "FURTHER_TAX", new BigDecimal("200000.00"), new BigDecimal("8000.00"), true, false);

        when(taxLedgerRepository.findByStoreIdAndTaxPeriodOrderByOccurredAtAsc(storeId, taxPeriod))
                .thenReturn(List.of(outputSt, inputSt, furtherTax));

        final TaxSummaryDTO summary = taxLedgerService.calculateTaxSummary(store, taxPeriod);

        // Cap = 0.90 * 50,000 = 45,000. C = 45,000. Carried forward = 5,000
        // Net ST payable = 50,000 - 45,000 = 5,000.
        // Further Tax = 8,000 (100% added, non-adjustable against input tax)
        // Net Payable to FBR = 5,000 + 8,000 = 13,000.00
        assertThat(summary.getFurtherTaxPayable()).isEqualByComparingTo("8000.00");
        assertThat(summary.getNetPayableToFBR()).isEqualByComparingTo("13000.00");
    }

    @Test
    @DisplayName("Inadmissible Input Tax is excluded from B")
    void testInadmissibleInputTaxExcluded() {
        store.setTaxpayerCategory(TaxpayerCategory.INDIVIDUAL);

        final TaxLedger outputSt = createEntry(TaxLedgerDirection.OUTPUT, "SALES_TAX", new BigDecimal("100000.00"), new BigDecimal("18000.00"), true, false);
        // Admissible input tax = 5,000
        final TaxLedger admInput = createEntry(TaxLedgerDirection.INPUT, "SALES_TAX", new BigDecimal("27777.78"), new BigDecimal("5000.00"), true, false);
        // Inadmissible input tax = 3,000 (Section 73 cash payment violation)
        final TaxLedger inadmInput = createEntry(TaxLedgerDirection.INPUT, "SALES_TAX", new BigDecimal("16666.67"), new BigDecimal("3000.00"), false, true);

        when(taxLedgerRepository.findByStoreIdAndTaxPeriodOrderByOccurredAtAsc(storeId, taxPeriod))
                .thenReturn(List.of(outputSt, admInput, inadmInput));

        final TaxSummaryDTO summary = taxLedgerService.calculateTaxSummary(store, taxPeriod);

        // Total eligible input tax must only include admissible (5,000), not inadmissible (3,000)
        assertThat(summary.getTotalEligibleInputTax()).isEqualByComparingTo("5000.00");
        assertThat(summary.getMaxAllowableInputTax()).isEqualByComparingTo("5000.00");
        assertThat(summary.getNetSalesTaxPayable()).isEqualByComparingTo("13000.00");
    }

    private TaxLedger createEntry(final TaxLedgerDirection direction, final String taxType,
                                  final BigDecimal base, final BigDecimal amount,
                                  final boolean recoverable, final boolean inadmissible) {
        final TaxLedger l = new TaxLedger();
        l.setId(UUID.randomUUID());
        l.setStore(store);
        l.setTaxPeriod(taxPeriod);
        l.setDirection(direction);
        l.setTaxType(taxType);
        l.setTaxableBase(base);
        l.setTaxAmount(amount);
        l.setTaxRate(new BigDecimal("18.0000"));
        l.setIsRecoverable(recoverable);
        l.setIsInadmissible(inadmissible);
        l.setTransactionType(direction == TaxLedgerDirection.OUTPUT ? TaxLedgerTransactionType.SALE : TaxLedgerTransactionType.PURCHASE);
        l.setInvoiceNumber("INV-TEST");
        l.setPartyType(PartyType.CUSTOMER);
        l.setPartyRegistrationStatus(TaxRegistrationStatus.REGISTERED);
        l.setOccurredAt(OffsetDateTime.now(ZoneOffset.UTC));
        return l;
    }
}
