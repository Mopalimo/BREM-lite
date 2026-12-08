-- Give the BREM Edge Functions only the table privileges they use.
-- RLS stays enabled for app-facing roles; service_role is used only server-side.
grant usage on schema public to service_role;

grant select on public.brem_lenders to service_role;
grant select, insert, update on public.brem_customers to service_role;
grant select, insert, update on public.brem_customer_invites to service_role;
grant select, insert, update on public.brem_loan_offers to service_role;
grant select, insert, update on public.brem_repayment_reports to service_role;

-- These SECURITY INVOKER RPCs are called by authenticated Edge Functions
-- using service_role after validating the caller's JWT and lender ownership.
revoke all on function public.brem_review_repayment_report(uuid, uuid, text, text)
  from public, anon, authenticated;
revoke all on function public.brem_record_lender_repayment(uuid, uuid, bigint, timestamptz, text, text, text, uuid)
  from public, anon, authenticated;
grant execute on function public.brem_review_repayment_report(uuid, uuid, text, text)
  to service_role;
grant execute on function public.brem_record_lender_repayment(uuid, uuid, bigint, timestamptz, text, text, text, uuid)
  to service_role;
