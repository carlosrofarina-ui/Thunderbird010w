/** OpenRouter falsa para os testes: um `fetch` que grava os pedidos e responde o que o teste mandar. */
export interface FakeCall {
  url: string;
  init: RequestInit;
  headers: Record<string, string>;
  body: {
    model: string;
    max_tokens: number;
    messages: { role: string; content: string }[];
    [key: string]: unknown;
  };
}

export type FakeReply =
  | { text: string; status?: undefined }
  | { status: number; raw?: string }
  | { raw: string }
  | { hang: true }
  | { networkError: true };

export type FakeHandler = (call: FakeCall, index: number) => FakeReply | Promise<FakeReply>;

export function fakeOpenRouter(handler: FakeHandler = () => ({ text: "Resumo falso." })) {
  const calls: FakeCall[] = [];
  const state = { handler, active: 0, maxActive: 0 };
  const fetchFn = (async (input: string | URL | Request, init: RequestInit = {}) => {
    const call: FakeCall = {
      url: String(input),
      init,
      headers: Object.fromEntries(Object.entries((init.headers ?? {}) as Record<string, string>).map(([k, v]) => [k.toLowerCase(), v])),
      body: JSON.parse(String(init.body ?? "{}")),
    };
    calls.push(call);
    state.active += 1;
    state.maxActive = Math.max(state.maxActive, state.active);
    try {
      const reply = await state.handler(call, calls.length - 1);
      if ("hang" in reply) {
        await new Promise<never>((_, reject) => {
          init.signal?.addEventListener("abort", () => reject(init.signal!.reason));
        });
      }
      if ("networkError" in reply) throw new TypeError("fetch failed");
      if ("text" in reply && reply.text !== undefined) {
        return new Response(JSON.stringify({ choices: [{ message: { role: "assistant", content: reply.text } }] }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      }
      const r = reply as { status?: number; raw?: string };
      return new Response(r.raw ?? "{}", { status: r.status ?? 200 });
    } finally {
      state.active -= 1;
    }
  }) as typeof fetch;
  return {
    fetch: fetchFn,
    calls,
    /** Maior número de chamadas simultâneas já visto. */
    get maxActive() {
      return state.maxActive;
    },
    respond(next: FakeHandler) {
      state.handler = next;
    },
  };
}
