import { NextResponse } from "next/server";
import { transfer } from "@/lib/db";
import { requireSession } from "@/lib/guard";
import { fail, handleError, ok, readJson } from "@/lib/http";
import type { TxnChannel } from "@/lib/types";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

interface Body {
  from?: string;
  to?: string;
  amount?: number;
  channel?: TxnChannel;
  description?: string;
}

// Transfer money between two accounts. The session must own the sending account.
// Atomic in the DB; the sender's lock/funds rules are enforced first.
export async function POST(req: Request): Promise<NextResponse> {
  try {
    const body = await readJson<Body>(req);
    if (!body.from || !body.to) {
      return fail("INVALID_INPUT", "from and to account numbers are required", 400);
    }
    if (typeof body.amount !== "number" || body.amount <= 0) {
      return fail("INVALID_AMOUNT", "amount must be a positive number", 400);
    }
    await requireSession(req, body.from);

    const txn = await transfer({
      from: body.from,
      to: body.to,
      amount: body.amount,
      channel: body.channel ?? "IMPS",
      description: body.description,
    });
    return ok({ transaction: txn, balance: txn.balance_after }, 201);
  } catch (err) {
    return handleError(err);
  }
}
