-- Repayment report writes must pass through the authenticated Edge Function.
-- It validates ownership, request idempotency and payment fields before inserting.
drop policy if exists "customer submits own repayment report" on public.brem_repayment_reports;
revoke insert on public.brem_repayment_reports from anon, authenticated;
