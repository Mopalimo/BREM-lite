import {
  isInviteOwnedAuthUser,
  isStaleInviteClaim,
  isValidInviteToken,
  isValidPassword,
  randomHex,
  sha256Hex,
} from "../functions/_shared/invite_security.ts";

Deno.test("invite tokens must be 256-bit lowercase hexadecimal", () => {
  if (!isValidInviteToken("a".repeat(64))) throw new Error("Valid token was rejected");
  if (isValidInviteToken("a".repeat(63))) throw new Error("Short token was accepted");
  if (isValidInviteToken("A".repeat(64))) throw new Error("Uppercase token was accepted");
  if (isValidInviteToken("g".repeat(64))) throw new Error("Non-hex token was accepted");
});

Deno.test("random invite token has the required 64-character format", () => {
  const token = randomHex(32);
  if (!isValidInviteToken(token)) throw new Error("Generated token format is invalid");
});

Deno.test("password length policy is enforced", () => {
  if (!isValidPassword("BremPass8")) throw new Error("Valid password was rejected");
  if (isValidPassword("short")) throw new Error("Short password was accepted");
  if (isValidPassword("x".repeat(129))) throw new Error("Oversized password was accepted");
});

Deno.test("SHA-256 helper returns the known empty-string digest", async () => {
  const digest = await sha256Hex("");
  if (digest !== "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855") {
    throw new Error("SHA-256 digest did not match the known value");
  }
});

Deno.test("stale invitation claims can be recovered but fresh or invalid claims cannot", () => {
  const now = Date.parse("2026-12-08T12:00:00.000Z");
  if (!isStaleInviteClaim("2026-12-08T11:49:59.999Z", now)) {
    throw new Error("Claim older than the lease was not marked stale");
  }
  if (isStaleInviteClaim("2026-12-08T11:50:00.001Z", now)) {
    throw new Error("Fresh claim was incorrectly marked stale");
  }
  if (isStaleInviteClaim(null, now)) throw new Error("Missing claim timestamp was accepted");
  if (isStaleInviteClaim("not-a-date", now)) throw new Error("Invalid claim timestamp was accepted");
});

Deno.test("only the matching customer-owned Auth account can be reused", () => {
  const valid = {
    email: "brm-a1b2c3d4@accounts.brem.invalid",
    app_metadata: { brem_role: "customer", brem_customer_id: "customer-123" },
  };
  if (!isInviteOwnedAuthUser(valid, "BRM-A1B2C3D4@accounts.brem.invalid", "customer-123")) {
    throw new Error("Matching customer Auth account was rejected");
  }
  if (isInviteOwnedAuthUser(valid, "other@accounts.brem.invalid", "customer-123")) {
    throw new Error("Different email was accepted");
  }
  if (isInviteOwnedAuthUser(valid, "BRM-A1B2C3D4@accounts.brem.invalid", "customer-999")) {
    throw new Error("Different customer account was accepted");
  }
  if (isInviteOwnedAuthUser({
    email: valid.email,
    app_metadata: { brem_role: "owner", brem_customer_id: "customer-123" },
  }, valid.email, "customer-123")) {
    throw new Error("Non-customer Auth role was accepted");
  }
});
