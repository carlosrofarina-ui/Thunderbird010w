import { useEffect, useRef, useState, type FormEvent } from "react";
import {
  describeError,
  prepareCompose,
  removeUpload,
  saveDraft,
  sendMessage,
  uploadFile,
  type Address,
  type ComposeMode,
  type ComposePrefill,
  type MessageRef,
  type OutgoingMessage,
  type ServerRef,
  type UploadInfo,
} from "./api";

/** O que abrir na escrita: mensagem nova, ou resposta/encaminhamento de uma mensagem lida. */
export interface ComposeRequest {
  accountId: number;
  mode: ComposeMode;
  original?: MessageRef;
  /** Resposta sugerida pela IA: vai no começo do texto, acima da citação. Nunca é enviada sozinha. */
  aiDraft?: string;
}

const MAX_TOTAL = 20 * 1024 * 1024;

const TITLES: Record<ComposeMode, string> = {
  new: "Nova mensagem",
  reply: "Responder",
  replyAll: "Responder a todos",
  forward: "Encaminhar",
};

function formatAddresses(list: Address[]): string {
  return list.map((a) => (a.name ? `${a.name.replace(/[",<>]/g, "")} <${a.address}>` : a.address)).join(", ");
}

function formatSize(bytes: number | null): string {
  if (bytes === null) return "";
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}

interface Props {
  request: ComposeRequest;
  onClose: () => void;
  /** Envio concluído: mensagem de status para a lista. */
  onSent: (notice: string) => void;
  /** A pasta da original mudou: a lista precisa recarregar. */
  onFolderChanged: () => void;
}

export function Composer({ request, onClose, onSent, onFolderChanged }: Props) {
  const { accountId, mode, original } = request;
  const [to, setTo] = useState("");
  const [cc, setCc] = useState("");
  const [bcc, setBcc] = useState("");
  const [showCc, setShowCc] = useState(false);
  const [subject, setSubject] = useState("");
  const [text, setText] = useState("");
  const [uploads, setUploads] = useState<UploadInfo[]>([]);
  const [originalAttachments, setOriginalAttachments] = useState<ComposePrefill["attachments"]>([]);
  const [forwardAttachments, setForwardAttachments] = useState(true);
  const [draft, setDraft] = useState<ServerRef | null>(null);
  const [loading, setLoading] = useState(mode !== "new");
  const [busy, setBusy] = useState<"send" | "draft" | "upload" | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [status, setStatus] = useState<string | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);
  // Identifica esta composição: reenviar (ex.: depois de uma queda de rede) não manda duas vezes.
  const [clientId] = useState(() =>
    Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => b.toString(16).padStart(2, "0")).join(""),
  );
  const textArea = useRef<HTMLTextAreaElement>(null);

  useEffect(() => {
    if (mode === "new" || !original) return;
    let alive = true;
    prepareCompose(original, mode)
      .then((p) => {
        if (!alive) return;
        setTo(formatAddresses(p.to));
        setCc(formatAddresses(p.cc));
        if (p.cc.length > 0) setShowCc(true);
        setSubject(p.subject);
        // O texto da IA entra como texto comum no campo (nunca como HTML) e o usuário revisa antes de enviar.
        setText(request.aiDraft ? `${request.aiDraft.trimEnd()}${p.text}` : p.text);
        setOriginalAttachments(p.attachments);
        setLoading(false);
        // Cursor no começo, acima da citação.
        requestAnimationFrame(() => {
          textArea.current?.focus();
          textArea.current?.setSelectionRange(0, 0);
        });
      })
      .catch((e) => {
        if (!alive) return;
        if (e && typeof e === "object" && "code" in e && e.code === "pasta_mudou") return onFolderChanged();
        setLoading(false);
        setError(describeError(e, "Não foi possível carregar a mensagem original."));
      });
    return () => {
      alive = false;
    };
    // A requisição de escrita é fixa durante a vida do componente.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const totalSize =
    uploads.reduce((s, u) => s + u.size, 0) +
    (mode === "forward" && forwardAttachments ? originalAttachments.reduce((s, a) => s + (a.size ?? 0), 0) : 0);

  function outgoing(): OutgoingMessage {
    return {
      mode,
      to,
      cc,
      bcc,
      subject,
      text,
      uploads: uploads.map((u) => u.id),
      forwardAttachments: mode === "forward" && forwardAttachments,
      original: original ? { folder: original.folder, uid: original.uid, uidValidity: original.uidValidity } : undefined,
      draft,
      clientId,
    };
  }

  async function addFiles(files: FileList | null) {
    if (!files || files.length === 0) return;
    setError(null);
    let used = totalSize;
    for (const file of Array.from(files)) {
      if (used + file.size > MAX_TOTAL) {
        setError(`"${file.name}" não cabe: os anexos passam de 20 MB no total.`);
        break;
      }
      setBusy("upload");
      try {
        const info = await uploadFile(file);
        used += info.size;
        setUploads((list) => [...list, info]);
      } catch (e) {
        setError(describeError(e, `Não foi possível anexar "${file.name}".`));
        break;
      } finally {
        setBusy(null);
      }
    }
    if (fileInput.current) fileInput.current.value = "";
  }

  async function removeFile(id: string) {
    setUploads((list) => list.filter((u) => u.id !== id));
    await removeUpload(id).catch(() => undefined);
  }

  async function send(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setStatus(null);
    if (!to.trim() && !cc.trim() && !bcc.trim()) {
      setError("Informe pelo menos um destinatário.");
      return;
    }
    if (!subject.trim() && !window.confirm("Enviar sem assunto?")) return;
    setBusy("send");
    try {
      const result = await sendMessage(accountId, outgoing());
      onSent(
        result.sent.saved || result.sent.byServer
          ? "Mensagem enviada."
          : "Mensagem enviada, mas não foi possível guardar a cópia em Enviados.",
      );
    } catch (err) {
      if (err && typeof err === "object" && "code" in err && err.code === "pasta_mudou") return onFolderChanged();
      setError(describeError(err, "Não foi possível enviar a mensagem."));
    } finally {
      setBusy(null);
    }
  }

  async function keepDraft() {
    setError(null);
    setStatus(null);
    setBusy("draft");
    try {
      const result = await saveDraft(accountId, outgoing());
      setDraft(result.draft);
      setStatus(`Rascunho salvo às ${new Date().toLocaleTimeString("pt-BR", { hour: "2-digit", minute: "2-digit" })}.`);
    } catch (err) {
      setError(describeError(err, "Não foi possível salvar o rascunho."));
    } finally {
      setBusy(null);
    }
  }

  async function discard() {
    const dirty = to || cc || bcc || text.trim() || uploads.length > 0;
    if (dirty && mode === "new" && !window.confirm("Descartar esta mensagem?")) return;
    for (const u of uploads) await removeUpload(u.id).catch(() => undefined);
    onClose();
  }

  const disabled = busy !== null || loading;

  return (
    <article className="composer" aria-label={TITLES[mode]}>
      <form onSubmit={(e) => void send(e)}>
        <div className="reader-toolbar">
          <button type="button" className="secondary" onClick={() => void discard()} disabled={busy === "send"}>
            ← Descartar
          </button>
          <h2 className="composer-title">{TITLES[mode]}</h2>
          <span className="spacer" />
          <button type="button" className="secondary" disabled={disabled} onClick={() => void keepDraft()}>
            {busy === "draft" ? "Salvando…" : "Salvar rascunho"}
          </button>
          <button type="submit" disabled={disabled}>
            {busy === "send" ? "Enviando…" : "Enviar"}
          </button>
        </div>

        {loading && <p className="muted">Carregando a mensagem original…</p>}
        {request.aiDraft && !loading && (
          <p className="hint" role="note">
            ✨ Rascunho sugerido pela IA. Revise antes de enviar: nada é enviado sem o seu clique em Enviar.
          </p>
        )}
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
        {status && (
          <p className="muted small" role="status">
            {status}
          </p>
        )}

        <div className="composer-fields">
          <label>
            Para
            <input
              type="text"
              value={to}
              onChange={(e) => setTo(e.target.value)}
              placeholder="nome@exemplo.com.br, outra@exemplo.com.br"
              autoComplete="off"
              autoFocus={mode === "new"}
            />
          </label>
          {!showCc ? (
            <button type="button" className="link" onClick={() => setShowCc(true)}>
              Adicionar Cc e Cco
            </button>
          ) : (
            <>
              <label>
                Cc
                <input type="text" value={cc} onChange={(e) => setCc(e.target.value)} autoComplete="off" />
              </label>
              <label>
                Cco
                <input type="text" value={bcc} onChange={(e) => setBcc(e.target.value)} autoComplete="off" />
              </label>
            </>
          )}
          <label>
            Assunto
            <input type="text" value={subject} maxLength={998} onChange={(e) => setSubject(e.target.value)} />
          </label>
          <label>
            Mensagem
            <textarea ref={textArea} value={text} rows={14} onChange={(e) => setText(e.target.value)} />
          </label>
        </div>

        <div className="composer-attachments">
          {mode === "forward" && originalAttachments.length > 0 && (
            <label className="check">
              <input
                type="checkbox"
                checked={forwardAttachments}
                onChange={(e) => setForwardAttachments(e.target.checked)}
              />
              Incluir os anexos da mensagem original ({originalAttachments.map((a) => a.filename).join(", ")})
            </label>
          )}
          {uploads.length > 0 && (
            <ul className="attachments" aria-label="Anexos">
              {uploads.map((u) => (
                <li key={u.id}>
                  <span>
                    📎 {u.filename} <span className="muted small">{formatSize(u.size)}</span>
                  </span>
                  <button type="button" className="link" onClick={() => void removeFile(u.id)}>
                    Remover
                  </button>
                </li>
              ))}
            </ul>
          )}
          <input
            ref={fileInput}
            type="file"
            multiple
            hidden
            aria-label="Escolher arquivos"
            onChange={(e) => void addFiles(e.target.files)}
          />
          <button type="button" className="secondary" disabled={disabled} onClick={() => fileInput.current?.click()}>
            {busy === "upload" ? "Anexando…" : "Anexar arquivos"}
          </button>
          <span className="muted small"> Até 20 MB no total ({formatSize(totalSize)} usados).</span>
        </div>
      </form>
    </article>
  );
}
