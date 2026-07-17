import type { OtpProvider, SendResult } from "./provider";

// Twilio programmable SMS. Set OTP_PROVIDER=twilio plus TWILIO_ACCOUNT_SID,
// TWILIO_AUTH_TOKEN and TWILIO_VERIFY_SERVICE_SID (used here as the messaging
// service / from). This uses the plain Messages API so we control the code
// ourselves (kept consistent with the mock + Fast2SMS providers).
export class TwilioProvider implements OtpProvider {
  readonly name = "twilio";

  async send(
    mobileNumber: string,
    code: string,
    _purpose: string
  ): Promise<SendResult> {
    const sid = process.env.TWILIO_ACCOUNT_SID;
    const token = process.env.TWILIO_AUTH_TOKEN;
    const from = process.env.TWILIO_VERIFY_SERVICE_SID; // messaging service SID or from-number
    if (!sid || !token || !from) {
      throw new Error(
        "Twilio not configured: set TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN, TWILIO_VERIFY_SERVICE_SID"
      );
    }

    const body = new URLSearchParams({
      To: mobileNumber,
      Body: `Your FinGuard bank OTP is ${code}. Do not share it with anyone.`,
    });
    // Twilio accepts either MessagingServiceSid or From.
    if (from.startsWith("MG")) body.set("MessagingServiceSid", from);
    else body.set("From", from);

    const res = await fetch(
      `https://api.twilio.com/2010-04-01/Accounts/${sid}/Messages.json`,
      {
        method: "POST",
        headers: {
          Authorization:
            "Basic " + Buffer.from(`${sid}:${token}`).toString("base64"),
          "Content-Type": "application/x-www-form-urlencoded",
        },
        body,
      }
    );
    if (!res.ok) {
      throw new Error(`Twilio send failed: ${res.status} ${await res.text()}`);
    }
    return { provider: this.name };
  }
}
