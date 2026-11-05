export interface AnnexureCRow {
  readonly buyerRegistrationStatus: string;
  readonly buyerIdentifier: string;
  readonly buyerStrn: string;
  readonly buyerName: string;
  readonly buyerType: string;
  readonly buyerProvince: string;
  readonly documentType: string;
  readonly documentNumber: string;
  readonly documentDate: string;
  readonly pctCode: string;
  readonly saleType: string;
  readonly taxRate: string;
  readonly taxableValue: string;
  readonly salesTax: string;
  readonly furtherTax: string;
  readonly extraTax: string;
  readonly salesTaxWithheld: string;
  readonly totalInvoiceValue: string;
}

export interface AnnexureCSummary {
  readonly totalRegisteredTaxableValue: string;
  readonly totalRegisteredSalesTax: string;
  readonly totalUnregisteredTaxableValue: string;
  readonly totalUnregisteredSalesTax: string;
  readonly totalUnregisteredFurtherTax: string;
  readonly totalThirdScheduleTaxableValue: string;
  readonly totalThirdScheduleSalesTax: string;
  readonly totalExemptZeroRatedTaxableValue: string;
  readonly totalOutputSalesTaxPayable: string;
  readonly totalFurtherTaxPayable: string;
}

export interface AnnexureCReportData {
  readonly taxPeriod: string;
  readonly storeName: string;
  readonly storeNtn: string;
  readonly storeStrn: string;
  readonly rows: readonly AnnexureCRow[];
  readonly summary: AnnexureCSummary;
}

export interface TaxSummaryData {
  readonly taxPeriod: string;
  readonly storeStrn: string;
  readonly taxpayerCategory: "INDIVIDUAL" | "AOP" | "COMPANY" | string;
  readonly totalOutputTax: string;
  readonly totalEligibleInputTax: string;
  readonly section8bCapPercentage: string;
  readonly maxAllowableInputTax: string;
  readonly inputTaxCarriedForward: string;
  readonly netSalesTaxPayable: string;
  readonly furtherTaxPayable: string;
  readonly salesTaxWithheldByBuyers: string;
  readonly netPayableToFBR: string;
}

export type WithholdingTypeFilter = "ALL" | "INCOME_TAX" | "SALES_TAX";

export interface WithholdingStatementRow {
  readonly serialNumber: number;
  readonly withholdingType: string;
  readonly documentNumber: string;
  readonly documentDate: string;
  readonly partyType: string;
  readonly partyName: string;
  readonly partyNtnCnic: string;
  readonly partyStrn: string;
  readonly partyRegistrationStatus: string;
  readonly taxableBase: string;
  readonly taxRate: string;
  readonly taxAmount: string;
}

export interface WithholdingStatementSummary {
  readonly totalEntries: number;
  readonly totalTaxableBase: string;
  readonly totalSalesTaxWithheld: string;
  readonly totalIncomeTaxWithheld: string;
  readonly grandTotalWithheld: string;
}

export interface WithholdingStatementData {
  readonly taxPeriod: string;
  readonly statementType: WithholdingTypeFilter;
  readonly storeName: string;
  readonly storeNtn: string;
  readonly storeStrn: string;
  readonly rows: readonly WithholdingStatementRow[];
  readonly summary: WithholdingStatementSummary;
}

export interface AnnexureARow {
  readonly supplierRegistrationStatus: string;
  readonly supplierNtn: string;
  readonly supplierStrn: string;
  readonly supplierName: string;
  readonly supplierInvoiceNumber: string;
  readonly invoiceDate: string;
  readonly pctCode: string;
  readonly taxRate: string;
  readonly purchaseValue: string;
  readonly salesTaxPaid: string;
  readonly admissibilityStatus: "Admissible" | "Inadmissible" | string;
  readonly inadmissibleReason: string;
  readonly recoverableInputTax: string;
}

export interface AnnexureASummary {
  readonly totalPurchaseValue: string;
  readonly totalInputTaxPaid: string;
  readonly totalAdmissibleInputTax: string;
  readonly totalInadmissibleInputTax: string;
  readonly inadmissibleByReason: Record<string, string>;
}

export interface AnnexureAReportData {
  readonly taxPeriod: string;
  readonly storeName: string;
  readonly storeNtn: string;
  readonly storeStrn: string;
  readonly rows: readonly AnnexureARow[];
  readonly summary: AnnexureASummary;
}

