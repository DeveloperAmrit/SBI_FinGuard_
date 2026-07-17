import { NextResponse } from "next/server";
import { createUserWithAccount } from "@/lib/db";
import { fail, handleError, ok, readJson } from "@/lib/http";
import { generateAccountNumber, isValidMobile, normalizeMobile } from "@/lib/util";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

interface Body {
  fullName?: string;
  mobileNumber?: string;
  email?: string;
  accountType?: string;
}

// Create a bank customer + account. The returned accountNumber is what the user
// types into the FinGuard app to log in; OTPs go to the associated mobile.
export async function POST(req: Request): Promise<NextResponse> {
  try {
    const body = await readJson<Body>(req);
    if (!body.fullName || body.fullName.trim().length < 2) {
      return fail("INVALID_NAME", "fullName is required", 400);
    }
    if (!body.mobileNumber || !isValidMobile(body.mobileNumber)) {
      return fail("INVALID_MOBILE", "A valid mobileNumber is required", 400);
    }

    const mobile = normalizeMobile(body.mobileNumber);

    // Retry a couple of times on the (rare) account-number collision.
    let lastErr: unknown = null;
    for (let attempt = 0; attempt < 3; attempt++) {
      try {
        const { user, account } = await createUserWithAccount({
          fullName: body.fullName.trim(),
          mobileNumber: mobile,
          email: body.email ?? null,
          accountNumber: generateAccountNumber(),
          accountType: body.accountType,
        });
        return ok(
          {
            accountNumber: account.account_number,
            ifsc: account.ifsc,
            accountType: account.account_type,
            balance: account.balance,
            user: { id: user.id, fullName: user.full_name, mobileNumber: user.mobile_number },
          },
          201
        );
      } catch (e) {
        lastErr = e;
        const msg = e instanceof Error ? e.message : "";
        // Unique violation on mobile => real conflict, do not retry.
        if (msg.includes("users_mobile_number_key") || msg.toLowerCase().includes("mobile")) {
          return fail("MOBILE_EXISTS", "This mobile number is already registered", 409);
        }
        // else assume account-number collision and retry
      }
    }
    throw lastErr;
  } catch (err) {
    return handleError(err);
  }
}
