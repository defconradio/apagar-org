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

const MAX_BODY_BYTES = 32_768;
const MAX_LINE_ITEMS = 50;
const MAX_LINE_ITEMS_BYTES = 16_384;
const MAX_INVOICE_ID_LEN = 128;
const MAX_INVOICE_NUMBER_LEN = 64;
const MAX_COUNTRY_NAME_LEN = 100;
const MAX_DESCRIPTION_LEN = 300;
const MAX_AMOUNT_USD = 1e12;
const MIN_PERCENTAGE_CHANGE = -1_000;
const MAX_PERCENTAGE_CHANGE = 10_000;
const COUNTRY_CODE_RE = /^[A-Z]{2,3}$/;
const INVOICE_ID_RE = /^[A-Za-z0-9._-]+$/;

function corsHeadersFor(origin: string | null): Record<string, string> {
  const headers: Record<string, string> = {
    "Access-Control-Allow-Headers":
      "authorization, x-client-info, apikey, content-type, idempotency-key",
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Vary": "Origin",
    "Cache-Control": "no-store",
    "X-Content-Type-Options": "nosniff",
  };
  if (origin && ALLOWED_ORIGINS.has(origin)) {
    headers["Access-Control-Allow-Origin"] = origin;
  }
  return headers;
}

function jsonResponse(body: unknown, status: number, origin: string | null): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeadersFor(origin), "Content-Type": "application/json" },
  });
}

interface NormalizedLineItem {
  description_es: string;
  percentage_change: number;
  amount_usd: number;
}

interface CreateInvoicePayload {
  invoice_id?: unknown;
  invoice_number?: unknown;
  country_code?: unknown;
  country_name_es?: unknown;
  base_per_capita_usd?: unknown;
  line_items?: unknown;
  total_payable_usd?: unknown;
  monthly_installment_40_years_usd?: unknown;
}

interface NormalizedInvoice {
  invoice_id: string;
  invoice_number: string;
  country_code: string;
  country_name_es: string;
  base_per_capita_usd: number;
  line_items: NormalizedLineItem[];
  total_payable_usd: number;
  monthly_installment_40_years_usd: number;
}

function isUniqueViolation(error: { code?: string; message?: string } | null): boolean {
  if (!error) return false;
  return (
    error.code === "23505" ||
    /duplicate key|already exists/i.test(error.message ?? "")
  );
}

function isFiniteNonNegativeAmount(value: unknown): value is number {
  return (
    typeof value === "number" &&
    Number.isFinite(value) &&
    value >= 0 &&
    value <= MAX_AMOUNT_USD
  );
}

function normalizeLineItems(
  raw: unknown,
): { items?: NormalizedLineItem[]; error?: string } {
  if (!Array.isArray(raw)) {
    return { error: "invoice.line_items must be an array" };
  }
  if (raw.length > MAX_LINE_ITEMS) {
    return { error: `invoice.line_items cannot exceed ${MAX_LINE_ITEMS} items` };
  }

  const items: NormalizedLineItem[] = [];
  for (let i = 0; i < raw.length; i++) {
    const entry = raw[i];
    if (!entry || typeof entry !== "object" || Array.isArray(entry)) {
      return { error: `invoice.line_items[${i}] must be an object` };
    }
    const record = entry as Record<string, unknown>;
    if (
      typeof record.description_es !== "string" ||
      record.description_es.length > MAX_DESCRIPTION_LEN
    ) {
      return {
        error: `invoice.line_items[${i}].description_es must be a string up to ${MAX_DESCRIPTION_LEN} chars`,
      };
    }
    if (
      typeof record.percentage_change !== "number" ||
      !Number.isInteger(record.percentage_change) ||
      record.percentage_change < MIN_PERCENTAGE_CHANGE ||
      record.percentage_change > MAX_PERCENTAGE_CHANGE
    ) {
      return { error: `invoice.line_items[${i}].percentage_change is out of range` };
    }
    if (
      typeof record.amount_usd !== "number" ||
      !Number.isFinite(record.amount_usd) ||
      Math.abs(record.amount_usd) > MAX_AMOUNT_USD
    ) {
      return { error: `invoice.line_items[${i}].amount_usd must be a finite number` };
    }
    items.push({
      description_es: record.description_es,
      percentage_change: record.percentage_change,
      amount_usd: record.amount_usd,
    });
  }

  const encodedBytes = new TextEncoder().encode(JSON.stringify(items)).byteLength;
  if (encodedBytes > MAX_LINE_ITEMS_BYTES) {
    return { error: "invoice.line_items payload exceeds maximum size" };
  }

  return { items };
}

function validateAndNormalizeInvoice(
  raw: unknown,
): { invoice?: NormalizedInvoice; error?: string } {
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) {
    return { error: "invoice object is required" };
  }
  const input = raw as CreateInvoicePayload;

  const invoiceId = typeof input.invoice_id === "string" ? input.invoice_id.trim() : "";
  if (!invoiceId || invoiceId.length > MAX_INVOICE_ID_LEN || !INVOICE_ID_RE.test(invoiceId)) {
    return { error: "invoice.invoice_id is invalid" };
  }

  const invoiceNumber =
    typeof input.invoice_number === "string" ? input.invoice_number.trim() : "";
  if (!invoiceNumber || invoiceNumber.length > MAX_INVOICE_NUMBER_LEN) {
    return { error: "invoice.invoice_number is invalid" };
  }

  const countryCode =
    typeof input.country_code === "string" ? input.country_code.trim().toUpperCase() : "";
  if (!COUNTRY_CODE_RE.test(countryCode)) {
    return { error: "invoice.country_code must be a 2-3 letter ISO code" };
  }

  if (input.country_name_es !== undefined && typeof input.country_name_es !== "string") {
    return { error: "invoice.country_name_es must be a string" };
  }
  const countryNameEs = (input.country_name_es ?? "").trim();
  if (countryNameEs.length > MAX_COUNTRY_NAME_LEN) {
    return { error: "invoice.country_name_es exceeds maximum length" };
  }

  const basePerCapita = input.base_per_capita_usd ?? 0;
  if (!isFiniteNonNegativeAmount(basePerCapita)) {
    return { error: "invoice.base_per_capita_usd must be a finite non-negative number" };
  }

  if (!isFiniteNonNegativeAmount(input.total_payable_usd)) {
    return { error: "invoice.total_payable_usd must be a finite non-negative number" };
  }

  if (!isFiniteNonNegativeAmount(input.monthly_installment_40_years_usd)) {
    return {
      error: "invoice.monthly_installment_40_years_usd must be a finite non-negative number",
    };
  }

  const normalizedItems = normalizeLineItems(input.line_items);
  if (normalizedItems.error || !normalizedItems.items) {
    return { error: normalizedItems.error ?? "invoice.line_items is invalid" };
  }

  return {
    invoice: {
      invoice_id: invoiceId,
      invoice_number: invoiceNumber,
      country_code: countryCode,
      country_name_es: countryNameEs,
      base_per_capita_usd: basePerCapita,
      line_items: normalizedItems.items,
      total_payable_usd: input.total_payable_usd,
      monthly_installment_40_years_usd: input.monthly_installment_40_years_usd,
    },
  };
}

async function readBoundedJson(
  req: Request,
): Promise<{ data?: Record<string, unknown>; status?: number; error?: string }> {
  const declaredLength = Number(req.headers.get("content-length"));
  if (Number.isFinite(declaredLength) && declaredLength > MAX_BODY_BYTES) {
    return { status: 413, error: "Request body too large" };
  }

  const buffer = new Uint8Array(await req.arrayBuffer());
  if (buffer.byteLength > MAX_BODY_BYTES) {
    return { status: 413, error: "Request body too large" };
  }

  try {
    const parsed = JSON.parse(new TextDecoder().decode(buffer));
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      return { status: 400, error: "JSON body must be an object" };
    }
    return { data: parsed as Record<string, unknown> };
  } catch {
    return { status: 400, error: "Invalid JSON body" };
  }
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
  const match = /^Bearer\s+(.+)$/i.exec(authHeader);
  const token = match ? match[1].trim() : "";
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

  const parsedBody = await readBoundedJson(req);
  if (parsedBody.error || !parsedBody.data) {
    return jsonResponse({ error: parsedBody.error ?? "Invalid request" }, parsedBody.status ?? 400, origin);
  }
  const action = parsedBody.data.action;

  if (action === "latest_invoice") {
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
      console.error("latest_invoice query failed", error.code);
      return jsonResponse({ error: "Could not retrieve invoice" }, 500, origin);
    }
    return jsonResponse({ invoice: data ?? null }, 200, origin);
  }

  if (action === "save_invoice" || action === undefined) {
    const validated = validateAndNormalizeInvoice(parsedBody.data.invoice);
    if (validated.error || !validated.invoice) {
      return jsonResponse({ error: validated.error ?? "Invalid invoice payload" }, 400, origin);
    }
    const invoice = validated.invoice;

    const { data: existingById, error: idLookupError } = await admin
      .from("invoices")
      .select("user_id")
      .eq("invoice_id", invoice.invoice_id)
      .maybeSingle();

    if (idLookupError) {
      console.error("save_invoice id lookup failed", idLookupError.code);
      return jsonResponse({ error: "Could not save invoice" }, 500, origin);
    }
    if (existingById) {
      if (existingById.user_id !== userId) {
        return jsonResponse({ error: "Invoice identifier conflict" }, 409, origin);
      }
      return jsonResponse({ saved: false, duplicate: true }, 200, origin);
    }

    const { data: existingByNumber, error: numberLookupError } = await admin
      .from("invoices")
      .select("user_id")
      .eq("invoice_number", invoice.invoice_number)
      .maybeSingle();

    if (numberLookupError) {
      console.error("save_invoice number lookup failed", numberLookupError.code);
      return jsonResponse({ error: "Could not save invoice" }, 500, origin);
    }
    if (existingByNumber) {
      if (existingByNumber.user_id !== userId) {
        return jsonResponse({ error: "Invoice number conflict" }, 409, origin);
      }
      return jsonResponse({ saved: false, duplicate: true }, 200, origin);
    }

    const { error: insertError } = await admin.from("invoices").insert({
      user_id: userId,
      ...invoice,
    });

    if (insertError) {
      if (isUniqueViolation(insertError)) {
        const { data: owned } = await admin
          .from("invoices")
          .select("invoice_id")
          .eq("user_id", userId)
          .eq("invoice_id", invoice.invoice_id)
          .maybeSingle();
        if (owned) {
          return jsonResponse({ saved: false, duplicate: true }, 200, origin);
        }
        return jsonResponse({ error: "Invoice conflict" }, 409, origin);
      }
      console.error("save_invoice insert failed", insertError.code);
      return jsonResponse({ error: "Could not save invoice" }, 500, origin);
    }

    return jsonResponse({ saved: true, duplicate: false }, 200, origin);
  }

  return jsonResponse({ error: "Unknown action" }, 400, origin);
});
