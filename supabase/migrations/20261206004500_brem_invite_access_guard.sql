create index if not exists brem_customer_invites_lender_idx
  on public.brem_customer_invites(lender_user_id);

create policy "no direct access to customer invitation tokens"
  on public.brem_customer_invites
  for all to authenticated
  using (false)
  with check (false);
