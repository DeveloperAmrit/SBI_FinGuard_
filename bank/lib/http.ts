// Small JSON response helpers + error mapping shared by all route handlers.

import { NextResponse } from "next/server";
import { DbError } from "./db";
import { AuthError } from "./guard";

export function ok(data: unknown, status = 200): NextResponse {
  return NextResponse.json({ ok: true, data }, { status });
}

export function fail(code: string, message: string, status = 400): NextResponse {
  return NextResponse.json({ ok: false, error: { code, message } }, { status });
}

// Substrings that indicate the server couldn't reach Supabase (network/DNS/TLS),
// rather than a business-rule error. supabase-js may surface these either as a
// returned `{error}` (wrapped into DbError "DB_ERROR") or as a thrown fetch error.
const CONNECTION_HINTS = [
  "fetch failed",
  "econnrefused",
  "enotfound",
  "etimedout",
  "eai_again",
  "getaddrinfo",
  "enetunreach",
  "socket hang up",
  "network",
  "und_err",
  "terminated",
  "certificate",
  "tls",
];

function isConnectionError(message: string): boolean {
  const m = message.toLowerCase();
  return CONNECTION_HINTS.some((h) => m.includes(h));
}

const DB_UNREACHABLE_MSG =
  "Cannot reach the database (Supabase). Check the server's internet connection, " +
  "that SUPABASE_URL / SUPABASE_SERVICE_ROLE_KEY are correct, and that the Supabase " +
  "project isn't paused.";

// Convert a thrown error into a sensible HTTP response — and LOG anything that is a
// real server/DB problem (connectivity, config, unexpected) so it's visible in the
// bank server console.
export function handleError(err: unknown): NextResponse {
  if (err instanceof AuthError) {
    // Expected client-side auth failures — not logged.
    return fail(err.code, err.message, err.status);
  }

  const rawMessage = err instanceof Error ? err.message : String(err);
  const stack = err instanceof Error ? err.stack : undefined;

  if (err instanceof DbError) {
    // STEALTH lock: present as a generic upstream outage — no FinGuard fingerprint,
    // so a scammer coercing a digital-arrest victim just sees "bank is down".
    if (err.code === "NETWORK_DOWN") {
      return fail(
        "SERVICE_UNAVAILABLE",
        "We are unable to reach the bank servers right now. Please check your connection and try again later.",
        503
      );
    }
    // A DB_ERROR whose message looks like a connectivity failure = Supabase unreachable.
    if (err.code === "DB_ERROR" && isConnectionError(err.message)) {
      console.error("❌ [bank] Supabase connection error:", err.message);
      return fail("DB_UNREACHABLE", DB_UNREACHABLE_MSG, 503);
    }
    const map: Record<string, number> = {
      ACCOUNT_NOT_FOUND: 404,
      ACCOUNT_CLOSED: 409,
      SERVICE_LOCKED: 423, // Locked
      INSUFFICIENT_FUNDS: 402, // Payment Required
      INVALID_AMOUNT: 400,
      SAME_ACCOUNT: 400,
      USER_CREATE_FAILED: 409,
      ACCOUNT_CREATE_FAILED: 409,
    };
    const status = map[err.code] ?? 500;
    // Log DB errors that aren't ordinary business-rule rejections.
    if (status >= 500) console.error("❌ [bank] DbError:", err.code, "-", err.message);
    return fail(err.code, err.message, status);
  }

  // Non-DbError thrown (config, a thrown fetch error, or an unexpected bug).
  if (rawMessage.includes("Supabase not configured")) {
    console.error("❌ [bank] Supabase not configured (missing SUPABASE_URL / SERVICE_ROLE_KEY).");
    return fail("NOT_CONFIGURED", rawMessage, 503);
  }
  if (isConnectionError(rawMessage)) {
    console.error("❌ [bank] Supabase/network connection error:", rawMessage);
    if (stack) console.error(stack);
    return fail("DB_UNREACHABLE", DB_UNREACHABLE_MSG, 503);
  }

  console.error("❌ [bank] Unhandled error:", rawMessage);
  if (stack) console.error(stack);
  return fail("INTERNAL", rawMessage, 500);
}

export async function readJson<T>(req: Request): Promise<T> {
  try {
    return (await req.json()) as T;
  } catch {
    return {} as T;
  }
}
