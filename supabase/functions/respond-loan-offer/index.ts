import { createClient } from "npm:@supabase/supabase-js@2.120.0";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json",
};
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: cors });

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json(405, { error: "Method not allowed" });
  const bearer = req.headers.get("Authorization") ?? "";
  if (!bearer.startsWith("Bearer ")) return json(401, { error: "Customer sign-in is required." });
  const url = Deno.env.get("SUPABASE_URL");
  const secret = (Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? Deno.env.get("SUPABASE_SECRET_KEY"));
  if (!url || !secret) return json(500, { error: "BREM cloud service is not configured." });
  const admin = createClient(url, secret, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: authData, error: authError } = await admin.auth.getUser(bearer.slice(7));
  if (authError || !authData.user) return json(401, { error: "Invalid customer session." });

  let body: { loan_id?: string; decision?: string; note?: string; reviewed_terms?: boolean; confirmed_received_amount?: boolean; accepted_terms_hash?: string };
  try { body = await req.json(); } catch { return json(400, { error: "Invalid request body." }); }
  if (!body.loan_id || !["ACCEPT","DECLINE"].includes(body.decision ?? "")) return json(400, { error: "Choose accept or decline for this offer." });
  const accepted = body.decision === "ACCEPT";
  if (accepted && (body.reviewed_terms !== true || body.confirmed_received_amount !== true || typeof body.accepted_terms_hash !== "string" || !body.accepted_terms_hash)) {
    return json(400, { error: "Confirm that you reviewed the terms and received the loan amount before accepting." });
  }

  const { data: customer } = await admin.from("brem_customers")
    .select("id").eq("auth_user_id", authData.user.id).maybeSingle();
  if (!customer) return json(403, { error: "This account is not linked to a BREM customer." });

  const { data: offer } = await admin.from("brem_loan_offers")
    .select("id, customer_id, status, terms_hash, terms_snapshot")
    .eq("id", body.loan_id).eq("customer_id", customer.id).maybeSingle();
  if (!offer) return json(404, { error: "Loan offer not found for this account." });
  if (offer.status !== "PENDING_CUSTOMER") return json(409, { error: "This offer has already received a response." });
  if (accepted && body.accepted_terms_hash !== offer.terms_hash) return json(409, { error: "The loan terms changed. Refresh and review the latest offer before accepting." });
  const now = new Date().toISOString();
  const { data: updated, error } = await admin.from("brem_loan_offers").update({
    status: accepted ? "ACCEPTED" : "DECLINED",
    customer_response_note: (body.note ?? "").trim().slice(0, 1000),
    responded_at: now,
    accepted_terms_hash: accepted ? offer.terms_hash : null,
    customer_reviewed_terms: accepted,
    customer_confirmed_received_amount: accepted,
  }).eq("id", offer.id).eq("customer_id", customer.id).eq("status", "PENDING_CUSTOMER")
    .select("id, status, responded_at, accepted_terms_hash").maybeSingle();
  if (error || !updated) return json(409, { error: "The offer changed or was answered on another device. Refresh and try again." });
  return json(200, {
    loan_id: updated.id,
    status: updated.status,
    responded_at: updated.responded_at,
    accepted_terms_hash: updated.accepted_terms_hash,
    terms_snapshot: offer.terms_snapshot,
  });
});
