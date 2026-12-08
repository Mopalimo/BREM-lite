import { createClient } from "npm:@supabase/supabase-js@2.120.0";
import {
  isInviteOwnedAuthUser,
  isStaleInviteClaim,
  isValidInviteToken,
  isValidPassword,
  sha256Hex,
} from "../_shared/invite_security.ts";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json",
};
const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: cors });

async function findAuthUserByEmail(admin: any, email: string) {
  // Supabase Auth admin currently exposes paginated user listing rather than
  // a direct email lookup. This path is only used after createUser reports a
  // duplicate, which is the interrupted-activation recovery case.
  for (let page = 1; page <= 100; page++) {
    const { data, error } = await admin.auth.admin.listUsers({ page, perPage: 1000 });
    if (error) throw error;
    const match = data.users.find((user: { email?: string | null }) => user.email?.toLowerCase() === email.toLowerCase());
    if (match) return match;
    if (data.users.length < 1000) return null;
  }
  throw new Error("Auth user lookup exceeded the safe pagination limit.");
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json(405, { error: "Method not allowed" });

  const url = Deno.env.get("SUPABASE_URL");
  const secret = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? Deno.env.get("SUPABASE_SECRET_KEY");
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

  if (invite.status === "CLAIMED") {
    if (!isStaleInviteClaim(invite.claimed_at)) {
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
  if (!customer) return json(409, { error: "Customer record for this invitation was not found." });

  const claimedAt = new Date().toISOString();
  const { data: claimed } = await admin.from("brem_customer_invites")
    .update({ status: "CLAIMED", claimed_at: claimedAt })
    .eq("id", invite.id)
    .eq("status", "PENDING")
    .gt("expires_at", claimedAt)
    .select("id")
    .maybeSingle();
  if (!claimed) return json(409, { error: "This invitation is already being used. Please retry shortly." });

  const loginEmail = `${customer.customer_code.toLowerCase()}@accounts.brem.invalid`;
  const expectedMetadata = {
    brem_role: "customer",
    brem_customer_id: customer.id,
  };

  const releaseClaim = async () => {
    await admin.from("brem_customer_invites")
      .update({ status: "PENDING", claimed_at: null })
      .eq("id", invite.id)
      .eq("status", "CLAIMED")
      .eq("claimed_at", claimedAt);
  };

  let authUser: any = null;
  let createdHere = false;

  if (customer.auth_user_id) {
    const { data, error } = await admin.auth.admin.getUserById(customer.auth_user_id);
    if (error || !isInviteOwnedAuthUser(data.user, loginEmail, customer.id)) {
      await releaseClaim();
      return json(409, { error: "The linked account does not match this customer invitation. Contact the lender for support." });
    }
    authUser = data.user;
  } else {
    const { data: created, error: createError } = await admin.auth.admin.createUser({
      email: loginEmail,
      password,
      email_confirm: true,
      app_metadata: expectedMetadata,
      user_metadata: { brem_customer_code: customer.customer_code },
    });

    if (created?.user) {
      authUser = created.user;
      createdHere = true;
    } else {
      let existing: any = null;
      try {
        existing = await findAuthUserByEmail(admin, loginEmail);
      } catch {
        await releaseClaim();
        return json(503, { error: "Could not safely verify the existing customer account. Please retry." });
      }
      if (!isInviteOwnedAuthUser(existing, loginEmail, customer.id)) {
        await releaseClaim();
        return json(409, {
          error: createError?.code === "email_exists"
            ? "An account with this customer login already exists but is not linked to this invitation. Contact the lender."
            : (createError?.message ?? "Could not create customer account."),
        });
      }
      authUser = existing;
    }
  }

  // A valid one-time invitation is authority to complete or recover only the
  // Auth account whose metadata already binds it to this exact customer.
  const { data: updated, error: updateError } = await admin.auth.admin.updateUserById(authUser.id, {
    password,
    app_metadata: { ...(authUser.app_metadata ?? {}), ...expectedMetadata },
    user_metadata: { ...(authUser.user_metadata ?? {}), brem_customer_code: customer.customer_code },
  });
  if (updateError || !updated.user ||
      !isInviteOwnedAuthUser(updated.user, loginEmail, customer.id)) {
    if (createdHere) await admin.auth.admin.deleteUser(authUser.id);
    await releaseClaim();
    return json(500, { error: "Could not securely finish customer account setup. Please retry." });
  }
  authUser = updated.user;

  if (!customer.auth_user_id) {
    const { data: linkedCustomer, error: linkError } = await admin.from("brem_customers")
      .update({ auth_user_id: authUser.id })
      .eq("id", customer.id)
      .is("auth_user_id", null)
      .select("id")
      .maybeSingle();

    if (linkError || !linkedCustomer) {
      const { data: currentCustomer } = await admin.from("brem_customers")
        .select("auth_user_id")
        .eq("id", customer.id)
        .maybeSingle();
      if (currentCustomer?.auth_user_id !== authUser.id) {
        if (createdHere) await admin.auth.admin.deleteUser(authUser.id);
        await releaseClaim();
        return json(409, { error: "Customer account could not be linked safely. Please retry or contact the lender." });
      }
    }
  }

  const now = new Date().toISOString();
  const { data: usedInvite, error: usedError } = await admin.from("brem_customer_invites")
    .update({ status: "USED", used_at: now })
    .eq("id", invite.id)
    .eq("status", "CLAIMED")
    .eq("claimed_at", claimedAt)
    .select("id")
    .maybeSingle();

  if (usedError || !usedInvite) {
    // Keep the verified customer link in place. A later retry can reclaim the
    // stale invite, verify the same Auth metadata, and finish this final step.
    return json(503, { error: "Customer account was linked, but invitation finalization is pending. Retry this link in a few minutes." });
  }

  return json(201, {
    customer_code: customer.customer_code,
    login_hint: "Use your BREM customer ID and the password you just created.",
    message: "Akaunti imefunguliwa. Sasa ingia kwa ID yako ya BREM na password yako.",
  });
});
