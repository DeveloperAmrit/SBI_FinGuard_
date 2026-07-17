import type { OtpProvider, SendResult } from "./provider";

// Default provider: no external gateway. Prints the OTP to the server log and,
// when OTP_EXPOSE_DEV=true, returns it so the login flow can be tested locally.
export class MockOtpProvider implements OtpProvider {
  readonly name = "mock";

  async send(
    mobileNumber: string,
    code: string,
    purpose: string
  ): Promise<SendResult> {
    // eslint-disable-next-line no-console
    console.log(
      `[OTP:mock] ${purpose} code for ${mobileNumber} => ${code} (dev only)`
    );
    const expose = (process.env.OTP_EXPOSE_DEV ?? "").toLowerCase() === "true";
    return { provider: this.name, devCode: expose ? code : undefined };
  }
}
