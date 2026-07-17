// Misc helpers.

// Generate an 11-digit account number (SBI-style length). Not cryptographically
// meaningful — uniqueness is enforced by the DB unique constraint; callers
// should retry on the rare collision.
export function generateAccountNumber(): string {
  const first = 3; // keep a stable leading digit for demo readability
  let n = String(first);
  for (let i = 0; i < 10; i++) n += Math.floor(Math.random() * 10).toString();
  return n;
}

// Normalise an Indian mobile number to +91XXXXXXXXXX where possible.
export function normalizeMobile(raw: string): string {
  const digits = raw.replace(/\D/g, "");
  if (digits.length === 10) return `+91${digits}`;
  if (digits.length === 12 && digits.startsWith("91")) return `+${digits}`;
  if (raw.startsWith("+")) return raw;
  return `+${digits}`;
}

export function isValidMobile(raw: string): boolean {
  const digits = raw.replace(/\D/g, "");
  return digits.length >= 10 && digits.length <= 13;
}
