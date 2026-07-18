"use client";

import { useState } from "react";

interface AdminAccount {
  accountNumber: string;
  accountType: string;
  balance: number;
  status: string;
  lockedServices: string[];
}
interface AdminTxn {
  id: string;
  account_number: string | null;
  type: string;
  channel: string;
  amount: number;
  balance_after: number;
  description: string | null;
  counterparty: string | null;
  created_at: string;
}

const SERVICES = ["ALL", "UPI", "NETBANKING", "IMPS", "CARD", "ATM"];

export default function AdminPage() {
  const [key, setKey] = useState("");
  const [accounts, setAccounts] = useState<AdminAccount[]>([]);
  const [txns, setTxns] = useState<AdminTxn[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [msg, setMsg] = useState<string | null>(null);
  const [pick, setPick] = useState<Record<string, string>>({});

  async function load() {
    setMsg(null);
    const h = { "x-admin-key": key };
    const res = await fetch("/api/admin/accounts", { headers: h, cache: "no-store" });
    const json = await res.json();
    if (!res.ok) return setMsg(json.error?.message ?? "Failed");
    setAccounts(json.data.accounts);

    const tx = await fetch("/api/admin/transactions", { headers: h, cache: "no-store" });
    const txj = await tx.json();
    if (tx.ok) setTxns(txj.data.transactions);

    setLoaded(true);
  }

  async function lock(accountNumber: string, action: "LOCK" | "UNLOCK") {
    setMsg(null);
    const service = pick[accountNumber] ?? "ALL";
    const res = await fetch("/api/admin/lock", {
      method: "POST",
      headers: { "Content-Type": "application/json", "x-admin-key": key },
      body: JSON.stringify({
        accountNumber,
        action,
        services: action === "LOCK" ? [service] : [],
        reason: "Admin console (DAL simulation)",
      }),
    });
    const json = await res.json();
    if (!res.ok) return setMsg(json.error?.message ?? "Failed");
    setMsg(`${action} applied to ${accountNumber}.`);
    load();
  }

  return (
    <div className="space-y-6">
      <h1 className="text-xl font-semibold">Admin console</h1>
      <p className="text-sm text-slate-500">
        Simulate the FinGuard DAL: freeze or release bank services on any account.
      </p>

      <div className="flex gap-3">
        <input
          className="flex-1 rounded-md border border-slate-300 px-3 py-2"
          placeholder="Admin API key"
          value={key}
          type="password"
          onChange={(e) => setKey(e.target.value)}
        />
        <button onClick={load} disabled={!key} className="rounded-md bg-sbi-blue px-4 py-2 text-white disabled:opacity-40">
          Load accounts
        </button>
      </div>

      {msg && <p className="text-sm text-slate-600">{msg}</p>}

      {loaded && (
        <div className="overflow-hidden rounded-xl bg-white shadow-sm">
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-left text-slate-500">
              <tr>
                <th className="px-4 py-2">Account</th>
                <th className="px-4 py-2">Balance</th>
                <th className="px-4 py-2">Status</th>
                <th className="px-4 py-2">Locked</th>
                <th className="px-4 py-2">DAL action</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {accounts.map((a) => (
                <tr key={a.accountNumber}>
                  <td className="px-4 py-3 font-medium">{a.accountNumber}</td>
                  <td className="px-4 py-3">₹{Number(a.balance).toLocaleString("en-IN")}</td>
                  <td className="px-4 py-3">
                    <span
                      className={`rounded px-2 py-0.5 text-xs ${a.status === "FROZEN" ? "bg-red-100 text-red-700" : "bg-emerald-100 text-emerald-700"}`}
                    >
                      {a.status}
                    </span>
                  </td>
                  <td className="px-4 py-3 text-xs text-slate-500">
                    {a.lockedServices.length ? a.lockedServices.join(", ") : "—"}
                  </td>
                  <td className="px-4 py-3">
                    <div className="flex items-center gap-2">
                      <select
                        className="rounded border border-slate-300 px-2 py-1 text-xs"
                        value={pick[a.accountNumber] ?? "ALL"}
                        onChange={(e) => setPick({ ...pick, [a.accountNumber]: e.target.value })}
                      >
                        {SERVICES.map((s) => (
                          <option key={s}>{s}</option>
                        ))}
                      </select>
                      <button onClick={() => lock(a.accountNumber, "LOCK")} className="rounded bg-red-600 px-2 py-1 text-xs text-white">
                        Lock
                      </button>
                      <button onClick={() => lock(a.accountNumber, "UNLOCK")} className="rounded bg-slate-600 px-2 py-1 text-xs text-white">
                        Unlock
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {loaded && (
        <div className="space-y-3">
          <h2 className="text-lg font-semibold">All transactions</h2>
          {txns.length === 0 ? (
            <p className="text-sm text-slate-400">No transactions yet.</p>
          ) : (
            <div className="overflow-hidden rounded-xl bg-white shadow-sm">
              <table className="w-full text-sm">
                <thead className="bg-slate-50 text-left text-slate-500">
                  <tr>
                    <th className="px-4 py-2">Time</th>
                    <th className="px-4 py-2">Account</th>
                    <th className="px-4 py-2">Type</th>
                    <th className="px-4 py-2">Channel</th>
                    <th className="px-4 py-2">Description</th>
                    <th className="px-4 py-2 text-right">Amount</th>
                    <th className="px-4 py-2 text-right">Balance after</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {txns.map((t) => (
                    <tr key={t.id}>
                      <td className="px-4 py-2 text-xs text-slate-400">
                        {new Date(t.created_at).toLocaleString("en-IN")}
                      </td>
                      <td className="px-4 py-2 font-medium">{t.account_number ?? "—"}</td>
                      <td className="px-4 py-2">
                        <span
                          className={`rounded px-2 py-0.5 text-xs ${t.type === "CREDIT" ? "bg-emerald-100 text-emerald-700" : "bg-slate-100 text-slate-700"}`}
                        >
                          {t.type}
                        </span>
                      </td>
                      <td className="px-4 py-2 text-xs text-slate-500">{t.channel}</td>
                      <td className="px-4 py-2 text-xs text-slate-500">
                        {t.description ?? "—"}
                        {t.counterparty ? ` · ${t.counterparty}` : ""}
                      </td>
                      <td
                        className={`px-4 py-2 text-right ${t.type === "CREDIT" ? "text-emerald-600" : "text-slate-700"}`}
                      >
                        {t.type === "CREDIT" ? "+" : "−"}₹{Number(t.amount).toLocaleString("en-IN")}
                      </td>
                      <td className="px-4 py-2 text-right text-slate-500">
                        ₹{Number(t.balance_after).toLocaleString("en-IN")}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}
    </div>
  );
}
