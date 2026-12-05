import { createClient } from "npm:@supabase/supabase-js@2.120.0";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json",
};
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: cors });
const sha256 = async (value: string) => {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
};
function dueDate(start: Date, value: number, unit: string): Date {
  const date = new Date(start);
  if (unit === "DAYS") date.setDate(date.getDate() + value);
  else if (unit === "WEEKS") date.setDate(date.getDate() + value * 7);
  else if (unit === "MONTHS") date.setMonth(date.getMonth() + value);
  else if (unit === "YEARS") date.setFullYear(date.getFullYear() + value);
  else throw new Error("Invalid loan duration unit.");
  return date;
}
function calculateLoanAmounts(principal: number, monthlyBps: number, term: number, unit: string) {
  let durationNumerator: bigint;
  let durationDenominator: bigint;
  if (unit === "DAYS") {
    durationNumerator = BigInt(term);
    durationDenominator = 30n;
  } else if (unit === "WEEKS") {
    durationNumerator = BigInt(term) * 7n;
    durationDenominator = 30n;
  } else if (unit === "MONTHS") {
    durationNumerator = BigInt(term);
    durationDenominator = 1n;
  } else if (unit === "YEARS") {
    durationNumerator = BigInt(term) * 12n;
    durationDenominator = 1n;
  } else {
    throw new Error("Invalid loan duration unit.");
  }
  const numerator = BigInt(principal) * BigInt(monthlyBps) * durationNumerator;
  const denominator = 10000n * durationDenominator;
  const interest = (numerator + denominator / 2n) / denominator;
  const total = BigInt(principal) + interest;
  if (total > BigInt(Number.MAX_SAFE_INTEGER)) throw new Error("Loan total is too large.");
  return { interest_minor: Number(interest), total_payable_minor: Number(total) };
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json(405, { error: "Method not allowed" });
  const bearer = req.headers.get("Authorization") ?? "";
  if (!bearer.startsWith("Bearer ")) return json(401, { error: "Lender sign-in is required." });
  const url = Deno.env.get("SUPABASE_URL");
  const secret = (Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? Deno.env.get("SUPABASE_SECRET_KEY"));
  if (!url || !secret) return json(500, { error: "BREM cloud service is not configured." });
  const admin = createClient(url, secret, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: authData, error: authError } = await admin.auth.getUser(bearer.slice(7));
  if (authError || !authData.user) return json(401, { error: "Invalid lender session." });
  const { data: lender } = await admin.from("brem_lenders").select("user_id").eq("user_id", authData.user.id).maybeSingle();
  if (!lender) return json(403, { error: "Only a lender can create a loan offer." });

  let body: {
    customer_id?: string; principal_minor?: number; monthly_interest_basis_points?: number;
    term_value?: number; term_unit?: string; disbursement_method?: string; service_provider_phone?: string; notes?: string;
  };
  try { body = await req.json(); } catch { return json(400, { error: "Invalid request body." }); }
  const principal = Number(body.principal_minor);
  const interest = Number(body.monthly_interest_basis_points);
  const term = Number(body.term_value);
  const unit = body.term_unit ?? "";
  if (!body.customer_id || !Number.isSafeInteger(principal) || principal <= 0) return json(400, { error: "Enter a valid loan amount." });
  if (!Number.isInteger(interest) || interest < 0 || interest > 100000) return json(400, { error: "Enter a valid monthly interest rate." });
  if (!Number.isInteger(term) || term < 1 || term > 1200 || !["DAYS","WEEKS","MONTHS","YEARS"].includes(unit)) return json(400, { error: "Enter a valid loan duration." });
  const disbursementMethod = body.disbursement_method ?? "CASH";
  if (!["CASH","MPESA","AIRTEL_MONEY","TIGO_PESA","HALOPESA","OTHER"].includes(disbursementMethod)) return json(400, { error: "Enter a valid disbursement method." });

  const { data: customer } = await admin.from("brem_customers")
    .select("id, lender_user_id, full_name, customer_code, phone")
    .eq("id", body.customer_id)
    .eq("lender_user_id", authData.user.id)
    .maybeSingle();
  if (!customer) return json(404, { error: "Customer not found in this lender account." });

  const issuedAt = new Date();
  const dueAt = dueDate(issuedAt, term, unit);
  const amounts = calculateLoanAmounts(principal, interest, term, unit);
  const snapshot = {
    customer_code: customer.customer_code,
    customer_name: customer.full_name,
    principal_minor: principal,
    interest_minor: amounts.interest_minor,
    total_payable_minor: amounts.total_payable_minor,
    monthly_interest_basis_points: interest,
    term_value: term,
    term_unit: unit,
    issued_at: issuedAt.toISOString(),
    due_at: dueAt.toISOString(),
    disbursement_method: disbursementMethod,
    service_provider_phone: (body.service_provider_phone ?? "").trim(),
    notes: (body.notes ?? "").trim(),
    currency: "TZS",
  };
  const termsHash = await sha256(JSON.stringify(snapshot));
  const { data: loan, error } = await admin.from("brem_loan_offers").insert({
    lender_user_id: authData.user.id,
    customer_id: customer.id,
    principal_minor: principal,
    monthly_interest_basis_points: interest,
    term_value: term,
    term_unit: unit,
    issued_at: issuedAt.toISOString(),
    due_at: dueAt.toISOString(),
    disbursement_method: disbursementMethod,
    service_provider_phone: snapshot.service_provider_phone,
    notes: snapshot.notes,
    terms_snapshot: snapshot,
    terms_hash: termsHash,
    status: "PENDING_CUSTOMER",
  }).select("id, status, terms_snapshot, terms_hash").single();
  if (error) return json(500, { error: "Could not save the loan offer." });
  return json(201, { loan_id: loan.id, status: loan.status, terms: loan.terms_snapshot, terms_hash: loan.terms_hash });
});
