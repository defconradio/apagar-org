// Server-authoritative invoice Edge Function for apagar.org.
//
// The browser never holds the service-role key: it sends the user's Supabase JWT, which is
// verified here via admin.auth.getUser(token) before any privileged database access.

import { createClient, type SupabaseClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

/**
 * The service-role client used by this function. The generics are widened to `any` because the
 * helpers only need `from().update().eq()`, and the default generic parameters of the client
 * factory do not describe the instance the function actually creates.
 */
type SupabaseAdminClient = SupabaseClient<any, any, any>;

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

// Email identity. `apagar.org` is a verified sending domain on Resend, so the same address is
// used for the From header, the Supabase SMTP admin address, and the reply-to target.
const DEFAULT_FROM_EMAIL = "Apagar <no-reply@apagar.org>";
const DEFAULT_REPLY_TO = "soporte@apagar.org";
const EMAIL_SUBJECT_PREFIX = "Tu factura";

function escapeHtml(raw: string): string {
  return raw
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#39;");
}

function formatUsd(amount: number): string {
  return `$${amount.toLocaleString("en-US", {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;
}

/**
 * Builds the invoice email body. The invoice carries the user's debt figures, so the HTML is
 * assembled from escaped values only -- no raw interpolation of user-controlled text.
 */
function buildInvoiceEmailHtml(invoice: NormalizedInvoice, fullName: string | null): string {
  const rows = invoice.line_items
    .map((item) => {
      const sign = item.percentage_change >= 0 ? "+" : "";
      return `<tr>
        <td style="padding:8px 0;border-bottom:1px solid #e5e7eb;">${escapeHtml(item.description_es)}</td>
        <td style="padding:8px 0;border-bottom:1px solid #e5e7eb;text-align:right;">${sign}${item.percentage_change}%</td>
        <td style="padding:8px 0;border-bottom:1px solid #e5e7eb;text-align:right;">${escapeHtml(
          formatUsd(item.amount_usd),
        )}</td>
      </tr>`;
    })
    .join("");

  const greeting = fullName ? `Hola ${escapeHtml(fullName)},` : "Hola,";

  return `
    <div style="font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;background:#f3f4f6;padding:24px;">
      <div style="max-width:560px;margin:0 auto;background:#ffffff;color:#111827;border-radius:12px;padding:28px;">
        <h1 style="margin:0 0 4px 0;font-size:20px;">${escapeHtml(EMAIL_SUBJECT_PREFIX)} ${escapeHtml(
          invoice.invoice_number,
        )}</h1>
        <p style="margin:0 0 20px 0;color:#6b7280;font-size:14px;">${greeting}</p>

        <table style="width:100%;border-collapse:collapse;font-size:14px;">
          <thead>
            <tr>
              <th style="padding:8px 0;text-align:left;border-bottom:2px solid #111827;">Concepto</th>
              <th style="padding:8px 0;text-align:right;border-bottom:2px solid #111827;">Ajuste</th>
              <th style="padding:8px 0;text-align:right;border-bottom:2px solid #111827;">Monto</th>
            </tr>
          </thead>
          <tbody>${rows}</tbody>
        </table>

        <table style="width:100%;margin-top:20px;font-size:14px;">
          <tr>
            <td style="padding:4px 0;color:#6b7280;">Base per c&aacute;pita</td>
            <td style="padding:4px 0;text-align:right;">${escapeHtml(formatUsd(invoice.base_per_capita_usd))}</td>
          </tr>
          <tr>
            <td style="padding:4px 0;color:#6b7280;">Pa&iacute;s ${escapeHtml(invoice.country_name_es)}</td>
            <td style="padding:4px 0;text-align:right;">${escapeHtml(formatUsd(invoice.total_payable_usd))}</td>
          </tr>
          <tr>
            <td style="padding:12px 0 0 0;font-weight:700;border-top:2px solid #111827;">Total a pagar</td>
            <td style="padding:12px 0 0 0;text-align:right;font-weight:700;border-top:2px solid #111827;">${escapeHtml(
              formatUsd(invoice.total_payable_usd),
            )}</td>
          </tr>
          <tr>
            <td style="padding:4px 0;color:#6b7280;">Cuota mensual (40 a&ntilde;os)</td>
            <td style="padding:4px 0;text-align:right;">${escapeHtml(
              formatUsd(invoice.monthly_installment_40_years_usd),
            )}</td>
          </tr>
        </table>

        <p style="margin:24px 0 0 0;font-size:12px;color:#6b7280;">
          N&uacute;mero de factura ${escapeHtml(invoice.invoice_number)} &middot; Documento de referencia ${escapeHtml(
            invoice.invoice_id,
          )}.
          Si tienes alguna duda, responde a este correo y te ayudamos.
        </p>
      </div>
    </div>
  `.trim();
}

/**
 * Sends the invoice email through Resend. Best-effort by design: a mail failure must never
 * fail the invoice that was already persisted, so this never throws.
 */
async function dispatchResendEmail(params: {
  apiKey: string;
  from: string;
  to: string;
  subject: string;
  html: string;
}): Promise<{ ok: boolean; id?: string; error?: string }> {
  try {
    const response = await fetch("https://api.resend.com/emails", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${params.apiKey}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        from: params.from,
        to: [params.to],
        reply_to: DEFAULT_REPLY_TO,
        subject: params.subject,
        html: params.html,
      }),
    });
    if (!response.ok) {
      const detail = (await response.text()).slice(0, 200);
      console.error("Resend invoice email failed:", response.status);
      return { ok: false, error: `resend_${response.status}` };
    }
    const payload = (await response.json()) as { id?: string };
    return { ok: true, id: payload.id };
  } catch (error) {
    console.error("Resend invoice email exception:", error instanceof Error ? error.message : "unknown");
    return { ok: false, error: "resend_request_failed" };
  }
}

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

/**
 * Emails a freshly saved invoice to its owner.
 *
 * The recipient is read from the authenticated user's own profile rather than from the request
 * body, so the mail always goes to the account that owns the invoice. Nothing is logged beyond
 * the invoice number: the invoice carries the user's debt figures.
 */
async function emailInvoiceToOwner(
  admin: SupabaseAdminClient,
  userId: string,
  invoice: NormalizedInvoice,
  user: { email?: string | null; user_metadata?: Record<string, unknown> | null },
): Promise<{ ok: boolean; error?: string }> {
  const apiKey = Deno.env.get("RESEND_API_KEY");
  if (!apiKey) {
    console.warn("RESEND_API_KEY not configured; skipping invoice email");
    await recordEmailOutcome(admin, userId, invoice.invoice_id, false, "resend_key_missing");
    return { ok: false, error: "resend_key_missing" };
  }

  const recipient = typeof user.email === "string" ? user.email.trim() : "";
  if (!recipient) {
    console.error("Invoice owner has no email address; skipping invoice email");
    await recordEmailOutcome(admin, userId, invoice.invoice_id, false, "no_recipient");
    return { ok: false, error: "no_recipient" };
  }

  const metadataName = user.user_metadata?.full_name ?? user.user_metadata?.name;
  const fullName = typeof metadataName === "string" && metadataName.trim() ? metadataName.trim() : null;

  const from = Deno.env.get("RESEND_FROM") ?? DEFAULT_FROM_EMAIL;
  const result = await dispatchResendEmail({
    apiKey,
    from,
    to: recipient,
    subject: `${EMAIL_SUBJECT_PREFIX} ${invoice.invoice_number}`,
    html: buildInvoiceEmailHtml(invoice, fullName),
  });

  await recordEmailOutcome(admin, userId, invoice.invoice_id, result.ok, result.error ?? null);
  return result.ok ? { ok: true } : { ok: false, error: result.error ?? "resend_failed" };
}

/**
 * Records the delivery outcome on the invoice row so a failed send is auditable and can be
 * retried. Never throws: it must not affect the response of an already-successful save.
 */
async function recordEmailOutcome(
  admin: SupabaseAdminClient,
  userId: string,
  invoiceId: string,
  sent: boolean,
  error: string | null,
): Promise<void> {
  try {
    const { error: updateError } = await admin
      .from("invoices")
      .update({
        invoice_email_sent_at: sent ? new Date().toISOString() : null,
        invoice_email_error: sent ? null : error,
      })
      .eq("user_id", userId)
      .eq("invoice_id", invoiceId);
    if (updateError) {
      console.error("Could not record invoice email outcome", updateError.code);
    }
  } catch (error) {
    console.error("Could not record invoice email outcome", error instanceof Error ? error.message : "unknown");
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

    // The invoice is persisted, so the email is a side effect: it must never turn a successful
    // save into a failure. Any dispatch error is recorded on the invoice row instead.
    const emailResult = await emailInvoiceToOwner(admin, userId, invoice, userData.user);

    return jsonResponse(
      { saved: true, duplicate: false, emailed: emailResult.ok },
      200,
      origin,
    );
  }

  return jsonResponse({ error: "Unknown action" }, 400, origin);
});
