import { NextResponse } from "next/server";
import { getAccountByNumber, logDalEvent, setAccountLock } from "@/lib/db";
import { requireAdminKey } from "@/lib/guard";
import { fail, handleError, ok, readJson } from "@/lib/http";
import type { LockableService } from "@/lib/types";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

const VALID_SERVICES: LockableService[] = [
  "UPI",
  "NETBANKING",
  "CARD",
  "IMPS",
  "ATM",
  "INTERNAL",
  "ALL",
];

interface Body {
  accountNumber?: string;
  action?: "LOCK" | "UNLOCK";
  services?: string[];
  reason?: string;
  mode?: "HARD" | "STEALTH"; // presentation; default HARD
  durationHours?: number; // auto-release; stealth defaults to 24h
}

// Admin/demo helper: lock or unlock services from the dashboard (source=ADMIN),
// mirroring what the DAL does — but authorized with the admin key so the browser
// never needs the DAL service key.
export async function POST(req: Request): Promise<NextResponse> {
  try {
    requireAdminKey(req);
    const body = await readJson<Body>(req);
    if (!body.accountNumber) {
      return fail("INVALID_ACCOUNT", "accountNumber is required", 400);
    }
    const action = body.action ?? "LOCK";
    const account = await getAccountByNumber(body.accountNumber);
    if (!account) return fail("ACCOUNT_NOT_FOUND", "Account not found", 404);

    if (action === "UNLOCK") {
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
        source: "ADMIN",
        services: [],
        reason: body.reason,
      });
      return ok({ accountNumber: updated.account_number, status: updated.status, lockedServices: updated.locked_services });
    }

    let services: LockableService[] =
      body.services && body.services.length
        ? (body.services.map((s) => s.toUpperCase()) as LockableService[])
        : ["ALL"];
    const invalid = services.filter((s) => !VALID_SERVICES.includes(s));
    if (invalid.length) {
      return fail("INVALID_SERVICE", `unknown services: ${invalid.join(", ")}`, 400);
    }
    const freezeAll = services.includes("ALL");
    if (freezeAll) services = ["ALL"];

    const mode = body.mode === "STEALTH" ? "STEALTH" : "HARD";
    const hours = body.durationHours ?? (mode === "STEALTH" ? 24 : 0);
    const expiresAt = hours > 0 ? new Date(Date.now() + hours * 3600_000) : null;

    const updated = await setAccountLock({
      accountNumber: account.account_number,
      services,
      freezeAll,
      mode,
      expiresAt,
    });
    await logDalEvent({
      accountId: account.id,
      accountNumber: account.account_number,
      action: "LOCK",
      source: "ADMIN",
      services,
      reason: body.reason ? `[${mode}] ${body.reason}` : `[${mode}]`,
    });
    return ok({
      accountNumber: updated.account_number,
      status: updated.status,
      lockedServices: updated.locked_services,
      mode: updated.lock_mode,
      expiresAt: updated.lock_expires_at,
    });
  } catch (err) {
    return handleError(err);
  }
}
