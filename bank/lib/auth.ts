// OTP hashing + session-JWT signing/verification.
// Session tokens are the placeholder credential the FinGuard app stores after a
// successful OTP login. Real device-binding / refresh flow is future work.

import { createHash, randomInt, timingSafeEqual } from "crypto";
import { SignJWT, jwtVerify } from "jose";
import type { SessionClaims } from "./types";

function pepper(): string {
  return process.env.OTP_PEPPER ?? "finguard-dev-pepper";
}

export function generateOtp(): string {
  const len = Number(process.env.OTP_LENGTH ?? "6");
  const max = 10 ** len;
  return randomInt(0, max).toString().padStart(len, "0");
}

export function hashOtp(accountNumber: string, code: string): string {
  return createHash("sha256")
    .update(`${accountNumber}:${code}:${pepper()}`)
    .digest("hex");
}

export function otpMatches(
  accountNumber: string,
  code: string,
  storedHash: string
): boolean {
  const candidate = hashOtp(accountNumber, code);
  const a = Buffer.from(candidate);
  const b = Buffer.from(storedHash);
  if (a.length !== b.length) return false;
  return timingSafeEqual(a, b);
}

function jwtSecret(): Uint8Array {
  const secret = process.env.BANK_JWT_SECRET;
  if (!secret) throw new Error("BANK_JWT_SECRET not set");
  return new TextEncoder().encode(secret);
}

export async function signSession(claims: SessionClaims): Promise<string> {
  const ttl = Number(process.env.BANK_JWT_TTL_SECONDS ?? "2592000");
  return new SignJWT({
    accountNumber: claims.accountNumber,
    accountId: claims.accountId,
  })
    .setProtectedHeader({ alg: "HS256" })
    .setSubject(claims.sub)
    .setIssuedAt()
    .setIssuer("finguard-bank")
    .setExpirationTime(`${ttl}s`)
    .sign(jwtSecret());
}

export async function verifySession(token: string): Promise<SessionClaims> {
  const { payload } = await jwtVerify(token, jwtSecret(), {
    issuer: "finguard-bank",
  });
  return {
    sub: String(payload.sub),
    accountNumber: String(payload.accountNumber),
    accountId: String(payload.accountId),
  };
}

// Extract + verify the Bearer token on a request. Returns null if absent/invalid.
export async function sessionFromRequest(
  req: Request
): Promise<SessionClaims | null> {
  const header = req.headers.get("authorization") ?? "";
  const match = header.match(/^Bearer\s+(.+)$/i);
  if (!match) return null;
  try {
    return await verifySession(match[1]);
  } catch {
    return null;
  }
}
