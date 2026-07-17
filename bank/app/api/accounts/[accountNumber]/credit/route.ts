import { NextResponse } from "next/server";
import { credit } from "@/lib/db";
import { requireSession } from "@/lib/guard";
import { fail, handleError, ok, readJson } from "@/lib/http";
import type { TxnChannel } from "@/lib/types";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

interface Body {
  amount?: number;
  channel?: TxnChannel;
  description?: string;
  counterparty?: string;
}

// Credit the account (simulate incoming money). Credits are never blocked by a
// DAL lock — only outgoing money is.
export async function POST(
  req: Request,
  { params }: { params: { accountNumber: string } }
): Promise<NextResponse> {
  try {
    await requireSession(req, params.accountNumber);
    const body = await readJson<Body>(req);
    if (typeof body.amount !== "number" || body.amount <= 0) {
      return fail("INVALID_AMOUNT", "amount must be a positive number", 400);
    }
    const txn = await credit({
      accountNumber: params.accountNumber,
      amount: body.amount,
      channel: body.channel,
      description: body.description,
      counterparty: body.counterparty,
    });
    return ok({ transaction: txn, balance: txn.balance_after }, 201);
  } catch (err) {
    return handleError(err);
  }
}
