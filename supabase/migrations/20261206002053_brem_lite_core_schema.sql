create table public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  full_name text,
  phone text,
  preferred_language text not null default 'sw' check (preferred_language in ('sw','en')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table public.customers (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  full_name text not null check (length(trim(full_name)) > 0),
  phone text,
  address text,
  national_id_ref text,
  notes text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (id, owner_id)
);

create table public.loans (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  customer_id uuid not null,
  principal numeric(14,2) not null check (principal > 0),
  monthly_interest_rate numeric(7,4) not null check (monthly_interest_rate >= 0 and monthly_interest_rate <= 100),
  issued_on date not null default current_date,
  due_on date,
  notes text,
  status text not null default 'active' check (status in ('active','paid','overdue','cancelled')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (id, owner_id),
  constraint loans_customer_owner_fk foreign key (customer_id, owner_id)
    references public.customers(id, owner_id) on delete restrict,
  constraint loans_due_date_check check (due_on is null or due_on >= issued_on)
);

create table public.repayments (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  loan_id uuid not null,
  amount numeric(14,2) not null check (amount > 0),
  paid_on date not null default current_date,
  payment_method text not null default 'cash' check (payment_method in ('cash','mobile_money','bank','other')),
  reference text,
  notes text,
  created_at timestamptz not null default now(),
  constraint repayments_loan_owner_fk foreign key (loan_id, owner_id)
    references public.loans(id, owner_id) on delete restrict
);

create table public.expenses (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  title text not null check (length(trim(title)) > 0),
  amount numeric(14,2) not null check (amount > 0),
  spent_on date not null default current_date,
  category text,
  notes text,
  created_at timestamptz not null default now()
);

create index customers_owner_created_idx on public.customers(owner_id, created_at desc);
create index loans_owner_issued_idx on public.loans(owner_id, issued_on desc);
create index loans_customer_idx on public.loans(customer_id, owner_id);
create index repayments_loan_paid_idx on public.repayments(loan_id, paid_on desc);
create index repayments_owner_paid_idx on public.repayments(owner_id, paid_on desc);
create index expenses_owner_spent_idx on public.expenses(owner_id, spent_on desc);

alter table public.profiles enable row level security;
alter table public.customers enable row level security;
alter table public.loans enable row level security;
alter table public.repayments enable row level security;
alter table public.expenses enable row level security;

create policy "profiles_select_own" on public.profiles for select to authenticated
using ((select auth.uid()) = id);
create policy "profiles_insert_own" on public.profiles for insert to authenticated
with check ((select auth.uid()) = id);
create policy "profiles_update_own" on public.profiles for update to authenticated
using ((select auth.uid()) = id)
with check ((select auth.uid()) = id);

create policy "customers_owner_all" on public.customers for all to authenticated
using ((select auth.uid()) = owner_id)
with check ((select auth.uid()) = owner_id);

create policy "loans_owner_all" on public.loans for all to authenticated
using ((select auth.uid()) = owner_id)
with check ((select auth.uid()) = owner_id);

create policy "repayments_owner_all" on public.repayments for all to authenticated
using ((select auth.uid()) = owner_id)
with check ((select auth.uid()) = owner_id);

create policy "expenses_owner_all" on public.expenses for all to authenticated
using ((select auth.uid()) = owner_id)
with check ((select auth.uid()) = owner_id);

grant select, insert, update on public.profiles to authenticated;
grant select, insert, update, delete on public.customers to authenticated;
grant select, insert, update, delete on public.loans to authenticated;
grant select, insert, update, delete on public.repayments to authenticated;
grant select, insert, update, delete on public.expenses to authenticated;
