import type { OtpProvider, SendResult } from "./provider";

// Fast2SMS OTP route (Indian SMS gateway; cheap, small free tier).
// Set OTP_PROVIDER=fast2sms and FAST2SMS_API_KEY to enable.
// Docs: https://docs.fast2sms.com/  (OTP route delivers a numeric variable).
export class Fast2SmsProvider implements OtpProvider {
  readonly name = "fast2sms";

  async send(
    mobileNumber: string,
    code: string,
    _purpose: string
  ): Promise<SendResult> {
    const apiKey = process.env.FAST2SMS_API_KEY;
    if (!apiKey) throw new Error("FAST2SMS_API_KEY not set");

    // Fast2SMS expects a bare 10-digit Indian number (no +91).
    const numbers = mobileNumber.replace(/^\+?91/, "").replace(/\D/g, "");

    const params = new URLSearchParams({
      variables_values: code,
      route: "otp",
      numbers,
    });

    const res = await fetch(
      `https://www.fast2sms.com/dev/bulkV2?${params.toString()}`,
      { method: "GET", headers: { authorization: apiKey } }
    );
    if (!res.ok) {
      throw new Error(`Fast2SMS send failed: ${res.status} ${await res.text()}`);
    }
    return { provider: this.name };
  }
}
