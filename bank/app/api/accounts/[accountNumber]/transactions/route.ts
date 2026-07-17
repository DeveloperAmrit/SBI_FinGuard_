import { NextResponse } from "next/server";
import { getAccountByNumber, listTransactions } from "@/lib/db";
import { requireSession } from "@/lib/guard";
import { fail, handleError, ok } from "@/lib/http";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(
  req: Request,
  { params }: { params: { accountNumber: string } }
): Promise<NextResponse> {
  try {
    await requireSession(req, params.accountNumber);
    const account = await getAccountByNumber(params.accountNumber);
    if (!account) return fail("ACCOUNT_NOT_FOUND", "Account not found", 404);

    const url = new URL(req.url);
    const limit = Math.min(Number(url.searchParams.get("limit") ?? "50"), 200);
    const txns = await listTransactions(account.id, limit);
    return ok({ accountNumber: account.account_number, transactions: txns });
  } catch (err) {
    return handleError(err);
  }
}
