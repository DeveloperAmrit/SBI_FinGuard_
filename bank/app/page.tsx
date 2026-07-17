"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";

type Mode = "login" | "register";

async function post(path: string, body: unknown) {
  const res = await fetch(path, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  const json = await res.json();
  return { ok: res.ok && json.ok, json };
}

export default function LoginPage() {
  const router = useRouter();
  const [mode, setMode] = useState<Mode>("login");

  // login state
  const [accountNumber, setAccountNumber] = useState("");
  const [otpSent, setOtpSent] = useState(false);
  const [otp, setOtp] = useState("");
  const [devCode, setDevCode] = useState<string | null>(null);
  const [masked, setMasked] = useState<string | null>(null);

  // register state
  const [fullName, setFullName] = useState("");
  const [mobile, setMobile] = useState("");

  const [msg, setMsg] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function requestOtp() {
    setBusy(true);
    setMsg(null);
    const { ok, json } = await post("/api/auth/request-otp", { accountNumber });
    setBusy(false);
    if (!ok) return setMsg(json.error?.message ?? "Failed to send OTP");
    setOtpSent(true);
    setMasked(json.data.maskedMobile ?? null);
    setDevCode(json.data.devCode ?? null);
    setMsg(`OTP sent${json.data.maskedMobile ? " to " + json.data.maskedMobile : ""}.`);
  }

  async function verifyOtp() {
    setBusy(true);
    setMsg(null);
    const { ok, json } = await post("/api/auth/verify-otp", { accountNumber, otp });
    setBusy(false);
    if (!ok) return setMsg(json.error?.message ?? "Verification failed");
    localStorage.setItem("fg_token", json.data.token);
    localStorage.setItem("fg_account", json.data.account.accountNumber);
    router.push("/dashboard");
  }

  async function register() {
    setBusy(true);
    setMsg(null);
    const { ok, json } = await post("/api/auth/register", {
      fullName,
      mobileNumber: mobile,
    });
    setBusy(false);
    if (!ok) return setMsg(json.error?.message ?? "Registration failed");
    setMode("login");
    setAccountNumber(json.data.accountNumber);
    setMsg(
      `Account created: ${json.data.accountNumber}. Use it to log in — an OTP will be sent to your mobile.`
    );
  }

  return (
    <div className="max-w-md mx-auto">
      <div className="mb-6 flex rounded-lg bg-white p-1 shadow-sm">
        <button
          className={`flex-1 rounded-md py-2 text-sm font-medium ${mode === "login" ? "bg-sbi-blue text-white" : "text-slate-600"}`}
          onClick={() => setMode("login")}
        >
          Log in
        </button>
        <button
          className={`flex-1 rounded-md py-2 text-sm font-medium ${mode === "register" ? "bg-sbi-blue text-white" : "text-slate-600"}`}
          onClick={() => setMode("register")}
        >
          Open account
        </button>
      </div>

      <div className="rounded-xl bg-white p-6 shadow-sm">
        {mode === "login" ? (
          <div className="space-y-4">
            <h1 className="text-lg font-semibold">Log in with account number</h1>
            <label className="block text-sm">
              <span className="text-slate-600">Account number</span>
              <input
                className="mt-1 w-full rounded-md border border-slate-300 px-3 py-2"
                value={accountNumber}
                onChange={(e) => setAccountNumber(e.target.value)}
                placeholder="30000000001"
              />
            </label>

            {!otpSent ? (
              <button
                className="w-full rounded-md bg-sbi-blue py-2 text-white disabled:opacity-50"
                disabled={busy || !accountNumber}
                onClick={requestOtp}
              >
                {busy ? "Sending…" : "Send OTP"}
              </button>
            ) : (
              <div className="space-y-3">
                <label className="block text-sm">
                  <span className="text-slate-600">Enter OTP {masked ? `sent to ${masked}` : ""}</span>
                  <input
                    className="mt-1 w-full rounded-md border border-slate-300 px-3 py-2 tracking-widest"
                    value={otp}
                    onChange={(e) => setOtp(e.target.value)}
                    placeholder="______"
                  />
                </label>
                {devCode && (
                  <p className="rounded bg-amber-50 px-3 py-2 text-xs text-amber-700">
                    Dev mode: your OTP is <b>{devCode}</b> (mock provider)
                  </p>
                )}
                <button
                  className="w-full rounded-md bg-sbi-blue py-2 text-white disabled:opacity-50"
                  disabled={busy || !otp}
                  onClick={verifyOtp}
                >
                  {busy ? "Verifying…" : "Verify & log in"}
                </button>
                <button className="w-full text-sm text-slate-500" onClick={requestOtp} disabled={busy}>
                  Resend OTP
                </button>
              </div>
            )}
          </div>
        ) : (
          <div className="space-y-4">
            <h1 className="text-lg font-semibold">Open a new account</h1>
            <label className="block text-sm">
              <span className="text-slate-600">Full name</span>
              <input
                className="mt-1 w-full rounded-md border border-slate-300 px-3 py-2"
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
                placeholder="Ravi Kumar"
              />
            </label>
            <label className="block text-sm">
              <span className="text-slate-600">Mobile number (for OTP)</span>
              <input
                className="mt-1 w-full rounded-md border border-slate-300 px-3 py-2"
                value={mobile}
                onChange={(e) => setMobile(e.target.value)}
                placeholder="9000000001"
              />
            </label>
            <button
              className="w-full rounded-md bg-sbi-blue py-2 text-white disabled:opacity-50"
              disabled={busy || !fullName || !mobile}
              onClick={register}
            >
              {busy ? "Creating…" : "Create account"}
            </button>
          </div>
        )}

        {msg && <p className="mt-4 text-sm text-slate-600">{msg}</p>}
      </div>
    </div>
  );
}
