import { NextResponse } from "next/server";
import { getAccountByNumber, insertOtp } from "@/lib/db";
import { fail, handleError, ok, readJson } from "@/lib/http";
import { generateOtp, hashOtp } from "@/lib/auth";
import { getOtpProvider } from "@/lib/otp/provider";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

interface Body {
  accountNumber?: string;
  purpose?: string;
}

// Step 1 of app login: the user submits their account number; we send an OTP to
// the mobile number associated with that account at the bank.
export async function POST(req: Request): Promise<NextResponse> {
  try {
    const body = await readJson<Body>(req);
    if (!body.accountNumber) {
      return fail("INVALID_ACCOUNT", "accountNumber is required", 400);
    }
    const purpose = body.purpose ?? "LOGIN";

    const account = await getAccountByNumber(body.accountNumber);
    // Do not reveal whether the account exists — respond the same either way,
    // but only actually send when it does.
    if (!account) {
      return ok({ sent: true, message: "If the account exists, an OTP was sent." });
    }

    const { getUserById } = await import("@/lib/db");
    const user = await getUserById(account.user_id);
    if (!user) {
      return ok({ sent: true, message: "If the account exists, an OTP was sent." });
    }

    const code = generateOtp();
    const ttl = Number(process.env.OTP_TTL_SECONDS ?? "300");
    const expiresAt = new Date(Date.now() + ttl * 1000);

    await insertOtp({
      accountNumber: account.account_number,
      mobileNumber: user.mobile_number,
      codeHash: hashOtp(account.account_number, code),
      purpose,
      expiresAt,
    });

    const result = await getOtpProvider().send(user.mobile_number, code, purpose);

    // Mask the destination number for the response.
    const masked = user.mobile_number.replace(/.(?=.{2})/g, "*");

    return ok({
      sent: true,
      provider: result.provider,
      maskedMobile: masked,
      expiresInSeconds: ttl,
      // Present only when the mock provider runs with OTP_EXPOSE_DEV=true.
      devCode: result.devCode,
    });
  } catch (err) {
    return handleError(err);
  }
}
