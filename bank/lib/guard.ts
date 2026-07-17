// Authorization guards for route handlers.

import { sessionFromRequest } from "./auth";
import type { SessionClaims } from "./types";

export class AuthError extends Error {
  constructor(public code: string, message: string, public status: number) {
    super(message);
    this.name = "AuthError";
  }
}

// Require a valid Bearer session; optionally require it to match a given account.
export async function requireSession(
  req: Request,
  accountNumber?: string
): Promise<SessionClaims> {
  const session = await sessionFromRequest(req);
  if (!session) {
    throw new AuthError("UNAUTHENTICATED", "Missing or invalid session token", 401);
  }
  if (accountNumber && session.accountNumber !== accountNumber) {
    throw new AuthError("FORBIDDEN", "Session does not own this account", 403);
  }
  return session;
}

// The DAL sends a shared service key to freeze/release services. This is a
// service-to-service trust boundary, separate from the user session.
export function requireDalKey(req: Request): void {
  const provided = req.headers.get("x-service-key") ?? "";
  const expected = process.env.DAL_SERVICE_KEY ?? "";
  if (!expected || provided !== expected) {
    throw new AuthError("FORBIDDEN", "Invalid DAL service key", 403);
  }
}

export function requireAdminKey(req: Request): void {
  const url = new URL(req.url);
  const provided =
    req.headers.get("x-admin-key") ?? url.searchParams.get("key") ?? "";
  const expected = process.env.ADMIN_API_KEY ?? "";
  if (!expected || provided !== expected) {
    throw new AuthError("FORBIDDEN", "Invalid admin key", 403);
  }
}
