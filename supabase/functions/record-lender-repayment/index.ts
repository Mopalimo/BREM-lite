import { createClient } from "npm:@supabase/supabase-js@2.120.0";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json",
};
const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: cors });
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const METHODS = ["CASH", "MPESA", "AIRTEL_MONEY", "TIGO_PESA", "HALOPESA", "OTHER"];

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json(405, { error: "Method not allowed." });
  const bearer = req.headers.get("Authorization") ?? "";
  if (!bearer.startsWith("Bearer ")) return json(401, { error: "Lender sign-in is required." });
  const url = Deno.env.get("SUPABASE_URL");
  const secret = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? Deno.env.get("SUPABASE_SECRET_KEY");
  if (!url || !secret) return json(500, { error: "BREM cloud service is not configured." });
  const admin = createClient(url, secret, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: auth, error: authError } = await admin.auth.getUser(bearer.slice(7));
  if (authError || !auth.user) return json(401, { error: "Invalid lender session." });
  const { data: lender } = await admin.from("brem_lenders")
    .select("user_id").eq("user_id", auth.user.id).maybeSingle();
  if (!lender) return json(403, { error: "Only a lender can record repayments." });

  let body: {
    loan_id?: string; amount_minor?: number; paid_at?: string; payment_method?: string;
    transaction_reference?: string; note?: string; client_request_id?: string;
  };
  try { body = await req.json(); } catch { return json(400, { error: "Invalid request body." }); }
  const amount = Number(body.amount_minor);
  if (!body.loan_id || !UUID.test(body.loan_id) || !body.client_request_id || !UUID.test(body.client_request_id) ||
      !Number.isSafeInteger(amount) || amount <= 0)
    return json(400, { error: "Enter a valid loan, request ID and amount." });
  const method = body.payment_method ?? "";
  if (!METHODS.includes(method)) return json(400, { error: "Invalid payment method." });
  const paidAt = body.paid_at ? new Date(body.paid_at) : new Date();
  if (!Number.isFinite(paidAt.getTime())) return json(400, { error: "Invalid payment date." });
  if (paidAt.getTime() > Date.now() + 5 * 60 * 1000) {
    return json(400, { error: "Payment date cannot be in the future." });
  }

  const { data, error } = await admin.rpc("brem_record_lender_repayment", {
    p_loan_id: body.loan_id,
    p_lender_user_id: auth.user.id,
    p_amount_minor: amount,
    p_paid_at: paidAt.toISOString(),
    p_payment_method: method,
    p_transaction_reference: (body.transaction_reference ?? "").trim() || null,
    p_note: (body.note ?? "").trim().slice(0, 1000),
    p_client_request_id: body.client_request_id,
  });
  if (error) {
    const status = error.code === "42501" ? 403 :
      error.code === "22003" ? 409 : 400;
    return json(status, { error: error.message });
  }
  return json(200, { repayment: data });
});
