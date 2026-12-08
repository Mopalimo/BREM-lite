# BREM Lite cloud repayment validation

Run these checks against a non-production BREM Supabase project first. Never use GUNX credentials or project IDs.

## Preconditions
- Apply all BREM migrations through `20261207000100_brem_cloud_repayment_workflow.sql`.
- Deploy `submit-repayment-report`, `review-repayment-report`, and `record-lender-repayment`.
- Use two lender accounts and two customer accounts on separate Android devices.
- Create and accept a loan offer for each customer.

## Customer report
1. Sign in as Customer A and submit a cash payment report with a fresh request ID.
2. Verify the report appears as PENDING on Lender A's device.
3. Verify the displayed balance is unchanged while the report is PENDING.
4. Retry the same request ID with identical data; the server must return the original report, not create another.
5. Reuse the same request ID with a different amount, method, reference, note or date; the server must reject it.
6. Submit an electronic payment without a transaction reference; the server must reject it.

## Lender review and balance
1. Confirm a pending report after independently verifying receipt.
2. Verify the status becomes CONFIRMED and both customer and lender history show the same report.
3. Verify the balance decreases by exactly the confirmed amount on both devices.
4. Repeat the same confirmation; it must be idempotent and must not reduce the balance again.
5. Attempt to decline a report already confirmed; the server must reject the conflicting decision.
6. Decline a different pending report; verify the balance remains unchanged.
7. Attempt to confirm a report larger than the remaining balance; the server must reject it.
8. Submit two reports whose combined amount exceeds the balance and confirm them concurrently; at most the amount that fits may be confirmed.

## Lender-entered payment
1. Record a cash payment from Lender A's account.
2. Verify it appears as CONFIRMED in both customer and lender history.
3. Retry the same request ID and payload; it must return the original row.
4. Reuse that request ID with a different loan, amount, payment method or reference; the server must reject it.
5. Attempt an overpayment; the server must reject it.

## Tenant isolation
1. Sign in as Lender B and verify Customer A's loan and repayment report are not visible.
2. Attempt to review Customer A's report as Lender B; the server must return a not-found/forbidden response.
3. Sign in as Customer B and verify Customer A's reports are not visible or writable.

## Offline and device checks
- Disable internet, verify existing Room records remain readable and usable.
- Re-enable internet and verify the customer/lender cloud histories refresh.
- Confirm no duplicate records are created after a retry or app restart.
- Test the lender and customer flows on physical Android devices before a public release.

Record test account labels, build SHA, device model/Android version, result, and any failure. Do not store passwords, NIDA, or payment secrets in the test report.
