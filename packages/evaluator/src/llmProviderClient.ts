export type LlmProviderType = "openai" | "gemini";

export interface LlmCompletionRequest {
  systemPrompt: string;
  userPrompt: string;
  temperature?: number;
  timeoutMs?: number;
}

export interface LlmJsonClient {
  readonly provider: LlmProviderType;
  readonly model: string;
  completeJson(request: LlmCompletionRequest): Promise<string>;
}

export interface LlmClientConfig {
  provider: LlmProviderType;
  model: string;
  apiKey: string;
  baseUrl?: string;
  timeoutMs?: number;
}

/**
 * OpenAI-compatible chat completions client (works with OpenAI or compatible endpoints)
 * using native fetch and strict JSON response format.
 */
export class OpenAiCompatibleLlmClient implements LlmJsonClient {
  readonly provider = "openai" as const;
  readonly model: string;
  private readonly apiKey: string;
  private readonly baseUrl: string;
  private readonly defaultTimeoutMs: number;

  constructor(config: Omit<LlmClientConfig, "provider">) {
    if (!config.apiKey) {
      throw new Error("OpenAI-compatible LLM client requires an API key.");
    }
    this.model = config.model;
    this.apiKey = config.apiKey;
    this.baseUrl = (config.baseUrl || "https://api.openai.com/v1").replace(/\/+$/, "");
    this.defaultTimeoutMs = config.timeoutMs ?? 10000;
  }

  async completeJson(request: LlmCompletionRequest): Promise<string> {
    const timeoutMs = request.timeoutMs ?? this.defaultTimeoutMs;
    const res = await fetch(`${this.baseUrl}/chat/completions`, {
      method: "POST",
      headers: {
        "content-type": "application/json",
        authorization: `Bearer ${this.apiKey}`
      },
      signal: AbortSignal.timeout(timeoutMs),
      body: JSON.stringify({
        model: this.model,
        temperature: request.temperature ?? 0,
        response_format: { type: "json_object" },
        messages: [
          { role: "system", content: request.systemPrompt },
          { role: "user", content: request.userPrompt }
        ]
      })
    });

    if (!res.ok) {
      throw new Error(`LLM provider returned HTTP ${res.status}`);
    }

    const data = (await res.json()) as {
      choices?: Array<{ message?: { content?: string } }>;
    };
    const content = data.choices?.[0]?.message?.content;
    if (!content) {
      throw new Error("LLM provider returned empty completion content.");
    }
    return content;
  }
}

/**
 * Google Gemini REST generateContent client with JSON response MIME type.
 */
export class GeminiLlmClient implements LlmJsonClient {
  readonly provider = "gemini" as const;
  readonly model: string;
  private readonly apiKey: string;
  private readonly baseUrl: string;
  private readonly defaultTimeoutMs: number;

  constructor(config: Omit<LlmClientConfig, "provider">) {
    if (!config.apiKey) {
      throw new Error("Gemini LLM client requires an API key.");
    }
    this.model = config.model;
    this.apiKey = config.apiKey;
    this.baseUrl = (config.baseUrl || "https://generativelanguage.googleapis.com/v1beta").replace(
      /\/+$/,
      ""
    );
    this.defaultTimeoutMs = config.timeoutMs ?? 10000;
  }

  async completeJson(request: LlmCompletionRequest): Promise<string> {
    const timeoutMs = request.timeoutMs ?? this.defaultTimeoutMs;
    const url = `${this.baseUrl}/models/${encodeURIComponent(this.model)}:generateContent?key=${encodeURIComponent(this.apiKey)}`;
    const res = await fetch(url, {
      method: "POST",
      headers: { "content-type": "application/json" },
      signal: AbortSignal.timeout(timeoutMs),
      body: JSON.stringify({
        systemInstruction: { parts: [{ text: request.systemPrompt }] },
        contents: [{ role: "user", parts: [{ text: request.userPrompt }] }],
        generationConfig: {
          temperature: request.temperature ?? 0,
          responseMimeType: "application/json"
        }
      })
    });

    if (!res.ok) {
      throw new Error(`Gemini provider returned HTTP ${res.status}`);
    }

    const data = (await res.json()) as {
      candidates?: Array<{ content?: { parts?: Array<{ text?: string }> } }>;
    };
    const content = data.candidates?.[0]?.content?.parts?.[0]?.text;
    if (!content) {
      throw new Error("Gemini provider returned empty candidate text.");
    }
    return content;
  }
}

export function createLlmJsonClient(config: LlmClientConfig): LlmJsonClient {
  if (config.provider === "openai") {
    return new OpenAiCompatibleLlmClient(config);
  }
  if (config.provider === "gemini") {
    return new GeminiLlmClient(config);
  }
  throw new Error(`Unsupported LLM provider: "${String(config.provider)}"`);
}
