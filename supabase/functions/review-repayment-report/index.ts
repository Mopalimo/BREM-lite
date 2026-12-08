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
  if (!lender) return json(403, { error: "Only a lender can review repayments." });

  let body: { report_id?: string; decision?: string; reviewer_note?: string };
  try { body = await req.json(); } catch { return json(400, { error: "Invalid request body." }); }
  if (!body.report_id || !UUID.test(body.report_id) || !["CONFIRMED", "DECLINED"].includes(body.decision ?? ""))
    return json(400, { error: "Choose a valid report and decision." });

  const { data, error } = await admin.rpc("brem_review_repayment_report", {
    p_report_id: body.report_id,
    p_lender_user_id: auth.user.id,
    p_decision: body.decision,
    p_reviewer_note: (body.reviewer_note ?? "").trim().slice(0, 1000),
  });
  if (error) {
    const status = error.code === "42501" ? 403 :
      error.code === "P0002" ? 404 :
      error.code === "22003" || error.code === "40001" ? 409 : 400;
    return json(status, { error: error.message });
  }
  return json(200, { report: data });
});
