import { NextResponse } from "next/server";
import { listAllTransactions } from "@/lib/db";
import { requireAdminKey } from "@/lib/guard";
import { handleError, ok } from "@/lib/http";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

// Admin: every transaction across all accounts (newest first), each tagged with
// its owning account number. Guarded by ADMIN_API_KEY.
export async function GET(req: Request): Promise<NextResponse> {
  try {
    requireAdminKey(req);
    const url = new URL(req.url);
    const limit = Math.min(Number(url.searchParams.get("limit") ?? "200"), 500);
    const transactions = await listAllTransactions(limit);
    return ok({ transactions });
  } catch (err) {
    return handleError(err);
  }
}
