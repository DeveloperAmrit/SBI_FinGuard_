import { NextResponse } from "next/server";
import { getAccountByNumber, logDalEvent, setAccountLock } from "@/lib/db";
import { requireDalKey } from "@/lib/guard";
import { fail, handleError, ok, readJson } from "@/lib/http";
import type { DalSource } from "@/lib/types";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

const VALID_SOURCES: DalSource[] = ["ASE", "POE", "CHATBOT", "ADMIN", "USER"];

interface Body {
  accountNumber?: string;
  source?: string;
  reason?: string;
}

// Release all service locks once the threat is cleared (user confirmed safe,
// guardian approval, admin override). Restores the account to ACTIVE.
export async function POST(req: Request): Promise<NextResponse> {
  try {
    requireDalKey(req);
    const body = await readJson<Body>(req);
    if (!body.accountNumber) {
      return fail("INVALID_ACCOUNT", "accountNumber is required", 400);
    }
    const source = (body.source ?? "USER").toUpperCase();
    if (!VALID_SOURCES.includes(source as DalSource)) {
      return fail("INVALID_SOURCE", `source must be one of ${VALID_SOURCES.join(", ")}`, 400);
    }

    const account = await getAccountByNumber(body.accountNumber);
    if (!account) return fail("ACCOUNT_NOT_FOUND", "Account not found", 404);

    const updated = await setAccountLock({
      accountNumber: account.account_number,
      services: [],
      freezeAll: false,
      mode: "NONE",
      expiresAt: null,
    });

    await logDalEvent({
      accountId: account.id,
      accountNumber: account.account_number,
      action: "UNLOCK",
      source,
      services: [],
      reason: body.reason,
    });

    return ok({
      accountNumber: updated.account_number,
      status: updated.status,
      lockedServices: updated.locked_services,
      source,
    });
  } catch (err) {
    return handleError(err);
  }
}
