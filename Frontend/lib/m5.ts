export interface PlatformCommissionResponse {
  totalCommissions: number | string;
}

export class M5Error extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

export async function getPlatformCommissions(): Promise<PlatformCommissionResponse> {
  const response = await fetch("/api/m5/transactions/platform/commissions", {
    method: "GET",
    cache: "no-store",
    headers: { Accept: "application/json" },
  });
  const text = await response.text();
  let body: unknown = null;
  if (text) {
    try {
      body = JSON.parse(text);
    } catch {
      body = text;
    }
  }
  if (!response.ok) {
    const problem = (typeof body === "object" && body ? body : {}) as { title?: string; detail?: string; message?: string };
    throw new M5Error(response.status, problem.detail || problem.message || problem.title || `HTTP ${response.status}`);
  }
  return body as PlatformCommissionResponse;
}
