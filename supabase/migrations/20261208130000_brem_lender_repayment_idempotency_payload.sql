-- Strengthen lender repayment idempotency: the same request ID must carry
-- the same complete business payload, not merely the same amount/method.
-- This is additive; do not edit the already-applied workflow migration.

create or replace function public.brem_record_lender_repayment(
  p_loan_id uuid,
  p_lender_user_id uuid,
  p_amount_minor bigint,
  p_paid_at timestamptz,
  p_payment_method text,
  p_transaction_reference text default null,
  p_note text default '',
  p_client_request_id uuid default gen_random_uuid()
)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
  v_loan public.brem_loan_offers%rowtype;
  v_existing public.brem_repayment_reports%rowtype;
  v_total_payable bigint;
  v_paid bigint;
  v_created public.brem_repayment_reports%rowtype;
  v_reference text := nullif(pg_catalog.btrim(coalesce(p_transaction_reference, '')), '');
  v_note text := left(pg_catalog.btrim(coalesce(p_note, '')), 1000);
begin
  if p_amount_minor is null or p_amount_minor <= 0 then
    raise exception 'Enter a valid repayment amount.' using errcode = '22023';
  end if;
  if p_paid_at is null then
    raise exception 'A repayment date is required for an idempotent request.' using errcode = '22023';
  end if;
  if p_client_request_id is null then
    raise exception 'A request ID is required.' using errcode = '22023';
  end if;
  if p_payment_method is null or p_payment_method not in ('CASH','MPESA','AIRTEL_MONEY','TIGO_PESA','HALOPESA','OTHER') then
    raise exception 'Invalid payment method.' using errcode = '22023';
  end if;
  if p_payment_method <> 'CASH' and v_reference is null then
    raise exception 'A transaction reference is required for electronic payments.' using errcode = '22023';
  end if;

  -- Locking the loan serializes same-loan retries and balance checks.
  select * into v_loan
  from public.brem_loan_offers
  where id = p_loan_id and lender_user_id = p_lender_user_id
  for update;

  if not found or v_loan.status <> 'ACCEPTED' then
    raise exception 'Accepted loan not found for this lender.' using errcode = '42501';
  end if;

  -- Serialize request-key checks across all loans belonging to this customer.
  -- The unique index remains the final database-level duplicate guard.
  perform 1
  from public.brem_customers
  where id = v_loan.customer_id
  for update;

  select * into v_existing
  from public.brem_repayment_reports
  where customer_id = v_loan.customer_id and client_request_id = p_client_request_id;

  if found then
    if v_existing.loan_id <> p_loan_id
       or v_existing.amount_minor <> p_amount_minor
       or v_existing.reported_paid_at is distinct from p_paid_at
       or v_existing.payment_method <> p_payment_method
       or v_existing.transaction_reference is distinct from v_reference
       or v_existing.note is distinct from v_note
       or v_existing.status <> 'CONFIRMED'
       or v_existing.reviewer_user_id is distinct from p_lender_user_id then
      raise exception 'Idempotency key was already used for a different repayment.' using errcode = '22023';
    end if;
    return jsonb_build_object(
      'id', v_existing.id,
      'loan_id', v_existing.loan_id,
      'amount_minor', v_existing.amount_minor,
      'status', v_existing.status,
      'idempotent', true
    );
  end if;

  v_total_payable := nullif(v_loan.terms_snapshot ->> 'total_payable_minor', '')::bigint;
  if v_total_payable is null or v_total_payable <= 0 then
    raise exception 'Loan total payable is unavailable.' using errcode = '22023';
  end if;

  select coalesce(sum(amount_minor), 0)::bigint into v_paid
  from public.brem_repayment_reports
  where loan_id = v_loan.id and status = 'CONFIRMED';

  if p_amount_minor > v_total_payable - v_paid then
    raise exception 'Repayment exceeds the remaining loan balance.' using errcode = '22003';
  end if;

  insert into public.brem_repayment_reports (
    loan_id, customer_id, amount_minor, reported_paid_at, payment_method,
    transaction_reference, note, status, reviewed_at, reviewer_note,
    client_request_id, submitted_by, reviewer_user_id
  ) values (
    v_loan.id, v_loan.customer_id, p_amount_minor, p_paid_at,
    p_payment_method, v_reference, v_note, 'CONFIRMED', pg_catalog.now(),
    'Recorded by lender', p_client_request_id, p_lender_user_id, p_lender_user_id
  ) returning * into v_created;

  return jsonb_build_object(
    'id', v_created.id,
    'loan_id', v_created.loan_id,
    'amount_minor', v_created.amount_minor,
    'status', v_created.status,
    'idempotent', false
  );
end;
$$;

revoke all on function public.brem_record_lender_repayment(uuid, uuid, bigint, timestamptz, text, text, text, uuid)
  from public, anon, authenticated;
grant execute on function public.brem_record_lender_repayment(uuid, uuid, bigint, timestamptz, text, text, text, uuid)
  to service_role;

comment on function public.brem_record_lender_repayment(uuid, uuid, bigint, timestamptz, text, text, text, uuid)
  is 'Creates a confirmed lender-entered cloud repayment. Retries with the same request ID must match loan, amount, timestamp, method, reference and note.';
