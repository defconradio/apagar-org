// Server-authoritative invoice Edge Function for apagar.org.
//
// The browser never holds the service-role key: it sends the user's Supabase JWT, which is
// verified here via admin.auth.getUser(token) before any privileged database access.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

const ALLOWED_ORIGINS = new Set([
  "https://apagar.org",
  "https://www.apagar.org",
  "http://localhost:8080",
  "http://127.0.0.1:8080",
]);

function corsHeadersFor(origin: string | null): Record<string, string> {
  const allowedOrigin = origin && ALLOWED_ORIGINS.has(origin) ? origin : "https://apagar.org";
  return {
    "Access-Control-Allow-Origin": allowedOrigin,
    "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, idempotency-key",
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Vary": "Origin",
  };
}

function jsonResponse(body: unknown, status: number, origin: string | null): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeadersFor(origin), "Content-Type": "application/json" },
  });
}

interface CreateInvoicePayload {
  invoice_id?: string;
  invoice_number?: string;
  country_code?: string;
  country_name_es?: string;
  base_per_capita_usd?: number;
  line_items?: unknown;
  total_payable_usd?: number;
  monthly_installment_40_years_usd?: number;
}

function isUniqueViolation(error: { code?: string; message?: string } | null): boolean {
  if (!error) return false;
  return (
    error.code === "23505" ||
    /duplicate key|already exists/i.test(error.message ?? "")
  );
}

function validateInvoice(raw: CreateInvoicePayload | undefined): string | null {
  if (!raw || typeof raw !== "object") return "invoice object is required";
  if (!raw.invoice_id?.trim()) return "invoice.invoice_id is required";
  if (!raw.invoice_number?.trim()) return "invoice.invoice_number is required";
  if (!raw.country_code?.trim()) return "invoice.country_code is required";
  if (!Array.isArray(raw.line_items)) return "invoice.line_items must be an array";
  if (typeof raw.total_payable_usd !== "number") return "invoice.total_payable_usd must be a number";
  if (typeof raw.monthly_installment_40_years_usd !== "number") {
    return "invoice.monthly_installment_40_years_usd must be a number";
  }
  return null;
}

Deno.serve(async (req: Request) => {
  const origin = req.headers.get("origin");
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeadersFor(origin) });
  }
  if (req.method !== "POST") {
    return jsonResponse({ error: "Method not allowed" }, 405, origin);
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !serviceRoleKey) {
    return jsonResponse({ error: "Server configuration incomplete" }, 500, origin);
  }

  const authHeader = req.headers.get("authorization") ?? "";
  const token = authHeader.replace(/^Bearer\s+/i, "").trim();
  if (!token) {
    return jsonResponse({ error: "Missing bearer token" }, 401, origin);
  }

  const admin = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data: userData, error: userError } = await admin.auth.getUser(token);
  if (userError || !userData?.user) {
    return jsonResponse({ error: "Invalid or expired session" }, 401, origin);
  }
  const userId = userData.user.id;

  let payload: { action?: string; invoice?: CreateInvoicePayload };
  try {
    payload = await req.json();
  } catch {
    return jsonResponse({ error: "Invalid JSON body" }, 400, origin);
  }

  if (payload.action === "latest_invoice") {
    const { data, error } = await admin
      .from("invoices")
      .select(
        "invoice_id, invoice_number, country_code, country_name_es, base_per_capita_usd, line_items, total_payable_usd, monthly_installment_40_years_usd, created_at",
      )
      .eq("user_id", userId)
      .order("created_at", { ascending: false })
      .limit(1)
      .maybeSingle();

    if (error) {
      return jsonResponse({ error: error.message }, 500, origin);
    }
    return jsonResponse({ invoice: data ?? null }, 200, origin);
  }

  if (payload.action === "save_invoice" || payload.action === undefined) {
    const invalid = validateInvoice(payload.invoice);
    if (invalid) {
      return jsonResponse({ error: invalid }, 400, origin);
    }
    const invoice = payload.invoice!;
    const invoiceId = invoice.invoice_id!.trim();

    // Idempotent: the same invoice_id is never inserted twice for this user.
    const { data: existing, error: lookupError } = await admin
      .from("invoices")
      .select("invoice_id")
      .eq("user_id", userId)
      .eq("invoice_id", invoiceId)
      .maybeSingle();

    if (lookupError) {
      return jsonResponse({ error: lookupError.message }, 500, origin);
    }
    if (existing) {
      return jsonResponse({ saved: false, duplicate: true }, 200, origin);
    }

    const { error: insertError } = await admin.from("invoices").insert({
      user_id: userId,
      invoice_id: invoiceId,
      invoice_number: invoice.invoice_number!.trim(),
      country_code: invoice.country_code!.trim(),
      country_name_es: invoice.country_name_es ?? "",
      base_per_capita_usd: invoice.base_per_capita_usd ?? 0,
      line_items: invoice.line_items,
      total_payable_usd: invoice.total_payable_usd,
      monthly_installment_40_years_usd: invoice.monthly_installment_40_years_usd,
    });

    if (insertError) {
      if (isUniqueViolation(insertError)) {
        return jsonResponse({ saved: false, duplicate: true }, 200, origin);
      }
      return jsonResponse({ error: insertError.message }, 500, origin);
    }

    return jsonResponse({ saved: true, duplicate: false }, 200, origin);
  }

  return jsonResponse({ error: "Unknown action" }, 400, origin);
});
