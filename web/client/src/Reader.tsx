import { useEffect, useState } from "react";
import {
  ApiError,
  attachmentUrl,
  bodyUrl,
  deleteMessage,
  describeError,
  readMessage,
  setMessageFlags,
  type Address,
  type MessageRef,
  type ReadMessage,
} from "./api";
import { ReaderAi } from "./Ai";

function formatAddress(a: Address): string {
  return a.name ? `${a.name} <${a.address}>` : a.address;
}

function formatSize(bytes: number | null): string {
  if (bytes === null) return "";
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1).replace(".", ",")} MB`;
}

export interface ReaderProps {
  messageRef: MessageRef;
  onClose: () => void;
  /** Avisa a lista de mudanças (lida/estrela) para atualizar a linha. */
  onFlags: (uid: number, flags: { seen?: boolean; flagged?: boolean }) => void;
  /** A mensagem saiu da pasta (movida para a Lixeira ou excluída). */
  onRemoved: (uid: number, notice: string) => void;
  /** A pasta mudou no servidor (UIDVALIDITY): a lista precisa recarregar. */
  onFolderChanged: () => void;
  /** Abre a escrita de resposta/encaminhamento desta mensagem (`aiDraft`: texto sugerido pela IA, a revisar). */
  onCompose?: (mode: "reply" | "replyAll" | "forward", aiDraft?: string) => void;
  /** Abre a configuração da IA (quando falta a chave). */
  onOpenAiSettings?: () => void;
}

export function Reader({
  messageRef,
  onClose,
  onFlags,
  onRemoved,
  onFolderChanged,
  onCompose,
  onOpenAiSettings,
}: ReaderProps) {
  const [showImages, setShowImages] = useState(false);
  const key = `${messageRef.accountId}|${messageRef.folder}|${messageRef.uid}`;
  const [result, setResult] = useState<{ key: string; message?: ReadMessage; error?: string } | null>(null);
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  useEffect(() => {
    let alive = true;
    readMessage(messageRef)
      .then((message) => {
        if (!alive) return;
        setResult({ key, message });
        // Abrir marca como lida (POST; o GET não altera nada). Só vira "lida" na tela se o servidor aceitou.
        if (!message.seen) {
          setMessageFlags(messageRef, { seen: true })
            .then(() => {
              if (!alive) return;
              setResult((cur) => (cur?.key === key && cur.message ? { ...cur, message: { ...cur.message, seen: true } } : cur));
              onFlags(message.uid, { seen: true });
            })
            .catch((e) => {
              if (alive && e instanceof ApiError && e.code === "pasta_mudou") onFolderChanged();
            });
        }
      })
      .catch((e) => {
        if (!alive) return;
        if (e instanceof ApiError && e.code === "pasta_mudou") onFolderChanged();
        setResult({ key, error: describeError(e, "Não foi possível abrir o e-mail.") });
      });
    return () => {
      alive = false;
    };
    // onFlags/onFolderChanged mudam a cada render do pai; a leitura depende só da mensagem e das imagens.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key]);

  const loading = result?.key !== key;
  const message = result?.message;

  /** Antes de recarregar o corpo com imagens, confere se a pasta não mudou (o iframe não tem como avisar). */
  async function revealImages() {
    setBusy(true);
    setActionError(null);
    try {
      await readMessage(messageRef);
      setShowImages(true);
    } catch (e) {
      if (e instanceof ApiError && e.code === "pasta_mudou") return onFolderChanged();
      setActionError(describeError(e, "Não foi possível mostrar as imagens."));
    } finally {
      setBusy(false);
    }
  }

  async function toggle(flag: "seen" | "flagged") {
    if (!message) return;
    const value = !message[flag];
    setBusy(true);
    setActionError(null);
    try {
      await setMessageFlags(messageRef, { [flag]: value });
      setResult((cur) => (cur?.message ? { ...cur, message: { ...cur.message, [flag]: value } } : cur));
      onFlags(message.uid, { [flag]: value });
      if (flag === "seen" && !value) onClose();
    } catch (e) {
      if (e instanceof ApiError && e.code === "pasta_mudou") return onFolderChanged();
      setActionError(describeError(e, "Não foi possível atualizar o e-mail."));
    } finally {
      setBusy(false);
    }
  }

  async function remove() {
    setBusy(true);
    setActionError(null);
    try {
      let res;
      try {
        res = await deleteMessage(messageRef);
      } catch (e) {
        if (!(e instanceof ApiError && e.code === "confirmar_exclusao")) throw e;
        if (!window.confirm("Esta conta não tem Lixeira (ou o e-mail já está nela). Excluir de vez? Não dá para desfazer.")) {
          return;
        }
        res = await deleteMessage(messageRef, true);
      }
      onRemoved(
        messageRef.uid,
        res.result === "movida"
          ? `E-mail movido para ${res.trash}.`
          : res.result === "copiada"
            ? `E-mail copiado para ${res.trash} e marcado para exclusão (o servidor não tem MOVE).`
            : "E-mail excluído.",
      );
    } catch (e) {
      if (e instanceof ApiError && e.code === "pasta_mudou") return onFolderChanged();
      setActionError(describeError(e, "Não foi possível excluir o e-mail."));
    } finally {
      setBusy(false);
    }
  }

  return (
    <article className="reader" aria-label="Leitura do e-mail" aria-busy={loading}>
      <div className="reader-toolbar">
        <button className="secondary" onClick={onClose}>
          ← Voltar
        </button>
        <span className="spacer" />
        {message && (
          <>
            {onCompose && (
              <>
                <button className="secondary" disabled={busy} onClick={() => onCompose("reply")}>
                  Responder
                </button>
                <button className="secondary" disabled={busy} onClick={() => onCompose("replyAll")}>
                  Responder a todos
                </button>
                <button className="secondary" disabled={busy} onClick={() => onCompose("forward")}>
                  Encaminhar
                </button>
              </>
            )}
            <button className="secondary" disabled={busy} onClick={() => void toggle("seen")}>
              {message.seen ? "Marcar como não lida" : "Marcar como lida"}
            </button>
            <button
              className="secondary"
              disabled={busy}
              aria-pressed={message.flagged}
              onClick={() => void toggle("flagged")}
            >
              {message.flagged ? "★ Com estrela" : "☆ Estrela"}
            </button>
            <button className="danger" disabled={busy} onClick={() => void remove()}>
              Excluir
            </button>
          </>
        )}
      </div>

      {actionError && (
        <p className="error" role="alert">
          {actionError}
        </p>
      )}
      {loading && <p className="muted">Abrindo e-mail…</p>}
      {!loading && result?.error && (
        <p className="error" role="alert">
          {result.error}
        </p>
      )}

      {!loading && message && (
        <>
          <header className="reader-header">
            <h2>{message.subject || "(sem assunto)"}</h2>
            <p>
              <strong>{message.from ? message.from.name || message.from.address : "(sem remetente)"}</strong>
              {message.from?.name && <span className="muted"> &lt;{message.from.address}&gt;</span>}
            </p>
            {message.to.length > 0 && (
              <p className="muted small">Para: {message.to.map(formatAddress).join(", ")}</p>
            )}
            {message.cc.length > 0 && (
              <p className="muted small">Cópia: {message.cc.map(formatAddress).join(", ")}</p>
            )}
            {message.date && (
              <p className="muted small">
                {new Date(message.date).toLocaleString("pt-BR", { dateStyle: "full", timeStyle: "short" })}
              </p>
            )}
          </header>

          {!message.tooLarge && (
            <ReaderAi
              messageRef={messageRef}
              onSuggestReply={(text) => onCompose?.("reply", text)}
              onOpenSettings={() => onOpenAiSettings?.()}
            />
          )}

          {message.blockedImages > 0 && !showImages && (
            <div className="hint images-hint" role="status">
              <span>
                {message.blockedImages === 1
                  ? "1 imagem externa foi bloqueada para proteger sua privacidade."
                  : `${message.blockedImages} imagens externas foram bloqueadas para proteger sua privacidade.`}
              </span>
              <button className="secondary" disabled={busy} onClick={() => void revealImages()}>
                Mostrar imagens
              </button>
            </div>
          )}

          {message.tooLarge ? (
            <p className="hint">Este e-mail é grande demais para exibir aqui. Os anexos continuam disponíveis abaixo.</p>
          ) : message.hasHtml ? (
            // Documento servido pelo próprio painel com CSP própria; sandbox sem scripts nem mesma origem.
            <iframe
              className="reader-body"
              title="Conteúdo do e-mail"
              sandbox="allow-popups allow-popups-to-escape-sandbox"
              referrerPolicy="no-referrer"
              src={bodyUrl(messageRef, showImages)}
            />
          ) : (
            <pre className="reader-text">{message.text || "(sem conteúdo)"}</pre>
          )}

          {message.attachments.length > 0 && (
            <section className="attachments" aria-label="Anexos">
              <h3>Anexos</h3>
              <ul>
                {message.attachments.map((a) => (
                  <li key={a.part}>
                    <a href={attachmentUrl(messageRef, a.part)} download>
                      📎 {a.filename}
                    </a>
                    <span className="muted small"> {formatSize(a.size)}</span>
                  </li>
                ))}
              </ul>
            </section>
          )}
        </>
      )}
    </article>
  );
}
