import { useEffect, useRef, useState, type FormEvent } from "react";
import {
  aiDigest,
  ApiError,
  askAi,
  describeError,
  getAiSettings,
  removeAiSettings,
  saveAiSettings,
  type AiKind,
  type AiSettings,
  type Digest,
  type MessageRef,
} from "./api";

const KIND_TITLE: Record<AiKind, string> = {
  summary: "Resumo",
  reply: "Resposta sugerida",
  actions: "O que fazer",
};

/** Mensagem de erro da IA; `notConfigured` faz a tela oferecer o atalho para a configuração. */
function aiError(e: unknown, fallback: string): { message: string; notConfigured: boolean } {
  return {
    message: describeError(e, fallback),
    notConfigured: e instanceof ApiError && e.code === "ia_nao_configurada",
  };
}

/**
 * Cartão branco da IA, como no app: sempre fundo branco e texto escuro nos dois temas.
 * O texto da IA é sempre exibido como texto puro (nunca HTML).
 */
export function AiCard({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section className="ai-card" aria-label={title}>
      <h3 className="ai-card-title">
        <span aria-hidden="true">✨</span> {title}
      </h3>
      {children}
    </section>
  );
}

interface ReaderAiProps {
  messageRef: MessageRef;
  /** Abre a escrita de resposta com o texto sugerido (nunca envia). */
  onSuggestReply: (text: string) => void;
  onOpenSettings: () => void;
}

/** Botões de IA do leitor: resumir, sugerir resposta e "o que preciso fazer?". */
export function ReaderAi({ messageRef, onSuggestReply, onOpenSettings }: ReaderAiProps) {
  const [busy, setBusy] = useState<AiKind | null>(null);
  const [result, setResult] = useState<{ kind: AiKind; text: string } | null>(null);
  const [error, setError] = useState<{ message: string; notConfigured: boolean } | null>(null);
  const alive = useRef(true);

  useEffect(() => {
    alive.current = true;
    return () => {
      alive.current = false;
    };
  }, []);

  async function run(kind: AiKind) {
    setBusy(kind);
    setError(null);
    try {
      const text = await askAi(messageRef, kind);
      if (!alive.current) return;
      if (kind === "reply") onSuggestReply(text);
      else setResult({ kind, text });
    } catch (e) {
      if (alive.current) setError(aiError(e, "Não foi possível usar a IA agora."));
    } finally {
      if (alive.current) setBusy(null);
    }
  }

  return (
    <div className="ai-area">
      <div className="ai-bar" role="group" aria-label="Recursos de IA">
        <button className="ai-button" disabled={busy !== null} onClick={() => void run("summary")}>
          {busy === "summary" ? "Resumindo…" : "✨ Resumir"}
        </button>
        <button className="ai-button" disabled={busy !== null} onClick={() => void run("reply")}>
          {busy === "reply" ? "Escrevendo…" : "Sugerir resposta"}
        </button>
        <button className="ai-button" disabled={busy !== null} onClick={() => void run("actions")}>
          {busy === "actions" ? "Analisando…" : "O que fazer?"}
        </button>
      </div>
      {error && (
        <div className="error" role="alert">
          {error.message}{" "}
          {error.notConfigured && (
            <button className="link" onClick={onOpenSettings}>
              Configurar IA
            </button>
          )}
        </div>
      )}
      {result && (
        <AiCard title={KIND_TITLE[result.kind]}>
          <div className="ai-text">{result.text}</div>
        </AiCard>
      )}
    </div>
  );
}

/** Configuração da IA: chave da OpenRouter (só enviada, nunca exibida) e modelo. */
export function AiSettingsPage({ onBack }: { onBack: () => void }) {
  const [settings, setSettings] = useState<AiSettings | null>(null);
  const [apiKey, setApiKey] = useState("");
  const [model, setModel] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    getAiSettings()
      .then((s) => {
        setSettings(s);
        setModel(s.model);
      })
      .catch((e) => setError(describeError(e, "Não foi possível carregar a configuração da IA.")));
  }, []);

  async function save(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const next = await saveAiSettings({ apiKey: apiKey.trim() || undefined, model: model.trim() || undefined });
      setSettings(next);
      setModel(next.model);
      setApiKey("");
      setNotice("Configuração salva.");
    } catch (err) {
      setError(describeError(err, "Não foi possível salvar a configuração."));
    } finally {
      setBusy(false);
    }
  }

  async function remove() {
    if (!window.confirm("Remover a chave da OpenRouter? Os recursos de IA deixam de funcionar até você cadastrar outra.")) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const next = await removeAiSettings();
      setSettings(next);
      setModel(next.model);
      setNotice("Chave removida.");
    } catch (err) {
      setError(describeError(err, "Não foi possível remover a chave."));
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="page">
      <div className="page-header">
        <h2>Configurar IA</h2>
        <span className="spacer" />
        <button className="secondary" onClick={onBack}>
          Voltar aos e-mails
        </button>
      </div>
      <form className="card ai-settings" onSubmit={(e) => void save(e)} aria-label="Configuração da IA">
        <p className="muted">
          A IA usa a sua conta da <strong>OpenRouter</strong>. Ao usar um recurso, o texto do e-mail é enviado do servidor
          do MandAI para a OpenRouter e para o modelo escolhido. A chave fica guardada criptografada no servidor e nunca
          volta para o navegador.
        </p>
        {settings && (
          <p role="status" className={settings.configured ? "ai-ok" : "muted"}>
            {settings.configured ? `✔ Chave configurada (termina em ${settings.last4}).` : "Nenhuma chave configurada ainda."}
          </p>
        )}
        <label>
          Chave da OpenRouter
          <input
            type="password"
            autoComplete="off"
            spellCheck={false}
            value={apiKey}
            placeholder={settings?.configured ? "Deixe vazio para manter a chave atual" : "sk-or-v1-…"}
            onChange={(e) => setApiKey(e.target.value)}
            required={settings !== null && !settings.configured}
          />
        </label>
        <label>
          Modelo
          <input
            type="text"
            autoComplete="off"
            spellCheck={false}
            value={model}
            placeholder={settings?.defaultModel ?? "openrouter/auto"}
            onChange={(e) => setModel(e.target.value)}
          />
        </label>
        <p className="muted small">
          Padrão: <code>{settings?.defaultModel ?? "openrouter/auto"}</code> (a OpenRouter escolhe o modelo), o mesmo do
          app. Para fixar um modelo, use o nome da OpenRouter, como <code>anthropic/claude-sonnet-4.5</code>.
        </p>
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
        {notice && (
          <p className="muted small" role="status">
            {notice}
          </p>
        )}
        <div className="actions">
          {settings?.configured && (
            <button type="button" className="danger" disabled={busy} onClick={() => void remove()}>
              Remover chave
            </button>
          )}
          <span className="spacer" />
          <button type="submit" disabled={busy || settings === null}>
            {busy ? "Salvando…" : "Salvar"}
          </button>
        </div>
      </form>
    </main>
  );
}

interface AssistAiProps {
  accountId: number;
  onClose: () => void;
  /** Abre um e-mail do resumo no leitor. */
  onOpen: (ref: MessageRef) => void;
  onOpenSettings: () => void;
}

const SIZES = [5, 10, 20] as const;

function formatDate(iso: string | null): string {
  if (!iso) return "";
  return new Date(iso).toLocaleString("pt-BR", { day: "2-digit", month: "short", hour: "2-digit", minute: "2-digit" });
}

/** AssistAI: resumo dos últimos 5/10/20 e-mails não lidos da Caixa de entrada, um cartão por mensagem. */
export function AssistAi({ accountId, onClose, onOpen, onOpenSettings }: AssistAiProps) {
  const [busy, setBusy] = useState<number | null>(null);
  const [digest, setDigest] = useState<(Digest & { accountId: number }) | null>(null);
  const [error, setError] = useState<{ message: string; notConfigured: boolean } | null>(null);
  const alive = useRef(true);

  useEffect(() => {
    alive.current = true;
    return () => {
      alive.current = false;
    };
  }, []);

  async function run(count: (typeof SIZES)[number]) {
    setBusy(count);
    setError(null);
    try {
      const result = await aiDigest(accountId, count);
      if (alive.current) setDigest({ ...result, accountId });
    } catch (e) {
      if (alive.current) setError(aiError(e, "Não foi possível resumir os e-mails agora."));
    } finally {
      if (alive.current) setBusy(null);
    }
  }

  // Resultado de outra conta não vale para a conta atual.
  const current = digest?.accountId === accountId ? digest : null;

  return (
    <section className="list assist" aria-label="AssistAI">
      <div className="page-header">
        <h2>
          <span className="sparkle">✨</span> AssistAI
        </h2>
        <span className="spacer" />
        <button className="secondary" onClick={onClose}>
          Fechar
        </button>
      </div>
      <p className="muted small">Resumo dos e-mails não lidos mais recentes da Caixa de entrada. Nada é marcado como lido.</p>
      <div className="ai-bar" role="group" aria-label="Quantidade de e-mails">
        {SIZES.map((n) => (
          <button key={n} className="ai-button" disabled={busy !== null} onClick={() => void run(n)}>
            {busy === n ? "Resumindo…" : `Resumir ${n} não lidos`}
          </button>
        ))}
      </div>
      {error && (
        <div className="error" role="alert">
          {error.message}{" "}
          {error.notConfigured && (
            <button className="link" onClick={onOpenSettings}>
              Configurar IA
            </button>
          )}
        </div>
      )}
      {current && current.items.length === 0 && <p className="muted">Nenhum e-mail não lido na Caixa de entrada. 🎉</p>}
      {current && current.items.length > 0 && (
        <>
          <p className="muted small" role="status">
            {current.items.length} de {current.totalUnread} não lidos.
          </p>
          <ul className="assist-items">
            {current.items.map((item) => (
              <li key={item.uid}>
                <AiCard title={item.subject || "(sem assunto)"}>
                  <p className="ai-meta">
                    {item.from || "(sem remetente)"}
                    {item.date ? ` · ${formatDate(item.date)}` : ""}
                  </p>
                  <div className="ai-text">{item.summary}</div>
                  <button
                    className="link ai-open"
                    onClick={() => onOpen({ accountId, folder: current.folder, uid: item.uid, uidValidity: current.uidValidity })}
                  >
                    Abrir
                  </button>
                </AiCard>
              </li>
            ))}
          </ul>
        </>
      )}
    </section>
  );
}
