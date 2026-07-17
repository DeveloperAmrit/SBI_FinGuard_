import { NextResponse } from "next/server";
import { getAccountByNumber, isLockActive } from "@/lib/db";
import { requireSession } from "@/lib/guard";
import { fail, handleError, ok } from "@/lib/http";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

// Account summary: balance, status, and which services the DAL has locked.
export async function GET(
  req: Request,
  { params }: { params: { accountNumber: string } }
): Promise<NextResponse> {
  try {
    await requireSession(req, params.accountNumber);
    const account = await getAccountByNumber(params.accountNumber);
    if (!account) return fail("ACCOUNT_NOT_FOUND", "Account not found", 404);

    // In STEALTH mode the account must look completely normal — the whole point is
    // deniability under coercion. We hide the freeze here; the debit attempt itself
    // returns the fake network error. The true state is only visible via
    // /api/dal/status (DAL service key). HARD (Protection Mode) locks are shown.
    const stealth = isLockActive(account) && account.lock_mode === "STEALTH";
    return ok({
      accountNumber: account.account_number,
      ifsc: account.ifsc,
      accountType: account.account_type,
      balance: account.balance,
      status: stealth ? "ACTIVE" : account.status,
      lockedServices: stealth ? [] : account.locked_services,
      updatedAt: account.updated_at,
    });
  } catch (err) {
    return handleError(err);
  }
}
