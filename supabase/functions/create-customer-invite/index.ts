import { createClient } from "npm:@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json",
};
const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: cors });
const hex = (bytes: Uint8Array) => [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");
const randomHex = (size: number) => {
  const bytes = new Uint8Array(size);
  crypto.getRandomValues(bytes);
  return hex(bytes);
};
const sha256 = async (value: string) =>
  hex(new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value))));

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json(405, { error: "Method not allowed" });

  const authorization = req.headers.get("Authorization");
  if (!authorization?.startsWith("Bearer ")) return json(401, { error: "Sign in as the lender first." });

  const url = Deno.env.get("SUPABASE_URL");
  const secret = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !secret) return json(500, { error: "BREM cloud service is not configured." });

  const admin = createClient(url, secret, { auth: { persistSession: false, autoRefreshToken: false } });
  const token = authorization.slice("Bearer ".length);
  const { data: authData, error: authError } = await admin.auth.getUser(token);
  if (authError || !authData.user) return json(401, { error: "Invalid lender session." });

  const { data: lender } = await admin.from("brem_lenders").select("user_id").eq("user_id", authData.user.id).maybeSingle();
  if (!lender) return json(403, { error: "This account is not a BREM lender account." });

  let body: { full_name?: string; phone?: string };
  try { body = await req.json(); } catch { return json(400, { error: "Invalid request body." }); }
  const fullName = (body.full_name ?? "").trim();
  const phone = (body.phone ?? "").trim();
  if (fullName.length < 2 || fullName.length > 120) return json(400, { error: "Enter the customer's full name." });
  if (!/^\+?[0-9 ()-]{9,20}$/.test(phone)) return json(400, { error: "Enter a valid phone number." });

  const customerCode = "BRM-" + randomHex(4).toUpperCase();
  const inviteToken = randomHex(32);
  const tokenHash = await sha256(inviteToken);
  const expiresAt = new Date(Date.now() + 72 * 60 * 60 * 1000).toISOString();

  const { data: customer, error: customerError } = await admin.from("brem_customers")
    .insert({ lender_user_id: authData.user.id, customer_code: customerCode, full_name: fullName, phone })
    .select("id, customer_code")
    .single();
  if (customerError) return json(409, { error: customerError.message });

  const { error: inviteError } = await admin.from("brem_customer_invites").insert({
    customer_id: customer.id,
    lender_user_id: authData.user.id,
    token_hash: tokenHash,
    expires_at: expiresAt,
  });
  if (inviteError) {
    await admin.from("brem_customers").delete().eq("id", customer.id);
    return json(500, { error: "Could not create the customer invitation." });
  }

  const inviteUrl = `${url}/functions/v1/customer-invite?token=${encodeURIComponent(inviteToken)}`;
  return json(201, {
    customer_id: customer.id,
    customer_code: customer.customer_code,
    invite_url: inviteUrl,
    expires_at: expiresAt,
    message: "Share this one-time invitation link with the customer. The customer creates their own password.",
  });
});
