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

// Convert a thrown error into a sensible HTTP response.
export function handleError(err: unknown): NextResponse {
  if (err instanceof AuthError) {
    return fail(err.code, err.message, err.status);
  }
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
    return fail(err.code, err.message, map[err.code] ?? 500);
  }
  const message = err instanceof Error ? err.message : "Unexpected error";
  // Surface a config-not-set situation clearly.
  if (message.includes("Supabase not configured")) {
    return fail("NOT_CONFIGURED", message, 503);
  }
  return fail("INTERNAL", message, 500);
}

export async function readJson<T>(req: Request): Promise<T> {
  try {
    return (await req.json()) as T;
  } catch {
    return {} as T;
  }
}
