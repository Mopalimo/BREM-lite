import { calculateDueDate, calculateLoanAmounts } from "../functions/_shared/loan_terms.ts";

Deno.test("month-end due dates clamp instead of rolling into the following month", () => {
  const due = calculateDueDate(new Date("2026-01-31T12:00:00.000Z"), 1, "MONTHS");
  if (due.toISOString() !== "2026-02-28T12:00:00.000Z") throw new Error(`Expected February 28, got ${due.toISOString()}`);
});

Deno.test("leap-day annual due dates clamp to February 28 in a non-leap year", () => {
  const due = calculateDueDate(new Date("2024-02-29T09:30:00.000Z"), 1, "YEARS");
  if (due.toISOString() !== "2025-02-28T09:30:00.000Z") throw new Error(`Expected February 28, got ${due.toISOString()}`);
});

Deno.test("day and week due dates preserve the UTC time", () => {
  const start = new Date("2026-12-08T08:15:00.000Z");
  if (calculateDueDate(start, 10, "DAYS").toISOString() !== "2026-12-18T08:15:00.000Z") throw new Error("Incorrect day due date.");
  if (calculateDueDate(start, 2, "WEEKS").toISOString() !== "2026-12-22T08:15:00.000Z") throw new Error("Incorrect week due date.");
});

Deno.test("monthly flat interest matches the agreed simple-interest convention", () => {
  const amounts = calculateLoanAmounts(100000, 1000, 3, "MONTHS");
  if (amounts.interest_minor !== 30000 || amounts.total_payable_minor !== 130000) throw new Error("Monthly flat-interest calculation is incorrect.");
});
