import { NextResponse } from "next/server";
import { getAccountByNumber, isLockActive, listDalEvents } from "@/lib/db";
import { AuthError, requireDalKey, requireSession } from "@/lib/guard";
import { fail, handleError, ok } from "@/lib/http";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

// Current lock state + recent DAL events for an account. Accessible either with
// the DAL service key (service-to-service) or the account owner's session.
export async function GET(req: Request): Promise<NextResponse> {
  try {
    const url = new URL(req.url);
    const accountNumber = url.searchParams.get("accountNumber");
    if (!accountNumber) {
      return fail("INVALID_ACCOUNT", "accountNumber query param is required", 400);
    }

    // Allow either auth path.
    try {
      requireDalKey(req);
    } catch {
      await requireSession(req, accountNumber);
    }

    const account = await getAccountByNumber(accountNumber);
    if (!account) return fail("ACCOUNT_NOT_FOUND", "Account not found", 404);

    const events = await listDalEvents(account.account_number, 20);
    // This endpoint is DAL-key (or owner) authed, so it reveals the TRUE lock
    // state including stealth — unlike the public account GET which masks it.
    return ok({
      accountNumber: account.account_number,
      status: account.status,
      lockedServices: account.locked_services,
      lockMode: account.lock_mode,
      lockExpiresAt: account.lock_expires_at,
      locked: isLockActive(account),
      recentEvents: events,
    });
  } catch (err) {
    if (err instanceof AuthError) return handleError(err);
    return handleError(err);
  }
}
