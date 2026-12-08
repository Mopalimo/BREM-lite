-- BREM cloud repayment workflow: idempotent reports, lender review and direct payments.
-- Apply after 20261205220000_brem_customer_accounts.sql.

alter table public.brem_repayment_reports
  add column if not exists client_request_id uuid,
  add column if not exists submitted_by uuid references auth.users(id) on delete set null,
  add column if not exists reviewer_user_id uuid references auth.users(id) on delete set null;

update public.brem_repayment_reports
set client_request_id = gen_random_uuid()
where client_request_id is null;

alter table public.brem_repayment_reports
  alter column client_request_id set default gen_random_uuid(),
  alter column client_request_id set not null;

create unique index if not exists brem_repayment_idempotency_idx
  on public.brem_repayment_reports(customer_id, client_request_id);

create index if not exists brem_repayment_status_review_idx
  on public.brem_repayment_reports(status, submitted_at desc);

create or replace function public.brem_review_repayment_report(
  p_report_id uuid,
  p_lender_user_id uuid,
  p_decision text,
  p_reviewer_note text default ''
)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
  v_report public.brem_repayment_reports%rowtype;
  v_loan public.brem_loan_offers%rowtype;
  v_total_payable bigint;
  v_paid bigint;
  v_updated public.brem_repayment_reports%rowtype;
begin
  if p_decision not in ('CONFIRMED', 'DECLINED') then
    raise exception 'Invalid repayment decision.' using errcode = '22023';
  end if;

  select * into v_report
  from public.brem_repayment_reports
  where id = p_report_id
  for update;

  if not found then
    raise exception 'Repayment report not found.' using errcode = 'P0002';
  end if;

  select * into v_loan
  from public.brem_loan_offers
  where id = v_report.loan_id
  for update;

  if not found or v_loan.lender_user_id <> p_lender_user_id then
    raise exception 'Repayment report not found for this lender.' using errcode = '42501';
  end if;

  if v_report.status <> 'PENDING' then
    if v_report.status = p_decision then
      return jsonb_build_object(
        'id', v_report.id,
        'status', v_report.status,
        'reviewed_at', v_report.reviewed_at,
        'idempotent', true
      );
    end if;
    raise exception 'This repayment report has already been reviewed.' using errcode = '40001';
  end if;

  if p_decision = 'CONFIRMED' then
    v_total_payable := nullif(v_loan.terms_snapshot ->> 'total_payable_minor', '')::bigint;
    if v_total_payable is null or v_total_payable <= 0 then
      raise exception 'Loan total payable is unavailable.' using errcode = '22023';
    end if;

    select coalesce(sum(amount_minor), 0)::bigint into v_paid
    from public.brem_repayment_reports
    where loan_id = v_loan.id and status = 'CONFIRMED';

    if v_report.amount_minor > v_total_payable - v_paid then
      raise exception 'Repayment exceeds the remaining loan balance.' using errcode = '22003';
    end if;
  end if;

  update public.brem_repayment_reports
  set status = p_decision,
      reviewed_at = pg_catalog.now(),
      reviewer_user_id = p_lender_user_id,
      reviewer_note = left(coalesce(p_reviewer_note, ''), 1000)
  where id = v_report.id
  returning * into v_updated;

  return jsonb_build_object(
    'id', v_updated.id,
    'loan_id', v_updated.loan_id,
    'customer_id', v_updated.customer_id,
    'amount_minor', v_updated.amount_minor,
    'status', v_updated.status,
    'reviewed_at', v_updated.reviewed_at,
    'idempotent', false
  );
end;
$$;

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
begin
  if p_amount_minor is null or p_amount_minor <= 0 then
    raise exception 'Enter a valid repayment amount.' using errcode = '22023';
  end if;
  if p_payment_method not in ('CASH','MPESA','AIRTEL_MONEY','TIGO_PESA','HALOPESA','OTHER') then
    raise exception 'Invalid payment method.' using errcode = '22023';
  end if;
  if p_payment_method <> 'CASH' and coalesce(trim(p_transaction_reference), '') = '' then
    raise exception 'A transaction reference is required for electronic payments.' using errcode = '22023';
  end if;

  select * into v_loan
  from public.brem_loan_offers
  where id = p_loan_id and lender_user_id = p_lender_user_id
  for update;

  if not found or v_loan.status <> 'ACCEPTED' then
    raise exception 'Accepted loan not found for this lender.' using errcode = '42501';
  end if;

  select * into v_existing
  from public.brem_repayment_reports
  where customer_id = v_loan.customer_id and client_request_id = p_client_request_id;

  if found then
    if v_existing.loan_id <> p_loan_id
       or v_existing.amount_minor <> p_amount_minor
       or v_existing.payment_method <> p_payment_method
       or v_existing.transaction_reference is distinct from nullif(trim(coalesce(p_transaction_reference, '')), '')
       or v_existing.status <> 'CONFIRMED'
       or v_existing.reviewer_user_id <> p_lender_user_id then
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
    v_loan.id, v_loan.customer_id, p_amount_minor, coalesce(p_paid_at, pg_catalog.now()),
    p_payment_method, nullif(trim(coalesce(p_transaction_reference, '')), ''),
    left(coalesce(p_note, ''), 1000), 'CONFIRMED', pg_catalog.now(),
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

revoke all on function public.brem_review_repayment_report(uuid, uuid, text, text) from public, anon, authenticated;
revoke all on function public.brem_record_lender_repayment(uuid, uuid, bigint, timestamptz, text, text, text, uuid) from public, anon, authenticated;
grant execute on function public.brem_review_repayment_report(uuid, uuid, text, text) to service_role;
grant execute on function public.brem_record_lender_repayment(uuid, uuid, bigint, timestamptz, text, text, text, uuid) to service_role;

comment on function public.brem_review_repayment_report(uuid, uuid, text, text)
  is 'Atomically confirms or declines a customer report; serializes per-loan balance checks and is safe to retry.';
comment on function public.brem_record_lender_repayment(uuid, uuid, bigint, timestamptz, text, text, text, uuid)
  is 'Creates a confirmed lender-entered cloud repayment with per-loan balance locking and idempotency.';
