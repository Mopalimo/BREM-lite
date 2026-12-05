import { createClient } from "npm:@supabase/supabase-js@2.120.0";
import { isValidInviteToken, sha256Hex } from "../_shared/invite_security.ts";

const html = (body: string) => new Response(body, {
  status: 200,
  headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store" },
});
const escapeHtml = (value: string) => value.replace(/[&<>"']/g, (char) => ({
  "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;",
}[char] ?? char));

Deno.serve(async (req) => {
  if (req.method !== "GET") return new Response("Method not allowed", { status: 405 });
  const token = new URL(req.url).searchParams.get("token") ?? "";
  if (!isValidInviteToken(token)) return html("<h2>Link ya mwaliko si sahihi.</h2>");

  const url = Deno.env.get("SUPABASE_URL");
  const secret = (Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? Deno.env.get("SUPABASE_SECRET_KEY"));
  if (!url || !secret) return new Response("BREM cloud service is not configured.", { status: 503 });

  const tokenHash = await sha256Hex(token);
  const admin = createClient(url, secret, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: invite } = await admin.from("brem_customer_invites")
    .select("status, expires_at")
    .eq("token_hash", tokenHash)
    .maybeSingle();

  if (!invite || invite.status !== "PENDING" || new Date(invite.expires_at).getTime() <= Date.now()) {
    return html("<main><h2>Mwaliko umeisha muda au tayari umetumika.</h2><p>Muombe mkopeshaji akutumie link mpya.</p></main>");
  }

  const deepLink = `brem-lite://invite?token=${encodeURIComponent(token)}`;
  return html(`<!doctype html><html lang="sw"><meta name="viewport" content="width=device-width, initial-scale=1"><title>BREM Lite Invite</title><body style="font-family:Arial,sans-serif;max-width:520px;margin:48px auto;padding:20px;color:#10243a"><h2>Karibu BREM Lite</h2><p>Umealikwa kufungua akaunti yako ya mteja.</p><p>Fungua programu ya BREM Lite ili kuweka password yako binafsi.</p><a href="${escapeHtml(deepLink)}" style="display:inline-block;padding:14px 22px;background:#159b70;color:white;text-decoration:none;border-radius:10px;font-weight:bold">Fungua BREM Lite</a><p style="color:#687789;font-size:13px">Kama programu haijafunguka, hakikisha BREM Lite imesakinishwa kisha gusa link tena.</p></body></html>`);
});
