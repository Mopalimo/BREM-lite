export function isValidInviteToken(value: string): boolean {
  return /^[a-f0-9]{64}$/.test(value);
}

export function isValidPassword(value: string): boolean {
  return value.length >= 8 && value.length <= 128;
}

export function randomHex(byteLength: number): string {
  const bytes = new Uint8Array(byteLength);
  crypto.getRandomValues(bytes);
  return [...bytes].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}

export async function sha256Hex(value: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return [...new Uint8Array(digest)].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}

/** Returns true when an activation claim is old enough to be safely reclaimed. */
export function isStaleInviteClaim(
  claimedAt: string | null,
  nowMs = Date.now(),
  leaseMs = 10 * 60 * 1000,
): boolean {
  if (!claimedAt) return false;
  const claimedAtMs = new Date(claimedAt).getTime();
  return Number.isFinite(claimedAtMs) && nowMs - claimedAtMs >= leaseMs;
}
