"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";

interface Account {
  accountNumber: string;
  ifsc: string;
  accountType: string;
  balance: number;
  status: string;
  lockedServices: string[];
}
interface Txn {
  id: string;
  type: string;
  channel: string;
  amount: number;
  balance_after: number;
  description: string | null;
  counterparty: string | null;
  created_at: string;
}

export default function DashboardPage() {
  const router = useRouter();
  const [token, setToken] = useState<string | null>(null);
  const [acct, setAcct] = useState<Account | null>(null);
  const [txns, setTxns] = useState<Txn[]>([]);
  const [msg, setMsg] = useState<string | null>(null);
  const [msgErr, setMsgErr] = useState(false);

  const [amount, setAmount] = useState("");
  const [channel, setChannel] = useState("UPI");
  const [toAcct, setToAcct] = useState("");

  const load = useCallback(async (t: string, accountNumber: string) => {
    const h = { Authorization: `Bearer ${t}` };
    // `cache: "no-store"` is essential: without it the browser serves a cached
    // copy of these GETs, so the balance/transactions never refresh after a
    // credit/debit even though the server returns fresh data.
    const a = await fetch(`/api/accounts/${accountNumber}`, { headers: h, cache: "no-store" });
    const aj = await a.json();
    if (!a.ok) {
      setMsg(aj.error?.message ?? "Session expired");
      return;
    }
    setAcct(aj.data);
    const x = await fetch(`/api/accounts/${accountNumber}/transactions`, {
      headers: h,
      cache: "no-store",
    });
    const xj = await x.json();
    if (x.ok) setTxns(xj.data.transactions);
  }, []);

  useEffect(() => {
    const t = localStorage.getItem("fg_token");
    const a = localStorage.getItem("fg_account");
    if (!t || !a) {
      router.push("/");
      return;
    }
    setToken(t);
    load(t, a);
  }, [router, load]);

  async function act(kind: "credit" | "debit" | "transfer") {
    if (!token || !acct) return;
    setMsg(null);
    setMsgErr(false);
    const amt = Number(amount);
    if (!amt || amt <= 0) {
      setMsgErr(true);
      return setMsg("Enter a valid amount");
    }
    const h = { "Content-Type": "application/json", Authorization: `Bearer ${token}` };
    let res: Response;
    try {
      if (kind === "transfer") {
        res = await fetch(`/api/transactions/transfer`, {
          method: "POST",
          headers: h,
          body: JSON.stringify({ from: acct.accountNumber, to: toAcct, amount: amt, channel }),
        });
      } else {
        res = await fetch(`/api/accounts/${acct.accountNumber}/${kind}`, {
          method: "POST",
          headers: h,
          body: JSON.stringify({ amount: amt, channel, description: `${kind} via ${channel}` }),
        });
      }
    } catch (e) {
      // Couldn't even reach the bank server (wrong URL, server down, network).
      console.error("[bank dashboard] request failed:", e);
      setMsgErr(true);
      setMsg("Cannot reach the bank server. Is it running and reachable on this network?");
      return;
    }
    const json = await res.json().catch(() => ({} as Record<string, never>));
    if (!res.ok) {
      console.error("[bank dashboard] action failed:", res.status, json?.error);
      setMsgErr(true);
      setMsg(
        json.error?.code === "SERVICE_LOCKED"
          ? `Blocked: ${channel} is locked by FinGuard DAL.`
          : json.error?.message ?? `Failed (HTTP ${res.status}).`
      );
    } else {
      setMsgErr(false);
      setMsg(`${kind} successful.`);
      setAmount("");
    }
    load(token, acct.accountNumber);
  }

  function logout() {
    localStorage.removeItem("fg_token");
    localStorage.removeItem("fg_account");
    router.push("/");
  }

  if (!acct) {
    return <p className="text-slate-500">{msg ?? "Loading…"}</p>;
  }

  const frozen = acct.status === "FROZEN" || acct.lockedServices.length > 0;

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold">Account {acct.accountNumber}</h1>
        <button onClick={logout} className="text-sm text-slate-500 hover:underline">
          Log out
        </button>
      </div>

      <div className="rounded-xl bg-white p-6 shadow-sm">
        <p className="text-sm text-slate-500">Available balance</p>
        <p className="text-3xl font-bold">₹{Number(acct.balance).toLocaleString("en-IN")}</p>
        <p className="mt-1 text-xs text-slate-400">
          {acct.accountType} · {acct.ifsc}
        </p>
        {frozen && (
          <div className="mt-4 rounded-lg bg-red-50 px-4 py-3 text-sm text-red-700">
            🔒 FinGuard DAL has locked{" "}
            {acct.status === "FROZEN" || acct.lockedServices.includes("ALL")
              ? "all outgoing services"
              : acct.lockedServices.join(", ")}{" "}
            on this account after a fraud signal. Outgoing transfers are blocked.
          </div>
        )}
      </div>

      <div className="rounded-xl bg-white p-6 shadow-sm space-y-3">
        <h2 className="font-semibold">Move money</h2>
        <div className="grid grid-cols-2 gap-3">
          <input
            className="rounded-md border border-slate-300 px-3 py-2"
            placeholder="Amount"
            value={amount}
            onChange={(e) => setAmount(e.target.value)}
          />
          <select
            className="rounded-md border border-slate-300 px-3 py-2"
            value={channel}
            onChange={(e) => setChannel(e.target.value)}
          >
            {["UPI", "NETBANKING", "IMPS", "CARD", "ATM"].map((c) => (
              <option key={c}>{c}</option>
            ))}
          </select>
        </div>
        <input
          className="w-full rounded-md border border-slate-300 px-3 py-2"
          placeholder="Transfer to account number (optional)"
          value={toAcct}
          onChange={(e) => setToAcct(e.target.value)}
        />
        <div className="flex gap-3">
          <button onClick={() => act("credit")} className="flex-1 rounded-md bg-emerald-600 py-2 text-white">
            Credit
          </button>
          <button onClick={() => act("debit")} className="flex-1 rounded-md bg-slate-700 py-2 text-white">
            Debit
          </button>
          <button
            onClick={() => act("transfer")}
            disabled={!toAcct}
            className="flex-1 rounded-md bg-sbi-blue py-2 text-white disabled:opacity-40"
          >
            Transfer
          </button>
        </div>
        {msg && (
          <p className={`text-sm ${msgErr ? "text-red-600 font-medium" : "text-slate-600"}`}>
            {msg}
          </p>
        )}
      </div>

      <div className="rounded-xl bg-white p-6 shadow-sm">
        <h2 className="mb-3 font-semibold">Recent transactions</h2>
        {txns.length === 0 ? (
          <p className="text-sm text-slate-400">No transactions yet.</p>
        ) : (
          <ul className="divide-y divide-slate-100">
            {txns.map((t) => (
              <li key={t.id} className="flex items-center justify-between py-2 text-sm">
                <div>
                  <p className="font-medium">{t.description ?? t.type}</p>
                  <p className="text-xs text-slate-400">
                    {t.channel} · {new Date(t.created_at).toLocaleString("en-IN")}
                  </p>
                </div>
                <span className={t.type === "CREDIT" ? "text-emerald-600" : "text-slate-700"}>
                  {t.type === "CREDIT" ? "+" : "−"}₹{Number(t.amount).toLocaleString("en-IN")}
                </span>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}
