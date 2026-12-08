import { createClient } from "npm:@supabase/supabase-js@2.120.0";
import { isValidInviteToken, isValidPassword, sha256Hex } from "../_shared/invite_security.ts";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json",
};
const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: cors });

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json(405, { error: "Method not allowed" });

  const url = Deno.env.get("SUPABASE_URL");
  const secret = (Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? Deno.env.get("SUPABASE_SECRET_KEY"));
  if (!url || !secret) return json(500, { error: "BREM cloud service is not configured." });

  let body: { token?: string; password?: string };
  try { body = await req.json(); } catch { return json(400, { error: "Invalid request body." }); }
  const token = body.token ?? "";
  const password = body.password ?? "";
  if (!isValidInviteToken(token)) return json(400, { error: "Invitation link is invalid." });
  if (!isValidPassword(password)) return json(400, { error: "Password must contain at least 8 characters." });

  const admin = createClient(url, secret, { auth: { persistSession: false, autoRefreshToken: false } });
  const tokenHash = await sha256Hex(token);
  const { data: invite, error: inviteError } = await admin.from("brem_customer_invites")
    .select("id, customer_id, status, expires_at, claimed_at, brem_customers(id, customer_code, auth_user_id)")
    .eq("token_hash", tokenHash)
    .maybeSingle();

  if (inviteError || !invite) return json(404, { error: "Invitation was not found." });
  if (new Date(invite.expires_at).getTime() <= Date.now()) {
    return json(410, { error: "Invitation has expired. Request a new link from the lender." });
  }

  // Recover an invitation left in CLAIMED state if the server process stopped
  // before account creation completed. The timestamp compare makes the reset
  // safe against racing activation requests.
  if (invite.status === "CLAIMED") {
    const claimedAtMs = invite.claimed_at ? new Date(invite.claimed_at).getTime() : NaN;
    const claimIsStale = Number.isFinite(claimedAtMs) && Date.now() - claimedAtMs >= 10 * 60 * 1000;
    if (!claimIsStale) {
      return json(409, { error: "Invitation setup is already in progress. Wait a few minutes, then retry." });
    }
    const { data: reopened } = await admin.from("brem_customer_invites")
      .update({ status: "PENDING", claimed_at: null })
      .eq("id", invite.id)
      .eq("status", "CLAIMED")
      .eq("claimed_at", invite.claimed_at)
      .select("id")
      .maybeSingle();
    if (!reopened) {
      return json(409, { error: "Invitation setup is being completed by another request. Please retry shortly." });
    }
  } else if (invite.status !== "PENDING") {
    return json(410, { error: "Invitation has already been used or revoked." });
  }

  const customer = Array.isArray(invite.brem_customers) ? invite.brem_customers[0] : invite.brem_customers;
  if (!customer || customer.auth_user_id) return json(409, { error: "Customer account has already been activated." });

  const claimedAt = new Date().toISOString();
  const { data: claimed } = await admin.from("brem_customer_invites")
    .update({ status: "CLAIMED", claimed_at: claimedAt })
    .eq("id", invite.id)
    .eq("status", "PENDING")
    .gt("expires_at", claimedAt)
    .select("id")
    .maybeSingle();
  if (!claimed) return json(409, { error: "This invitation is already being used. Request a new link if setup fails." });

  const loginEmail = `${customer.customer_code.toLowerCase()}@accounts.brem.invalid`;
  const { data: created, error: createError } = await admin.auth.admin.createUser({
    email: loginEmail,
    password,
    email_confirm: true,
    app_metadata: { brem_role: "customer", brem_customer_id: customer.id },
    user_metadata: { brem_customer_code: customer.customer_code },
  });

  if (createError || !created.user) {
    await admin.from("brem_customer_invites").update({ status: "PENDING", claimed_at: null }).eq("id", invite.id).eq("status", "CLAIMED");
    return json(400, { error: createError?.message ?? "Could not create customer account." });
  }

  const now = new Date().toISOString();
  const { data: linkedCustomer, error: linkError } = await admin.from("brem_customers")
    .update({ auth_user_id: created.user.id })
    .eq("id", customer.id)
    .is("auth_user_id", null)
    .select("id")
    .maybeSingle();
  if (linkError || !linkedCustomer) {
    await admin.auth.admin.deleteUser(created.user.id);
    await admin.from("brem_customer_invites")
      .update({ status: "PENDING", claimed_at: null })
      .eq("id", invite.id)
      .eq("status", "CLAIMED");
    return json(500, { error: "Could not securely link the new account to the customer record." });
  }

  const { data: usedInvite, error: usedError } = await admin.from("brem_customer_invites")
    .update({ status: "USED", used_at: now })
    .eq("id", invite.id)
    .eq("status", "CLAIMED")
    .select("id")
    .maybeSingle();
  if (usedError || !usedInvite) {
    await admin.from("brem_customers").update({ auth_user_id: null }).eq("id", customer.id).eq("auth_user_id", created.user.id);
    await admin.auth.admin.deleteUser(created.user.id);
    await admin.from("brem_customer_invites")
      .update({ status: "PENDING", claimed_at: null })
      .eq("id", invite.id)
      .eq("status", "CLAIMED");
    return json(500, { error: "Could not finalize the invitation. Please request a fresh link." });
  }
  return json(201, {
    customer_code: customer.customer_code,
    login_hint: "Use your BREM customer ID and the password you just created.",
    message: "Akaunti imefunguliwa. Sasa ingia kwa ID yako ya BREM na password yako.",
  });
});
