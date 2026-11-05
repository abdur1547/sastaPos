import { fromScaled, toScaled } from "../../shared/utils/decimal";

export interface CustomerStatementSummary {
  readonly openingBalance: string;
  readonly closingBalance: string;
  readonly totalDebits: string;
  readonly totalCredits: string;
  readonly netChange: string;
  readonly balanceCallout: string;
}

export const EMPTY_STATEMENT_SUMMARY: CustomerStatementSummary = {
  openingBalance: "0.00",
  closingBalance: "0.00",
  totalDebits: "0.00",
  totalCredits: "0.00",
  netChange: "0.00",
  balanceCallout: "Settled",
};

export interface CustomerStatementEntry {
  readonly id: string;
  readonly occurredAt: Date;
  readonly type: string;
  readonly referenceNumber: string | null;
  readonly description: string | null;
  readonly debit: string | null;
  readonly credit: string | null;
  readonly runningBalance: string;
  readonly voided: boolean;
}

export interface CustomerStatementData {
  readonly summary: CustomerStatementSummary;
  readonly entries: readonly CustomerStatementEntry[];
}

export const EMPTY_STATEMENT_DATA: CustomerStatementData = {
  summary: EMPTY_STATEMENT_SUMMARY,
  entries: [],
};

export function computeBalanceCallout(closingBalance: string): string {
  const scaled = toScaled(closingBalance, 2);
  if (scaled === 0n) {
    return "Settled";
  }
  return scaled > 0n
    ? `Customer owes you Rs ${fromScaled(scaled, 2)}`
    : `You owe customer Rs ${fromScaled(-scaled, 2)}`;
}

export function buildClientCustomerStatementCsv(
  data: CustomerStatementData,
  customerName: string,
  customerPhone: string | null | undefined,
  customerNtn: string | null | undefined,
  periodText: string,
): string {
  const lines: string[] = [];
  const esc = (s: string | null | undefined): string =>
    `"${(s ?? "").replace(/"/g, '""')}"`;

  lines.push(esc("CUSTOMER ACCOUNT STATEMENT"));
  lines.push([esc("Customer Name"), esc(customerName)].join(","));
  if (customerPhone) {
    lines.push([esc("Phone"), esc(customerPhone)].join(","));
  }
  if (customerNtn) {
    lines.push([esc("NTN"), esc(customerNtn)].join(","));
  }
  lines.push([esc("Period"), esc(periodText)].join(","));
  lines.push([esc("Generated At"), esc(new Date().toISOString().slice(0, 19).replace("T", " "))].join(","));
  lines.push("");

  // Summary
  lines.push(esc("--- ACCOUNT BALANCE SUMMARY ---"));
  lines.push([esc("Account Status"), esc(data.summary.balanceCallout)].join(","));
  lines.push([esc("Opening Balance (Rs)"), esc(data.summary.openingBalance)].join(","));
  lines.push([esc("Total Debits / Charges (Rs)"), esc(data.summary.totalDebits)].join(","));
  lines.push([esc("Total Credits / Payments (Rs)"), esc(data.summary.totalCredits)].join(","));
  lines.push([esc("Closing Balance (Rs)"), esc(data.summary.closingBalance)].join(","));
  lines.push("");

  // Table
  lines.push(esc("--- CHRONOLOGICAL STATEMENT TRANSACTIONS ---"));
  lines.push(
    [
      esc("Date & Time"),
      esc("Transaction Type"),
      esc("Reference #"),
      esc("Description"),
      esc("Debit (Rs)"),
      esc("Credit (Rs)"),
      esc("Running Balance (Rs)"),
      esc("Status"),
    ].join(","),
  );

  for (const entry of data.entries) {
    const dt = entry.occurredAt.toISOString().slice(0, 19).replace("T", " ");
    lines.push(
      [
        esc(dt),
        esc(entry.type),
        esc(entry.referenceNumber ?? ""),
        esc(entry.description ?? ""),
        esc(entry.debit ?? ""),
        esc(entry.credit ?? ""),
        esc(entry.runningBalance),
        esc(entry.voided ? "VOIDED" : "POSTED"),
      ].join(","),
    );
  }

  return "\uFEFF" + lines.join("\r\n");
}
