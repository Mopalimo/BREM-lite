export function calculateDueDate(start: Date, value: number, unit: string): Date {
  if (!Number.isInteger(value) || value < 1 || value > 1200) {
    throw new Error("Loan duration must be between 1 and 1200 units.");
  }
  const due = new Date(start.getTime());
  if (!Number.isFinite(due.getTime())) throw new Error("Invalid loan issue date.");
  if (unit === "DAYS") {
    due.setUTCDate(due.getUTCDate() + value);
  } else if (unit === "WEEKS") {
    due.setUTCDate(due.getUTCDate() + value * 7);
  } else if (unit === "MONTHS" || unit === "YEARS") {
    const months = unit === "YEARS" ? value * 12 : value;
    const originalDay = due.getUTCDate();
    due.setUTCDate(1);
    due.setUTCMonth(due.getUTCMonth() + months);
    const lastDay = new Date(Date.UTC(due.getUTCFullYear(), due.getUTCMonth() + 1, 0)).getUTCDate();
    due.setUTCDate(Math.min(originalDay, lastDay));
  } else {
    throw new Error("Invalid loan duration unit.");
  }
  return due;
}

export function calculateLoanAmounts(principal: number, monthlyBps: number, term: number, unit: string) {
  if (!Number.isSafeInteger(principal) || principal <= 0) throw new Error("Invalid loan principal.");
  if (!Number.isInteger(monthlyBps) || monthlyBps < 0 || monthlyBps > 100000) throw new Error("Invalid monthly interest rate.");
  if (!Number.isInteger(term) || term < 1 || term > 1200) throw new Error("Invalid loan duration.");
  let durationNumerator: bigint;
  let durationDenominator: bigint;
  if (unit === "DAYS") {
    durationNumerator = BigInt(term); durationDenominator = 30n;
  } else if (unit === "WEEKS") {
    durationNumerator = BigInt(term) * 7n; durationDenominator = 30n;
  } else if (unit === "MONTHS") {
    durationNumerator = BigInt(term); durationDenominator = 1n;
  } else if (unit === "YEARS") {
    durationNumerator = BigInt(term) * 12n; durationDenominator = 1n;
  } else {
    throw new Error("Invalid loan duration unit.");
  }
  const numerator = BigInt(principal) * BigInt(monthlyBps) * durationNumerator;
  const denominator = 10000n * durationDenominator;
  const interest = (numerator + denominator / 2n) / denominator;
  const total = BigInt(principal) + interest;
  if (total > BigInt(Number.MAX_SAFE_INTEGER)) throw new Error("Loan total is too large.");
  return { interest_minor: Number(interest), total_payable_minor: Number(total) };
}
