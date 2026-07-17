import { NextResponse } from "next/server";
import {
  bumpOtpAttempts,
  getAccountByNumber,
  getLatestOtp,
  getUserById,
  markOtpConsumed,
} from "@/lib/db";
import { fail, handleError, ok, readJson } from "@/lib/http";
import { otpMatches, signSession } from "@/lib/auth";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

const MAX_ATTEMPTS = 5;

interface Body {
  accountNumber?: string;
  otp?: string;
  purpose?: string;
}

// Step 2 of app login: verify the OTP and issue the session token the FinGuard
// app stores as the user's credential.
export async function POST(req: Request): Promise<NextResponse> {
  try {
    const body = await readJson<Body>(req);
    if (!body.accountNumber || !body.otp) {
      return fail("INVALID_INPUT", "accountNumber and otp are required", 400);
    }
    const purpose = body.purpose ?? "LOGIN";

    const row = await getLatestOtp(body.accountNumber, purpose);
    if (!row) {
      return fail("OTP_NOT_FOUND", "No active OTP. Request a new one.", 400);
    }
    if (new Date(row.expires_at).getTime() < Date.now()) {
      return fail("OTP_EXPIRED", "OTP expired. Request a new one.", 400);
    }
    if (row.attempts >= MAX_ATTEMPTS) {
      return fail("TOO_MANY_ATTEMPTS", "Too many attempts. Request a new OTP.", 429);
    }

    if (!otpMatches(body.accountNumber, body.otp, row.code_hash)) {
      await bumpOtpAttempts(row.id, row.attempts + 1);
      return fail("OTP_INVALID", "Incorrect OTP.", 401);
    }

    await markOtpConsumed(row.id);

    const account = await getAccountByNumber(body.accountNumber);
    if (!account) return fail("ACCOUNT_NOT_FOUND", "Account not found", 404);
    const user = await getUserById(account.user_id);
    if (!user) return fail("USER_NOT_FOUND", "User not found", 404);

    const token = await signSession({
      sub: user.id,
      accountNumber: account.account_number,
      accountId: account.id,
    });

    return ok({
      token,
      tokenType: "Bearer",
      account: {
        accountNumber: account.account_number,
        ifsc: account.ifsc,
        accountType: account.account_type,
        balance: account.balance,
        status: account.status,
        lockedServices: account.locked_services,
      },
      user: { id: user.id, fullName: user.full_name, mobileNumber: user.mobile_number },
    });
  } catch (err) {
    return handleError(err);
  }
}
