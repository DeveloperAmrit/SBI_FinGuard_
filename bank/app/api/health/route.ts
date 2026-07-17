import { ok } from "@/lib/http";

export const dynamic = "force-dynamic";

export async function GET() {
  return ok({ service: "finguard-bank", status: "ok", time: new Date().toISOString() });
}
