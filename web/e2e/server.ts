/**
 * Servidor dos testes de tela: o mesmo da produção (server/src/main.ts), mas com uma OpenRouter FALSA injetada
 * por AppDeps. Em produção não existe nenhum jeito de trocar o endereço da OpenRouter (nem por ambiente).
 * Roda com tsx (veja playwright.config.ts).
 */
import { resolve } from "node:path";
import { buildApp } from "../server/src/app.js";
import { AuthService } from "../server/src/auth.js";
import { loadConfig } from "../server/src/config.js";
import { openDatabase } from "../server/src/db.js";

/** Responde por tipo de pedido, reconhecido pelo texto do prompt de sistema. */
function fakeOpenRouter(): typeof fetch {
  return (async (_url: string | URL | Request, init: RequestInit = {}) => {
    const body = JSON.parse(String(init.body)) as { messages: { role: string; content: string }[] };
    const system = body.messages[0].content;
    const user = body.messages[1].content;
    let content: string;
    if (system.includes("A entrada traz mensagens numeradas")) {
      const items = [...user.matchAll(/\[(\d+)]\n<<<EMAIL-[0-9a-f]+>>>\nDe: .*\nAssunto: (.*)/g)];
      content = JSON.stringify(Object.fromEntries(items.map((m) => [m[1], `Resumo da IA: ${m[2]}.`])));
    } else if (system.includes("respostas de e-mail")) {
      content = "Boa tarde,\n\nObrigada pelo envio. Vou analisar e retorno até sexta.\n\nAtenciosamente";
    } else if (system.includes("ações que o usuário precisa tomar")) {
      content = "• Aprovar o orçamento até sexta-feira.\n• Responder à Carla com o valor final.";
    } else if (user.includes("Injeção")) {
      // Saída hostil: a tela precisa mostrar como texto, sem executar nada.
      content = "<img src=x onerror=\"window.__pwned=1\"> Resumo com <b>HTML</b> e <script>window.__pwned=1</script>";
    } else {
      content = "• Carla pede a aprovação do orçamento do projeto.\n• Prazo: sexta-feira.\n• Valor total: R$ 12.500,00.";
    }
    return new Response(JSON.stringify({ choices: [{ message: { role: "assistant", content } }] }), {
      status: 200,
      headers: { "Content-Type": "application/json" },
    });
  }) as typeof fetch;
}

const config = loadConfig();
config.clientDir = resolve(config.clientDir);
const db = openDatabase(config.dataDir);
const auth = new AuthService(db, config.sessionTtlHours);
await auth.ensureInitialAdmin(config.adminUser, config.adminPassword);
const app = await buildApp({
  config,
  db,
  auth,
  logger: false,
  // Prazos curtos só nos testes de tela: um SMTP que não responde precisa falhar rápido (w10-somente-leitura.spec.ts).
  mail: { connectionTimeoutMs: 3000, testTimeoutMs: 5000 },
  ai: { client: { fetch: fakeOpenRouter() } },
});
const shutdown = async (): Promise<void> => {
  await app.close();
  db.close();
  process.exit(0);
};
process.on("SIGTERM", () => void shutdown());
process.on("SIGINT", () => void shutdown());
await app.listen({ port: config.port, host: config.host });
