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
  if (!bearer.startsWith("Bearer ")) return json(401, { error: "Customer sign-in is required." });

  const url = Deno.env.get("SUPABASE_URL");
  const secret = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? Deno.env.get("SUPABASE_SECRET_KEY");
  if (!url || !secret) return json(500, { error: "BREM cloud service is not configured." });
  const admin = createClient(url, secret, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: auth, error: authError } = await admin.auth.getUser(bearer.slice(7));
  if (authError || !auth.user) return json(401, { error: "Invalid customer session." });

  let body: {
    loan_id?: string; amount_minor?: number; reported_paid_at?: string;
    payment_method?: string; transaction_reference?: string; note?: string; client_request_id?: string;
  };
  try { body = await req.json(); } catch { return json(400, { error: "Invalid request body." }); }
  const amount = Number(body.amount_minor);
  if (!body.loan_id || !UUID.test(body.loan_id) || !Number.isSafeInteger(amount) || amount <= 0)
    return json(400, { error: "Enter a valid loan and repayment amount." });
  if (!body.client_request_id || !UUID.test(body.client_request_id))
    return json(400, { error: "A valid request ID is required. Retry using the same ID." });
  const method = body.payment_method ?? "";
  if (!METHODS.includes(method)) return json(400, { error: "Invalid payment method." });
  const reference = (body.transaction_reference ?? "").trim();
  if (method !== "CASH" && !reference) return json(400, { error: "A transaction reference is required for electronic payments." });
  const paidAt = body.reported_paid_at ? new Date(body.reported_paid_at) : new Date();
  if (!Number.isFinite(paidAt.getTime())) return json(400, { error: "Invalid payment date." });
  if (paidAt.getTime() > Date.now() + 5 * 60 * 1000) {
    return json(400, { error: "Payment date cannot be in the future." });
  }

  const { data: customer, error: customerError } = await admin.from("brem_customers")
    .select("id").eq("auth_user_id", auth.user.id).maybeSingle();
  if (customerError || !customer) return json(403, { error: "This account is not linked to a BREM customer." });

  const { data: loan } = await admin.from("brem_loan_offers")
    .select("id, customer_id, status").eq("id", body.loan_id).eq("customer_id", customer.id).maybeSingle();
  if (!loan || loan.status !== "ACCEPTED") return json(404, { error: "Accepted loan not found for this customer." });

  const row = {
    loan_id: loan.id,
    customer_id: customer.id,
    amount_minor: amount,
    reported_paid_at: paidAt.toISOString(),
    payment_method: method,
    transaction_reference: reference || null,
    note: (body.note ?? "").trim().slice(0, 1000),
    status: "PENDING",
    client_request_id: body.client_request_id,
    submitted_by: auth.user.id,
  };
  const { data: inserted, error: insertError } = await admin.from("brem_repayment_reports")
    .insert(row).select("id, loan_id, amount_minor, reported_paid_at, payment_method, transaction_reference, note, status, submitted_at").maybeSingle();

  if (insertError) {
    if (insertError.code === "23505") {
      const { data: existing } = await admin.from("brem_repayment_reports")
        .select("id, loan_id, amount_minor, reported_paid_at, payment_method, transaction_reference, note, status, submitted_at")
        .eq("customer_id", customer.id).eq("client_request_id", body.client_request_id).maybeSingle();
      if (existing && existing.loan_id === loan.id && existing.amount_minor === amount &&
          existing.payment_method === method && existing.transaction_reference === (reference || null) &&
          existing.note === row.note && new Date(existing.reported_paid_at).getTime() === paidAt.getTime()) {
        return json(200, { report: existing, idempotent: true });
      }
      return json(409, { error: "This request ID was already used for a different payment." });
    }
    return json(500, { error: "Could not submit the repayment report." });
  }
  return json(201, { report: inserted, idempotent: false });
});