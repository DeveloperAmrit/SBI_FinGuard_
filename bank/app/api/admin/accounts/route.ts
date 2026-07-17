import { NextResponse } from "next/server";
import { listAccounts } from "@/lib/db";
import { requireAdminKey } from "@/lib/guard";
import { handleError, ok } from "@/lib/http";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

// Admin: list every account with balance + lock state. Guarded by ADMIN_API_KEY.
export async function GET(req: Request): Promise<NextResponse> {
  try {
    requireAdminKey(req);
    const accounts = await listAccounts();
    return ok({
      accounts: accounts.map((a) => ({
        accountNumber: a.account_number,
        accountType: a.account_type,
        balance: a.balance,
        status: a.status,
        lockedServices: a.locked_services,
        updatedAt: a.updated_at,
      })),
    });
  } catch (err) {
    return handleError(err);
  }
}
