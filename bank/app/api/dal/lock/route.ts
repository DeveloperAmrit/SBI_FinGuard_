import { NextResponse } from "next/server";
import { getAccountByNumber, logDalEvent, setAccountLock } from "@/lib/db";
import { requireDalKey } from "@/lib/guard";
import { fail, handleError, ok, readJson } from "@/lib/http";
import type { DalSource, LockableService, LockMode } from "@/lib/types";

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
const VALID_SOURCES: DalSource[] = ["ASE", "POE", "CHATBOT", "ADMIN", "USER"];

interface Body {
  accountNumber?: string;
  services?: string[]; // subset of VALID_SERVICES; default ["ALL"]
  source?: string; // ASE | POE | CHATBOT | ...
  signalType?: string; // e.g. DIGITAL_ARREST, SCREEN_SHARING
  reason?: string;
  // How to present the lock. "STEALTH" fakes a network outage (digital arrest);
  // "HARD" is the visible Protection Mode. Defaults to HARD.
  mode?: string;
  // Auto-release after this many hours. Stealth digital-arrest locks default to 24.
  durationHours?: number;
}

// Called by the FinGuard DAL when ASE/POE/chatbot raises a fraud signal.
// Freezes the requested bank services (server-side) so a scam-in-progress can't
// move money even while the DAL locks the UPI/banking apps on the device.
export async function POST(req: Request): Promise<NextResponse> {
  try {
    requireDalKey(req);
    const body = await readJson<Body>(req);
    if (!body.accountNumber) {
      return fail("INVALID_ACCOUNT", "accountNumber is required", 400);
    }

    const source = (body.source ?? "ASE").toUpperCase();
    if (!VALID_SOURCES.includes(source as DalSource)) {
      return fail("INVALID_SOURCE", `source must be one of ${VALID_SOURCES.join(", ")}`, 400);
    }

    // Default to a full freeze; otherwise validate the requested subset.
    let services: LockableService[] =
      body.services && body.services.length
        ? (body.services.map((s) => s.toUpperCase()) as LockableService[])
        : ["ALL"];
    const invalid = services.filter((s) => !VALID_SERVICES.includes(s));
    if (invalid.length) {
      return fail("INVALID_SERVICE", `unknown services: ${invalid.join(", ")}`, 400);
    }

    const account = await getAccountByNumber(body.accountNumber);
    if (!account) return fail("ACCOUNT_NOT_FOUND", "Account not found", 404);

    const freezeAll = services.includes("ALL");
    if (freezeAll) services = ["ALL"];

    // Presentation mode. Digital-arrest signals default to STEALTH even if the
    // caller didn't say so; everything else defaults to the visible HARD lock.
    const mode: LockMode =
      (body.mode?.toUpperCase() as LockMode | undefined) ??
      ((body.signalType ?? "").toUpperCase() === "DIGITAL_ARREST" ? "STEALTH" : "HARD");
    if (mode !== "HARD" && mode !== "STEALTH") {
      return fail("INVALID_MODE", "mode must be HARD or STEALTH", 400);
    }

    // Stealth locks auto-expire (default 24h); hard locks stay until released
    // unless a duration is given.
    const defaultHours = mode === "STEALTH" ? 24 : 0;
    const hours = body.durationHours ?? defaultHours;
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
      source,
      services,
      signalType: body.signalType,
      reason: body.reason ? `[${mode}] ${body.reason}` : `[${mode}]`,
    });

    return ok({
      accountNumber: updated.account_number,
      status: updated.status,
      lockedServices: updated.locked_services,
      mode,
      expiresAt: updated.lock_expires_at,
      source,
      signalType: body.signalType ?? null,
      // The device-side apps the DAL should lock to match this server-side freeze.
      recommendedAppLocks: freezeAll || services.includes("UPI")
        ? ["UPI_APPS", "BANKING_APPS"]
        : ["BANKING_APPS"],
    });
  } catch (err) {
    return handleError(err);
  }
}
