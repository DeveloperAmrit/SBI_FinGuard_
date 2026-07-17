// Pluggable OTP delivery. The rest of the app depends only on this interface;
// swap the concrete provider with the OTP_PROVIDER env var.

export interface SendResult {
  provider: string;
  // DEV ONLY: the mock provider echoes the code so the flow is testable without
  // a real SMS gateway. Real providers leave this undefined.
  devCode?: string;
}

export interface OtpProvider {
  readonly name: string;
  send(mobileNumber: string, code: string, purpose: string): Promise<SendResult>;
}

import { MockOtpProvider } from "./mock";
import { Fast2SmsProvider } from "./fast2sms";
import { TwilioProvider } from "./twilio";

let cached: OtpProvider | null = null;

export function getOtpProvider(): OtpProvider {
  if (cached) return cached;
  const choice = (process.env.OTP_PROVIDER ?? "mock").toLowerCase();
  switch (choice) {
    case "fast2sms":
      cached = new Fast2SmsProvider();
      break;
    case "twilio":
      cached = new TwilioProvider();
      break;
    case "mock":
    default:
      cached = new MockOtpProvider();
      break;
  }
  return cached;
}
