import {
  fromScaled,
  toScaled,
} from "../../../shared/utils/decimal";
import {
  AnnexureAReportData,
  AnnexureARow,
  AnnexureASummary,
  AnnexureCReportData,
  AnnexureCRow,
  AnnexureCSummary,
  TaxSummaryData,
  WithholdingStatementData,
  WithholdingStatementRow,
  WithholdingStatementSummary,
  WithholdingTypeFilter,
} from "../models/tax-reports.model";
import { TaxLedgerRecord } from "../../../core/powersync/app-schema";

function toCents(val: string | number | null | undefined): bigint {
  if (val === null || val === undefined || val === "") return 0n;
  try {
    return toScaled(val, 2);
  } catch {
    return 0n;
  }
}

function fromCents(cents: bigint): string {
  return fromScaled(cents, 2);
}

function csvEscape(val: string | number | null | undefined): string {
  if (val === null || val === undefined) return '""';
  const str = String(val);
  if (
    str.includes(",") ||
    str.includes('"') ||
    str.includes("\n") ||
    str.includes("\r")
  ) {
    return `"${str.replace(/"/g, '""')}"`;
  }
  return str;
}

export function calculateAnnexureCFromLedgers(
  store: { name?: string | null; ntn?: string | null; strn?: string | null },
  taxPeriod: string,
  ledgers: readonly TaxLedgerRecord[],
): AnnexureCReportData {
  // Only process OUTPUT ledgers
  const outputLedgers = ledgers.filter((l) => l.direction === "OUTPUT");

  // Group by (document_id + "_" + (document_item_id || id) + "_" + transaction_type)
  const grouped = new Map<string, TaxLedgerRecord[]>();
  for (const l of outputLedgers) {
    const docItemId = l.document_item_id ?? l.id;
    const key = `${l.document_id}_${docItemId}_${l.transaction_type}`;
    const list = grouped.get(key) ?? [];
    list.push(l);
    grouped.set(key, list);
  }

  const rows: AnnexureCRow[] = [];
  let regTaxableCents = 0n;
  let regSalesTaxCents = 0n;
  let unregTaxableCents = 0n;
  let unregSalesTaxCents = 0n;
  let unregFurtherTaxCents = 0n;
  let thirdTaxableCents = 0n;
  let thirdSalesTaxCents = 0n;
  let exemptTaxableCents = 0n;
  let totalOutputSalesTaxCents = 0n;
  let totalFurtherTaxCents = 0n;

  for (const group of grouped.values()) {
    const primary =
      group.find(
        (e) => (e.tax_type ?? "").toUpperCase() === "SALES_TAX",
      ) ?? group[0];

    const regStatus = (primary.party_registration_status ?? "UNREGISTERED").toUpperCase();
    const isRegistered = regStatus === "REGISTERED";
    const buyerId =
      primary.party_ntn && primary.party_ntn.trim() !== ""
        ? primary.party_ntn.trim()
        : primary.party_cnic ?? "";
    const buyerStrn = primary.party_strn ?? "";
    const buyerName = primary.party_name ?? "";
    const buyerType = primary.buyer_type ?? "END_CONSUMER";
    const buyerProvince = primary.party_province ?? "PB";

    let docType = primary.transaction_type ?? "Sale Invoice";
    if (primary.transaction_type === "SALE") {
      docType = "Sale Invoice";
    } else if (
      primary.transaction_type === "VOID_SALE" ||
      primary.transaction_type === "SALE_RETURN"
    ) {
      docType = "Credit Note";
    }

    const docNum = primary.invoice_number ?? "";
    const docDate = primary.occurred_at
      ? primary.occurred_at.slice(0, 10)
      : "";
    const pctCode = primary.pct_code ?? "";
    const saleType = primary.sale_type ?? "Standard";

    let salesTaxRate = "0.00";
    let taxableCents = 0n;
    let salesTaxCents = 0n;
    let furtherTaxCents = 0n;
    let extraTaxCents = 0n;
    let withheldCents = 0n;

    for (const l of group) {
      const type = (l.tax_type ?? "").toUpperCase();
      const amountCents = toCents(l.tax_amount);
      if (type === "SALES_TAX") {
        salesTaxRate = l.tax_rate ?? "0.00";
        taxableCents = toCents(l.taxable_base);
        salesTaxCents += amountCents;
      } else if (type === "FURTHER_TAX") {
        furtherTaxCents += amountCents;
      } else if (type === "EXTRA_TAX") {
        extraTaxCents += amountCents;
      } else if (
        type === "SALES_TAX_WITHHELD" ||
        type === "SALES_TAX_WITHHOLDING"
      ) {
        withheldCents += amountCents;
      }
    }

    if (taxableCents === 0n && group.length > 0) {
      taxableCents = toCents(group[0].taxable_base);
    }

    const totalInvoiceCents =
      taxableCents + salesTaxCents + furtherTaxCents + extraTaxCents;

    rows.push({
      buyerRegistrationStatus: regStatus,
      buyerIdentifier: buyerId,
      buyerStrn,
      buyerName,
      buyerType,
      buyerProvince,
      documentType: docType,
      documentNumber: docNum,
      documentDate: docDate,
      pctCode,
      saleType,
      taxRate: salesTaxRate,
      taxableValue: fromCents(taxableCents),
      salesTax: fromCents(salesTaxCents),
      furtherTax: fromCents(furtherTaxCents),
      extraTax: fromCents(extraTaxCents),
      salesTaxWithheld: fromCents(withheldCents),
      totalInvoiceValue: fromCents(totalInvoiceCents),
    });

    if (isRegistered) {
      regTaxableCents += taxableCents;
      regSalesTaxCents += salesTaxCents;
    } else {
      unregTaxableCents += taxableCents;
      unregSalesTaxCents += salesTaxCents;
      unregFurtherTaxCents += furtherTaxCents;
    }

    const saleTypeUpper = saleType.toUpperCase();
    if (saleTypeUpper.includes("THIRD")) {
      thirdTaxableCents += taxableCents;
      thirdSalesTaxCents += salesTaxCents;
    }

    if (
      saleTypeUpper.includes("EXEMPT") ||
      saleTypeUpper.includes("ZERO") ||
      parseFloat(salesTaxRate) === 0
    ) {
      exemptTaxableCents += taxableCents;
    }

    totalOutputSalesTaxCents += salesTaxCents;
    totalFurtherTaxCents += furtherTaxCents;
  }

  const summary: AnnexureCSummary = {
    totalRegisteredTaxableValue: fromCents(regTaxableCents),
    totalRegisteredSalesTax: fromCents(regSalesTaxCents),
    totalUnregisteredTaxableValue: fromCents(unregTaxableCents),
    totalUnregisteredSalesTax: fromCents(unregSalesTaxCents),
    totalUnregisteredFurtherTax: fromCents(unregFurtherTaxCents),
    totalThirdScheduleTaxableValue: fromCents(thirdTaxableCents),
    totalThirdScheduleSalesTax: fromCents(thirdSalesTaxCents),
    totalExemptZeroRatedTaxableValue: fromCents(exemptTaxableCents),
    totalOutputSalesTaxPayable: fromCents(totalOutputSalesTaxCents),
    totalFurtherTaxPayable: fromCents(totalFurtherTaxCents),
  };

  return {
    taxPeriod,
    storeName: store.name ?? "Store",
    storeNtn: store.ntn ?? "",
    storeStrn: store.strn ?? "",
    rows,
    summary,
  };
}

export function calculateTaxSummaryFromLedgers(
  store: { strn?: string | null; taxpayerCategory?: string | null },
  taxPeriod: string,
  ledgers: readonly TaxLedgerRecord[],
): TaxSummaryData {
  let outputTaxCents = 0n;
  let furtherTaxCents = 0n;
  let salesTaxWithheldCents = 0n;
  let eligibleInputCents = 0n;

  for (const l of ledgers) {
    const type = (l.tax_type ?? "").toUpperCase();
    const amountCents = toCents(l.tax_amount);

    if (l.direction === "OUTPUT") {
      if (type === "SALES_TAX") {
        outputTaxCents += amountCents;
      } else if (type === "FURTHER_TAX") {
        furtherTaxCents += amountCents;
      } else if (
        type === "SALES_TAX_WITHHELD" ||
        type === "SALES_TAX_WITHHOLDING"
      ) {
        salesTaxWithheldCents += amountCents;
      }
    } else if (l.direction === "INPUT") {
      const isRecoverable = l.is_recoverable === 1 || l.is_recoverable === (true as unknown as number);
      const isInadmissible = l.is_inadmissible === 1 || l.is_inadmissible === (true as unknown as number);
      if (type === "SALES_TAX" && isRecoverable && !isInadmissible) {
        eligibleInputCents += amountCents;
      }
    }
  }

  const category = (store.taxpayerCategory ?? "INDIVIDUAL").toUpperCase();
  const isCompany = category === "COMPANY";

  let section8bCapPercentage = "90.00";
  let maxAllowableInputCents = 0n;
  let carriedForwardCents = 0n;

  if (isCompany) {
    section8bCapPercentage = "100.00";
    maxAllowableInputCents = eligibleInputCents;
    carriedForwardCents = 0n;
  } else {
    section8bCapPercentage = "90.00";
    // 90% cap on total output tax (round half-up)
    const capCents = (outputTaxCents * 90n + 50n) / 100n;
    maxAllowableInputCents =
      eligibleInputCents < capCents ? eligibleInputCents : capCents;
    const diff = eligibleInputCents - maxAllowableInputCents;
    carriedForwardCents = diff > 0n ? diff : 0n;
  }

  const netSalesTaxPayableCents =
    outputTaxCents > maxAllowableInputCents
      ? outputTaxCents - maxAllowableInputCents
      : 0n;

  const netPayableFbrCents =
    netSalesTaxPayableCents + furtherTaxCents - salesTaxWithheldCents;

  return {
    taxPeriod,
    storeStrn: store.strn ?? "",
    taxpayerCategory: category,
    totalOutputTax: fromCents(outputTaxCents),
    totalEligibleInputTax: fromCents(eligibleInputCents),
    section8bCapPercentage,
    maxAllowableInputTax: fromCents(maxAllowableInputCents),
    inputTaxCarriedForward: fromCents(carriedForwardCents),
    netSalesTaxPayable: fromCents(netSalesTaxPayableCents),
    furtherTaxPayable: fromCents(furtherTaxCents),
    salesTaxWithheldByBuyers: fromCents(salesTaxWithheldCents),
    netPayableToFBR: fromCents(netPayableFbrCents),
  };
}

export function calculateWithholdingStatementFromLedgers(
  store: { name?: string | null; ntn?: string | null; strn?: string | null },
  taxPeriod: string,
  typeFilter: WithholdingTypeFilter,
  ledgers: readonly TaxLedgerRecord[],
): WithholdingStatementData {
  const type = typeFilter || "ALL";
  const rows: WithholdingStatementRow[] = [];
  let serial = 1;

  let totalTaxableBaseCents = 0n;
  let totalSalesTaxWithheldCents = 0n;
  let totalIncomeTaxWithheldCents = 0n;

  for (const l of ledgers) {
    const taxType = (l.tax_type ?? "").toUpperCase();
    const isSalesTaxWht =
      taxType === "SALES_TAX_WITHHELD" || taxType === "SALES_TAX_WITHHOLDING";
    const isIncomeTaxWht =
      taxType === "INCOME_TAX_WITHHELD" || taxType === "INCOME_TAX_WITHHOLDING";

    if (!isSalesTaxWht && !isIncomeTaxWht) continue;
    if (type === "SALES_TAX" && !isSalesTaxWht) continue;
    if (type === "INCOME_TAX" && !isIncomeTaxWht) continue;

    const whtLabel = isSalesTaxWht
      ? "Sales Tax Withholding (11th Sched)"
      : "Income Tax Withholding (Sec 153)";

    const ntnCnic =
      l.party_ntn && l.party_ntn.trim() !== ""
        ? l.party_ntn.trim()
        : l.party_cnic ?? "";

    const baseCents = toCents(l.taxable_base);
    const amountCents = toCents(l.tax_amount);

    rows.push({
      serialNumber: serial++,
      withholdingType: whtLabel,
      documentNumber: l.invoice_number ?? "",
      documentDate: l.occurred_at ? l.occurred_at.slice(0, 10) : "",
      partyType: l.party_type ?? "",
      partyName: l.party_name ?? "",
      partyNtnCnic: ntnCnic,
      partyStrn: l.party_strn ?? "",
      partyRegistrationStatus: l.party_registration_status ?? "",
      taxableBase: fromCents(baseCents),
      taxRate: l.tax_rate ?? "0.00",
      taxAmount: fromCents(amountCents),
    });

    totalTaxableBaseCents += baseCents;
    if (isSalesTaxWht) {
      totalSalesTaxWithheldCents += amountCents;
    } else {
      totalIncomeTaxWithheldCents += amountCents;
    }
  }

  const grandTotalWithheldCents =
    totalSalesTaxWithheldCents + totalIncomeTaxWithheldCents;

  const summary: WithholdingStatementSummary = {
    totalEntries: rows.length,
    totalTaxableBase: fromCents(totalTaxableBaseCents),
    totalSalesTaxWithheld: fromCents(totalSalesTaxWithheldCents),
    totalIncomeTaxWithheld: fromCents(totalIncomeTaxWithheldCents),
    grandTotalWithheld: fromCents(grandTotalWithheldCents),
  };

  return {
    taxPeriod,
    statementType: type,
    storeName: store.name ?? "Store",
    storeNtn: store.ntn ?? "",
    storeStrn: store.strn ?? "",
    rows,
    summary,
  };
}

export function calculateAnnexureAFromLedgers(
  store: { name?: string | null; ntn?: string | null; strn?: string | null },
  taxPeriod: string,
  ledgers: readonly TaxLedgerRecord[],
): AnnexureAReportData {
  const inputLedgers = ledgers.filter((l) => l.direction === "INPUT");
  const rows: AnnexureARow[] = [];

  let totalPurchaseCents = 0n;
  let totalInputTaxCents = 0n;
  let totalAdmissibleCents = 0n;
  let totalInadmissibleCents = 0n;
  const inadmissibleMap = new Map<string, bigint>();

  for (const l of inputLedgers) {
    const isRecoverable = l.is_recoverable === 1 || l.is_recoverable === (true as unknown as number);
    const isInadmissible = l.is_inadmissible === 1 || l.is_inadmissible === (true as unknown as number);
    const inadmissible = isInadmissible || !isRecoverable;

    const admissibilityStatus = inadmissible ? "Inadmissible" : "Admissible";
    const inadmissibleReason =
      l.inadmissible_reason ??
      (inadmissible ? "Inadmissible under Section 8" : "—");

    const purchaseCents = toCents(l.taxable_base);
    const taxPaidCents = toCents(l.tax_amount);
    const recoverableCents = inadmissible ? 0n : taxPaidCents;

    rows.push({
      supplierRegistrationStatus: l.party_registration_status ?? "UNREGISTERED",
      supplierNtn: l.party_ntn ?? "",
      supplierStrn: l.party_strn ?? "",
      supplierName: l.party_name ?? "",
      supplierInvoiceNumber: l.invoice_number ?? "",
      invoiceDate: l.occurred_at ? l.occurred_at.slice(0, 10) : "",
      pctCode: l.pct_code ?? "",
      taxRate: l.tax_rate ?? "0.00",
      purchaseValue: fromCents(purchaseCents),
      salesTaxPaid: fromCents(taxPaidCents),
      admissibilityStatus,
      inadmissibleReason,
      recoverableInputTax: fromCents(recoverableCents),
    });

    totalPurchaseCents += purchaseCents;
    totalInputTaxCents += taxPaidCents;

    if (inadmissible) {
      totalInadmissibleCents += taxPaidCents;
      const prev = inadmissibleMap.get(inadmissibleReason) ?? 0n;
      inadmissibleMap.set(inadmissibleReason, prev + taxPaidCents);
    } else {
      totalAdmissibleCents += taxPaidCents;
    }
  }

  const inadmissibleByReason: Record<string, string> = {};
  for (const [reason, cents] of inadmissibleMap.entries()) {
    inadmissibleByReason[reason] = fromCents(cents);
  }

  const summary: AnnexureASummary = {
    totalPurchaseValue: fromCents(totalPurchaseCents),
    totalInputTaxPaid: fromCents(totalInputTaxCents),
    totalAdmissibleInputTax: fromCents(totalAdmissibleCents),
    totalInadmissibleInputTax: fromCents(totalInadmissibleCents),
    inadmissibleByReason,
  };

  return {
    taxPeriod,
    storeName: store.name ?? "Store",
    storeNtn: store.ntn ?? "",
    storeStrn: store.strn ?? "",
    rows,
    summary,
  };
}

export function buildAnnexureCCsv(data: AnnexureCReportData): string {
  const lines: string[] = [];
  lines.push(`Store: ${csvEscape(data.storeName)} (NTN: ${csvEscape(data.storeNtn)}, STRN: ${csvEscape(data.storeStrn)})`);
  lines.push("Annexure C - Sales Tax Register");
  lines.push(`Tax Period: ${data.taxPeriod}`);
  lines.push(`Generated At: ${new Date().toISOString()}`);
  lines.push("");
  lines.push(
    "Buyer Registration Status,Buyer NTN/CNIC,Buyer STRN,Buyer Name,Buyer Type,Buyer Province,Document Type,Document Number,Document Date,HS / PCT Code,Sale Type,Tax Rate,Taxable Value,Sales Tax Applicable,Further Tax,Extra Tax,Sales Tax Withheld at Source,Total Invoice Value",
  );

  for (const r of data.rows) {
    lines.push(
      [
        csvEscape(r.buyerRegistrationStatus),
        csvEscape(r.buyerIdentifier),
        csvEscape(r.buyerStrn),
        csvEscape(r.buyerName),
        csvEscape(r.buyerType),
        csvEscape(r.buyerProvince),
        csvEscape(r.documentType),
        csvEscape(r.documentNumber),
        csvEscape(r.documentDate),
        csvEscape(r.pctCode),
        csvEscape(r.saleType),
        r.taxRate,
        r.taxableValue,
        r.salesTax,
        r.furtherTax,
        r.extraTax,
        r.salesTaxWithheld,
        r.totalInvoiceValue,
      ].join(","),
    );
  }

  lines.push("");
  lines.push("Summary Totals:");
  const s = data.summary;
  lines.push(`Total Supplies to Registered Persons (Taxable Value),${s.totalRegisteredTaxableValue}`);
  lines.push(`Total Supplies to Registered Persons (Sales Tax),${s.totalRegisteredSalesTax}`);
  lines.push(`Total Supplies to Unregistered Persons (Taxable Value),${s.totalUnregisteredTaxableValue}`);
  lines.push(`Total Supplies to Unregistered Persons (Sales Tax),${s.totalUnregisteredSalesTax}`);
  lines.push(`Total Supplies to Unregistered Persons (Further Tax),${s.totalUnregisteredFurtherTax}`);
  lines.push(`Total Third Schedule Supplies (Taxable Value),${s.totalThirdScheduleTaxableValue}`);
  lines.push(`Total Third Schedule Supplies (Sales Tax),${s.totalThirdScheduleSalesTax}`);
  lines.push(`Total Exempt & Zero-Rated Supplies (Taxable Value),${s.totalExemptZeroRatedTaxableValue}`);
  lines.push(`Total Output Sales Tax Payable,${s.totalOutputSalesTaxPayable}`);
  lines.push(`Total Further Tax Payable (non-adjustable),${s.totalFurtherTaxPayable}`);

  return lines.join("\n");
}

export function buildAnnexureACsv(data: AnnexureAReportData): string {
  const lines: string[] = [];
  lines.push(`Store: ${csvEscape(data.storeName)} (NTN: ${csvEscape(data.storeNtn)}, STRN: ${csvEscape(data.storeStrn)})`);
  lines.push("Annexure A - Purchase Tax Register");
  lines.push(`Tax Period: ${data.taxPeriod}`);
  lines.push(`Generated At: ${new Date().toISOString()}`);
  lines.push("");
  lines.push(
    "Supplier Registration Status,Supplier NTN,Supplier STRN,Supplier Name,Supplier Invoice Number,Invoice Date,HS / PCT Code,Tax Rate,Value of Purchases,Sales Tax Paid,Admissibility Status,Inadmissible Reason,Recoverable Input Tax",
  );

  for (const r of data.rows) {
    lines.push(
      [
        csvEscape(r.supplierRegistrationStatus),
        csvEscape(r.supplierNtn),
        csvEscape(r.supplierStrn),
        csvEscape(r.supplierName),
        csvEscape(r.supplierInvoiceNumber),
        csvEscape(r.invoiceDate),
        csvEscape(r.pctCode),
        r.taxRate,
        r.purchaseValue,
        r.salesTaxPaid,
        csvEscape(r.admissibilityStatus),
        csvEscape(r.inadmissibleReason),
        r.recoverableInputTax,
      ].join(","),
    );
  }

  lines.push("");
  lines.push("Summary Totals:");
  const s = data.summary;
  lines.push(`Total Value of Purchases,${s.totalPurchaseValue}`);
  lines.push(`Total Input Tax Paid,${s.totalInputTaxPaid}`);
  lines.push(`Total Admissible Input Tax,${s.totalAdmissibleInputTax}`);
  lines.push(`Total Inadmissible Input Tax,${s.totalInadmissibleInputTax}`);

  const reasons = Object.entries(s.inadmissibleByReason);
  if (reasons.length > 0) {
    lines.push("Inadmissible Tax Breakdown by Reason:");
    for (const [reason, amount] of reasons) {
      lines.push(`  ${csvEscape(reason)},${amount}`);
    }
  }

  return lines.join("\n");
}

export function buildWithholdingStatementCsv(
  data: WithholdingStatementData,
): string {
  const lines: string[] = [];
  lines.push(
    `Store: ${csvEscape(data.storeName)} (NTN: ${csvEscape(data.storeNtn)}, STRN: ${csvEscape(data.storeStrn)})`,
  );
  lines.push(
    `Withholding Tax Statement (Scope: ${csvEscape(data.statementType)})`,
  );
  lines.push(`Tax Period: ${data.taxPeriod}`);
  lines.push(`Generated At: ${new Date().toISOString()}`);
  lines.push("");
  lines.push(
    "Serial Number,Withholding Type,Document Number,Document Date,Party Type,Party Name,Party NTN/CNIC,Party STRN,Party Registration Status,Gross Taxable Value,Withholding Tax Rate,Withheld Amount",
  );

  for (const r of data.rows) {
    lines.push(
      [
        r.serialNumber,
        csvEscape(r.withholdingType),
        csvEscape(r.documentNumber),
        csvEscape(r.documentDate),
        csvEscape(r.partyType),
        csvEscape(r.partyName),
        csvEscape(r.partyNtnCnic),
        csvEscape(r.partyStrn),
        csvEscape(r.partyRegistrationStatus),
        r.taxableBase,
        r.taxRate,
        r.taxAmount,
      ].join(","),
    );
  }

  lines.push("");
  lines.push("Summary Totals:");
  const s = data.summary;
  lines.push(`Total Entries,${s.totalEntries}`);
  lines.push(`Total Taxable Base,${s.totalTaxableBase}`);
  lines.push(
    `Total Sales Tax Withheld (11th Schedule),${s.totalSalesTaxWithheld}`,
  );
  lines.push(`Total Income Tax Withheld (Section 153),${s.totalIncomeTaxWithheld}`);
  lines.push(`Grand Total Withholding Tax,${s.grandTotalWithheld}`);

  return lines.join("\n");
}
