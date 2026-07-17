// Shared domain types for the FinGuard bank service.

export type AccountStatus = "ACTIVE" | "FROZEN" | "CLOSED";
export type TxnType = "CREDIT" | "DEBIT";
export type TxnChannel =
  | "UPI"
  | "NETBANKING"
  | "CARD"
  | "IMPS"
  | "ATM"
  | "INTERNAL";

// Services the DAL can lock. 'ALL' freezes every debit channel.
export type LockableService = TxnChannel | "ALL";
export type DalSource = "ASE" | "POE" | "CHATBOT" | "ADMIN" | "USER";

// How a lock is presented to a debit attempt:
//  - NONE    : not locked
//  - HARD    : visible "Protection Mode" — debit returns an explicit FinGuard block
//  - STEALTH : fake outage — debit returns a generic network error (digital-arrest
//              protection; a coercing scammer never sees that FinGuard intervened)
export type LockMode = "NONE" | "HARD" | "STEALTH";

export interface User {
  id: string;
  full_name: string;
  mobile_number: string;
  email: string | null;
  created_at: string;
}

export interface Account {
  id: string;
  account_number: string;
  user_id: string;
  ifsc: string;
  account_type: string;
  balance: number;
  status: AccountStatus;
  locked_services: string[];
  lock_mode: LockMode;
  lock_expires_at: string | null;
  created_at: string;
  updated_at: string;
}

export interface Transaction {
  id: string;
  account_id: string;
  type: TxnType;
  channel: TxnChannel;
  amount: number;
  balance_after: number;
  description: string | null;
  counterparty: string | null;
  created_at: string;
}

export interface DalEvent {
  id: string;
  account_id: string | null;
  account_number: string;
  action: "LOCK" | "UNLOCK";
  source: DalSource;
  services: string[];
  signal_type: string | null;
  reason: string | null;
  created_at: string;
}

// Session payload encoded into the JWT the app receives after OTP login.
export interface SessionClaims {
  sub: string; // user id
  accountNumber: string;
  accountId: string;
}
