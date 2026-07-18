import { createClient } from "@supabase/supabase-js";
import { readFileSync } from "fs";
const env = {};
for (const line of readFileSync("./.env","utf8").split("\n")) {
  const m = line.match(/^([A-Z0-9_]+)\s*=\s*"?([^"]*)"?\s*$/);
  if (m) env[m[1]] = m[2];
}
const sb = createClient(env.SUPABASE_URL, env.SUPABASE_SERVICE_ROLE_KEY, { auth:{persistSession:false}});
const acctNo = "30000000001";
const { data: acc, error: aErr } = await sb.from("accounts").select("*").eq("account_number",acctNo).maybeSingle();
console.log("ACCOUNT:", aErr ? "ERR "+aErr.message : JSON.stringify({id:acc?.id, balance:acc?.balance, status:acc?.status, locked:acc?.locked_services, lock_mode:acc?.lock_mode}));
if (acc) {
  const { data: txns, error: tErr, count } = await sb.from("transactions").select("*", {count:"exact"}).eq("account_id",acc.id).order("created_at",{ascending:false}).limit(5);
  console.log("TXN count:", tErr ? "ERR "+tErr.message : count);
  console.log("recent:", JSON.stringify((txns||[]).map(t=>({type:t.type,amt:t.amount,bal_after:t.balance_after,ch:t.channel,at:t.created_at}))));
  // live write test
  const nb = Number(acc.balance)+1;
  const { error:uErr } = await sb.from("accounts").update({balance:nb}).eq("id",acc.id);
  console.log("WRITE test balance +1:", uErr ? "ERR "+uErr.message : "OK");
  const { data: re } = await sb.from("accounts").select("balance").eq("id",acc.id).single();
  console.log("balance after write:", re?.balance);
}
