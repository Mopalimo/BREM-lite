create extension if not exists pgcrypto;
create schema if not exists private;
revoke all on schema private from public, anon, authenticated;

create table public.brem_lenders (
  user_id uuid primary key references auth.users(id) on delete cascade,
  full_name text not null default '',
  created_at timestamptz not null default now()
);
create table public.brem_customers (
  id uuid primary key default gen_random_uuid(),
  lender_user_id uuid not null references public.brem_lenders(user_id) on delete cascade,
  customer_code text not null unique,
  full_name text not null,
  phone text not null,
  auth_user_id uuid unique references auth.users(id) on delete set null,
  created_at timestamptz not null default now(),
  unique (lender_user_id, phone)
);
create index brem_customers_lender_idx on public.brem_customers(lender_user_id);
create index brem_customers_auth_user_idx on public.brem_customers(auth_user_id);

create table public.brem_customer_invites (
  id uuid primary key default gen_random_uuid(),
  customer_id uuid not null references public.brem_customers(id) on delete cascade,
  lender_user_id uuid not null references public.brem_lenders(user_id) on delete cascade,
  token_hash text not null unique,
  status text not null default 'PENDING' check (status in ('PENDING','CLAIMED','USED','REVOKED')),
  expires_at timestamptz not null,
  claimed_at timestamptz,
  used_at timestamptz,
  created_at timestamptz not null default now()
);
create index brem_invites_customer_idx on public.brem_customer_invites(customer_id);

create table public.brem_loan_offers (
  id uuid primary key default gen_random_uuid(),
  lender_user_id uuid not null references public.brem_lenders(user_id) on delete restrict,
  customer_id uuid not null references public.brem_customers(id) on delete restrict,
  principal_minor bigint not null check (principal_minor > 0),
  monthly_interest_basis_points integer not null check (monthly_interest_basis_points between 0 and 100000),
  term_value integer not null check (term_value between 1 and 1200),
  term_unit text not null check (term_unit in ('DAYS','WEEKS','MONTHS','YEARS')),
  issued_at timestamptz not null default now(),
  due_at timestamptz not null,
  disbursement_method text not null default 'CASH' check (disbursement_method in ('CASH','MPESA','AIRTEL_MONEY','TIGO_PESA','HALOPESA','OTHER')),
  service_provider_phone text not null default '',
  notes text not null default '',
  terms_snapshot jsonb not null,
  terms_hash text not null,
  status text not null default 'PENDING_CUSTOMER' check (status in ('PENDING_CUSTOMER','ACCEPTED','DECLINED','CANCELLED')),
  customer_response_note text not null default '',
  responded_at timestamptz,
  accepted_terms_hash text,
  customer_reviewed_terms boolean not null default false,
  customer_confirmed_received_amount boolean not null default false,
  created_at timestamptz not null default now(),
  check ((status <> 'ACCEPTED') or (
    responded_at is not null and accepted_terms_hash = terms_hash
    and customer_reviewed_terms and customer_confirmed_received_amount
  ))
);
create index brem_loans_lender_idx on public.brem_loan_offers(lender_user_id, created_at desc);
create index brem_loans_customer_idx on public.brem_loan_offers(customer_id, created_at desc);
create index brem_loans_status_idx on public.brem_loan_offers(status);

create table public.brem_repayment_reports (
  id uuid primary key default gen_random_uuid(),
  loan_id uuid not null references public.brem_loan_offers(id) on delete restrict,
  customer_id uuid not null references public.brem_customers(id) on delete restrict,
  amount_minor bigint not null check (amount_minor > 0),
  reported_paid_at timestamptz not null,
  payment_method text not null check (payment_method in ('CASH','MPESA','AIRTEL_MONEY','TIGO_PESA','HALOPESA','OTHER')),
  transaction_reference text,
  note text not null default '',
  status text not null default 'PENDING' check (status in ('PENDING','CONFIRMED','DECLINED')),
  submitted_at timestamptz not null default now(),
  reviewed_at timestamptz,
  reviewer_note text not null default ''
);
create index brem_repayments_loan_idx on public.brem_repayment_reports(loan_id, submitted_at desc);
create index brem_repayments_customer_idx on public.brem_repayment_reports(customer_id);

create or replace function private.handle_brem_auth_user_created()
returns trigger language plpgsql security definer set search_path = ''
as $$
begin
  if coalesce(new.raw_app_meta_data ->> 'brem_role', 'lender') = 'lender' then
    insert into public.brem_lenders(user_id, full_name)
    values (new.id, coalesce(new.raw_user_meta_data ->> 'full_name', ''))
    on conflict (user_id) do nothing;
  end if;
  return new;
end;
$$;
revoke all on function private.handle_brem_auth_user_created() from public, anon, authenticated;
drop trigger if exists on_brem_auth_user_created on auth.users;
create trigger on_brem_auth_user_created after insert on auth.users
for each row execute function private.handle_brem_auth_user_created();

create or replace function private.prevent_accepted_loan_term_changes()
returns trigger language plpgsql set search_path = ''
as $$
begin
  if old.status = 'ACCEPTED' and (
    new.customer_id is distinct from old.customer_id or
    new.lender_user_id is distinct from old.lender_user_id or
    new.principal_minor is distinct from old.principal_minor or
    new.monthly_interest_basis_points is distinct from old.monthly_interest_basis_points or
    new.term_value is distinct from old.term_value or
    new.term_unit is distinct from old.term_unit or
    new.due_at is distinct from old.due_at or
    new.service_provider_phone is distinct from old.service_provider_phone or
    new.terms_snapshot is distinct from old.terms_snapshot or
    new.terms_hash is distinct from old.terms_hash
  ) then
    raise exception 'Accepted loan terms are immutable. Create a new offer for changed terms.';
  end if;
  return new;
end;
$$;
revoke all on function private.prevent_accepted_loan_term_changes() from public, anon, authenticated;
drop trigger if exists brem_accepted_loan_terms_immutable on public.brem_loan_offers;
create trigger brem_accepted_loan_terms_immutable before update on public.brem_loan_offers
for each row execute function private.prevent_accepted_loan_term_changes();

alter table public.brem_lenders enable row level security;
alter table public.brem_customers enable row level security;
alter table public.brem_customer_invites enable row level security;
alter table public.brem_loan_offers enable row level security;
alter table public.brem_repayment_reports enable row level security;

create policy "lenders read own profile" on public.brem_lenders
for select to authenticated using ((select auth.uid()) = user_id);
create policy "lenders update own name" on public.brem_lenders
for update to authenticated using ((select auth.uid()) = user_id)
with check ((select auth.uid()) = user_id);
create policy "lenders and customers read only their customer row" on public.brem_customers
for select to authenticated using (
  lender_user_id = (select auth.uid()) or auth_user_id = (select auth.uid())
);
create policy "lender and linked customer read loan offers" on public.brem_loan_offers
for select to authenticated using (
  lender_user_id = (select auth.uid()) or exists (
    select 1 from public.brem_customers c
    where c.id = customer_id and c.auth_user_id = (select auth.uid())
  )
);
create policy "lender and linked customer read repayment reports" on public.brem_repayment_reports
for select to authenticated using (
  exists (
    select 1 from public.brem_loan_offers l
    where l.id = loan_id and (
      l.lender_user_id = (select auth.uid()) or exists (
        select 1 from public.brem_customers c
        where c.id = l.customer_id and c.auth_user_id = (select auth.uid())
      )
    )
  )
);
create policy "customer submits own repayment report" on public.brem_repayment_reports
for insert to authenticated with check (
  status = 'PENDING' and exists (
    select 1 from public.brem_loan_offers l
    join public.brem_customers c on c.id = l.customer_id
    where l.id = loan_id and l.status = 'ACCEPTED'
      and c.id = customer_id and c.auth_user_id = (select auth.uid())
  )
);

grant select on public.brem_lenders to authenticated;
grant update (full_name) on public.brem_lenders to authenticated;
grant select on public.brem_customers to authenticated;
grant select on public.brem_loan_offers to authenticated;
grant select, insert on public.brem_repayment_reports to authenticated;
revoke all on public.brem_customer_invites from anon, authenticated;
revoke insert, update, delete on public.brem_customers from anon, authenticated;
revoke insert, update, delete on public.brem_loan_offers from anon, authenticated;
revoke update, delete on public.brem_repayment_reports from anon, authenticated;
