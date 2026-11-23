import { useCallback, useEffect, useState, type FormEvent } from "react";
import {
  ApiError,
  createAccount,
  deleteAccount,
  describeError,
  getMailConfig,
  getPresets,
  listAccounts,
  listFolders,
  listMessages,
  TEST_ABORT_MS,
  testAccount,
  updateAccount,
  type AccountForm,
  type ConnectionTest,
  type Folder,
  type MailAccount,
  type MailPreset,
  type MessagePage,
  type MessageRef,
  type Security,
} from "./api";
import { AiSettingsPage, AssistAi } from "./Ai";
import { Composer, type ComposeRequest } from "./Composer";
import { Reader } from "./Reader";

const EMPTY_FORM: AccountForm = {
  label: "",
  email: "",
  username: "",
  password: "",
  imap: { host: "", port: 993, security: "tls" },
  smtp: { host: "", port: 465, security: "tls" },
  readOnly: false,
};

const SECURITY_LABEL: Record<Security, string> = { tls: "SSL/TLS", starttls: "STARTTLS", none: "Nenhuma (só testes)" };

/** Área logada: lista de e-mails ou cadastro de contas. */
export function MailHome() {
  const [accounts, setAccounts] = useState<MailAccount[] | null>(null);
  const [view, setView] = useState<"mail" | "accounts" | "ai">("mail");
  /** Conta a abrir já em edição (atalho do aviso de conta somente leitura). */
  const [editAccountId, setEditAccountId] = useState<number | undefined>();
  const [error, setError] = useState<string | null>(null);

  const reload = useCallback(async () => {
    try {
      setAccounts(await listAccounts());
    } catch (e) {
      setError(describeError(e, "Não foi possível carregar as contas."));
    }
  }, []);

  useEffect(() => {
    listAccounts()
      .then(setAccounts)
      .catch((e) => setError(describeError(e, "Não foi possível carregar as contas.")));
  }, []);

  if (error) return <main className="empty"><p className="error">{error}</p></main>;
  if (!accounts) return <main className="empty muted">Carregando contas…</main>;
  if (view === "ai") return <AiSettingsPage onBack={() => setView("mail")} />;
  if (accounts.length === 0 || view === "accounts") {
    return (
      <AccountsPage
        accounts={accounts}
        initialEditId={editAccountId}
        onChanged={reload}
        onBack={accounts.length > 0 ? () => setView("mail") : undefined}
      />
    );
  }
  return (
    <MailView
      accounts={accounts}
      onManageAccounts={(editId) => {
        setEditAccountId(editId);
        setView("accounts");
      }}
      onAiSettings={() => setView("ai")}
    />
  );
}

function AccountsPage({
  accounts,
  initialEditId,
  onChanged,
  onBack,
}: {
  accounts: MailAccount[];
  initialEditId?: number;
  onChanged: () => Promise<void>;
  onBack?: () => void;
}) {
  const [editing, setEditing] = useState<MailAccount | "new" | null>(
    accounts.length === 0 ? "new" : (accounts.find((a) => a.id === initialEditId) ?? null),
  );

  async function remove(account: MailAccount) {
    if (!window.confirm(`Remover a conta ${account.email} do MandAI? Os e-mails continuam no servidor.`)) return;
    await deleteAccount(account.id).catch(() => undefined);
    await onChanged();
  }

  return (
    <main className="page">
      {accounts.length === 0 ? (
        <div className="intro">
          <h2>Nenhuma conta de e-mail ainda</h2>
          <p className="muted">Adicione sua primeira conta para ver seus e-mails aqui.</p>
        </div>
      ) : (
        <div className="page-header">
          <h2>Contas de e-mail</h2>
          <span className="spacer" />
          {onBack && (
            <button className="secondary" onClick={onBack}>
              Voltar aos e-mails
            </button>
          )}
          <button onClick={() => setEditing("new")}>Adicionar conta</button>
        </div>
      )}

      {accounts.length > 0 && (
        <ul className="account-list">
          {accounts.map((a) => (
            <li key={a.id} className="card account-row">
              <div>
                <strong>{a.label}</strong>
                {a.readOnly && (
                  <span className="badge readonly-badge" title="O envio não está disponível para esta conta">
                    somente leitura
                  </span>
                )}
                <div className="muted small">
                  {a.email} · {a.imap.host}
                </div>
              </div>
              <span className="spacer" />
              <button className="secondary" onClick={() => setEditing(a)}>
                Editar
              </button>
              <button className="danger" onClick={() => void remove(a)}>
                Remover
              </button>
            </li>
          ))}
        </ul>
      )}

      {editing && (
        <AccountEditor
          key={editing === "new" ? "new" : editing.id}
          account={editing === "new" ? undefined : editing}
          onCancel={accounts.length > 0 ? () => setEditing(null) : undefined}
          onSaved={async () => {
            setEditing(null);
            await onChanged();
          }}
        />
      )}
    </main>
  );
}

function AccountEditor({
  account,
  onSaved,
  onCancel,
}: {
  account?: MailAccount;
  onSaved: () => Promise<void>;
  onCancel?: () => void;
}) {
  const [presets, setPresets] = useState<MailPreset[]>([]);
  const [form, setForm] = useState<AccountForm>(account ? { ...account, password: "" } : EMPTY_FORM);
  const [presetId, setPresetId] = useState<string>(account ? "custom" : "");
  const [testState, setTestState] = useState<{ key: string; result: ConnectionTest } | null>(null);
  const [busy, setBusy] = useState<"test" | "save" | null>(null);
  const [error, setError] = useState<string | null>(null);
  const formKey = JSON.stringify([form.email, form.username, form.password, form.imap, form.smtp]);

  // Mudou algo no formulário: o resultado do teste anterior não vale mais.
  const test = testState?.key === formKey ? testState.result : null;

  const [allowInsecure, setAllowInsecure] = useState(false);

  useEffect(() => {
    getPresets()
      .then(setPresets)
      .catch(() => setPresets([]));
    getMailConfig()
      .then((c) => setAllowInsecure(c.allowInsecure))
      .catch(() => setAllowInsecure(false));
  }, []);

  // "Nenhuma" só aparece quando o servidor aceita (testes); ou se a conta já estiver assim.
  const securityOptions = (Object.keys(SECURITY_LABEL) as Security[]).filter(
    (s) => s !== "none" || allowInsecure || form.imap.security === "none" || form.smtp.security === "none",
  );

  const preset = presets.find((p) => p.id === presetId);

  function applyPreset(id: string) {
    setPresetId(id);
    const p = presets.find((x) => x.id === id);
    if (p) setForm((f) => ({ ...f, imap: { ...p.imap }, smtp: { ...p.smtp } }));
  }

  function onEmailBlur() {
    if (presetId || account) return;
    const domain = form.email.split("@")[1]?.toLowerCase();
    const match = presets.find((p) => domain && p.domains.includes(domain));
    if (match) applyPreset(match.id);
  }

  const set = <K extends keyof AccountForm>(key: K, value: AccountForm[K]) => setForm((f) => ({ ...f, [key]: value }));
  const setServer = (which: "imap" | "smtp", patch: Partial<AccountForm["imap"]>) =>
    setForm((f) => ({ ...f, [which]: { ...f[which], ...patch } }));

  async function runTest() {
    setBusy("test");
    setError(null);
    setTestState(null);
    // Nunca fica em "Testando…": o servidor limita cada parte a ~20 s e a tela desiste logo depois.
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), TEST_ABORT_MS);
    try {
      setTestState({ key: formKey, result: await testAccount(form, account?.id, controller.signal) });
    } catch (e) {
      setError(
        controller.signal.aborted
          ? "O teste demorou mais que o esperado e foi cancelado. Confira os servidores e a internet e tente de novo."
          : describeError(e, "Não foi possível testar a conexão."),
      );
    } finally {
      clearTimeout(timer);
      setBusy(null);
    }
  }

  /** Receber funciona e enviar não: a conta pode ser salva só para leitura, com confirmação explícita. */
  const canSaveReadOnly = test !== null && test.imap.ok && !test.smtp.ok;
  const testFailed = test !== null && !test.ok;

  async function save(e: FormEvent, asReadOnly = false) {
    e.preventDefault();
    setBusy("save");
    setError(null);
    // Salvar sem testar não muda o estado de uma conta já somente leitura; só um teste completo (IMAP e SMTP ok) libera o envio.
    const readOnly = asReadOnly || (account?.readOnly === true && test?.ok !== true);
    try {
      if (account) await updateAccount(account.id, { ...form, readOnly });
      else await createAccount({ ...form, readOnly });
      await onSaved();
    } catch (err) {
      setError(describeError(err, "Não foi possível salvar a conta."));
    } finally {
      setBusy(null);
    }
  }

  return (
    <form className="card account-form" onSubmit={save} aria-label="Conta de e-mail">
      <h3>{account ? `Editar ${account.label}` : "Adicionar conta"}</h3>

      <label>
        Provedor
        <select value={presetId} onChange={(e) => applyPreset(e.target.value)}>
          <option value="">Escolha…</option>
          {presets.map((p) => (
            <option key={p.id} value={p.id}>
              {p.name}
            </option>
          ))}
          <option value="custom">Outro (IMAP/SMTP)</option>
        </select>
      </label>
      {preset && <p className="hint">{preset.hint}</p>}

      <div className="grid2">
        <label>
          E-mail
          <input
            type="email"
            value={form.email}
            onChange={(e) => set("email", e.target.value)}
            onBlur={onEmailBlur}
            required
          />
        </label>
        <label>
          Nome da conta
          <input value={form.label} placeholder="Ex.: Trabalho" onChange={(e) => set("label", e.target.value)} />
        </label>
        <label>
          Usuário
          <input value={form.username} placeholder="Igual ao e-mail" onChange={(e) => set("username", e.target.value)} />
        </label>
        {form.username.trim() && form.email.trim() && form.username.trim().toLowerCase() !== form.email.trim().toLowerCase() && (
          <p className="muted small" role="note">
            O usuário é diferente do e-mail. As mensagens saem com o remetente {form.email.trim()}; alguns servidores
            recusam ou marcam como suspeito um remetente diferente da conta que faz login.
          </p>
        )}
        <label>
          Senha
          <input
            type="password"
            autoComplete="new-password"
            value={form.password}
            placeholder={account ? "Deixe vazio para manter" : ""}
            onChange={(e) => set("password", e.target.value)}
            required={!account}
          />
        </label>
      </div>

      <details open={presetId === "custom" || Boolean(account)}>
        <summary>Servidores</summary>
        {(["imap", "smtp"] as const).map((which) => (
          <fieldset key={which} className="server">
            <legend>{which === "imap" ? "Recebimento (IMAP)" : "Envio (SMTP)"}</legend>
            <label>
              Servidor
              <input
                aria-label={`Servidor ${which.toUpperCase()}`}
                value={form[which].host}
                onChange={(e) => setServer(which, { host: e.target.value })}
                required
              />
            </label>
            <label>
              Porta
              <input
                aria-label={`Porta ${which.toUpperCase()}`}
                type="number"
                min={1}
                max={65535}
                value={form[which].port}
                onChange={(e) => setServer(which, { port: Number(e.target.value) })}
                required
              />
            </label>
            <label>
              Segurança
              <select
                aria-label={`Segurança ${which.toUpperCase()}`}
                value={form[which].security}
                onChange={(e) => setServer(which, { security: e.target.value as Security })}
              >
                {securityOptions.map((s) => (
                  <option key={s} value={s}>
                    {SECURITY_LABEL[s]}
                  </option>
                ))}
              </select>
            </label>
          </fieldset>
        ))}
      </details>

      {test && (
        <div className={`test-result ${test.ok ? "ok" : "fail"}`} role="status">
          <div>Recebimento: {test.imap.ok ? "OK" : `✖ ${test.imap.message}`}</div>
          <div>Envio: {test.smtp.ok ? "OK" : `✖ ${test.smtp.message}`}</div>
        </div>
      )}
      {canSaveReadOnly && (
        <div className="readonly-offer" role="alert">
          <p>
            <strong>O recebimento funciona, mas o envio não.</strong> Você pode salvar esta conta como{" "}
            <strong>somente leitura</strong>: dá para ver e ler os e-mails, mas escrever, responder e encaminhar ficam
            indisponíveis. Depois é possível editar os servidores e testar de novo.
          </p>
          <button
            type="button"
            disabled={busy !== null}
            onClick={(e) => void save(e as unknown as FormEvent, true)}
          >
            Salvar como somente leitura
          </button>
        </div>
      )}
      {test && !test.imap.ok && (
        <p className="muted small" role="note">
          Sem o recebimento (IMAP) funcionando não dá para salvar a conta. Corrija os dados e teste de novo.
        </p>
      )}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}

      <div className="actions">
        {onCancel && (
          <button type="button" className="secondary" onClick={onCancel}>
            Cancelar
          </button>
        )}
        <span className="spacer" />
        <button type="button" className="secondary" onClick={runTest} disabled={busy !== null}>
          {busy === "test" ? "Testando…" : "Testar conexão"}
        </button>
        <button type="submit" disabled={busy !== null || testFailed}>
          {busy === "save" ? "Salvando…" : "Salvar conta"}
        </button>
      </div>
    </form>
  );
}

function MailView({
  accounts,
  onManageAccounts,
  onAiSettings,
}: {
  accounts: MailAccount[];
  onManageAccounts: (editAccountId?: number) => void;
  onAiSettings: () => void;
}) {
  const [accountId, setAccountId] = useState(accounts[0].id);
  const [folder, setFolder] = useState("INBOX");
  const [search, setSearch] = useState("");
  const [query, setQuery] = useState("");
  const [reloads, setReloads] = useState(0);
  const [loadingMore, setLoadingMore] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [open, setOpen] = useState<MessageRef | null>(null);
  const [composing, setComposing] = useState<ComposeRequest | null>(null);
  const [assist, setAssist] = useState(false);
  /** Aviso de conta somente leitura (tentou escrever, responder ou encaminhar). */
  const [readOnlyWarning, setReadOnlyWarning] = useState(false);
  const currentAccount = accounts.find((a) => a.id === accountId) ?? accounts[0];

  /** Abre a escrita, exceto em conta somente leitura: ali mostra o aviso com o caminho para corrigir. */
  function startCompose(request: ComposeRequest) {
    setNotice(null);
    if (accounts.find((a) => a.id === request.accountId)?.readOnly) {
      setReadOnlyWarning(true);
      return;
    }
    setComposing(request);
  }

  // Resultados guardados com a chave do pedido: o que não bate com a chave atual está "carregando".
  const [folderResult, setFolderResult] = useState<{ key: number; folders?: Folder[]; error?: string } | null>(null);
  const listKey = `${accountId}|${folder}|${query}|${reloads}`;
  const [listResult, setListResult] = useState<{ key: string; data?: MessagePage; error?: string } | null>(null);

  useEffect(() => {
    let alive = true;
    listFolders(accountId)
      .then((folders) => alive && setFolderResult({ key: accountId, folders }))
      .catch((e) => alive && setFolderResult({ key: accountId, error: describeError(e, "Não foi possível carregar as pastas.") }));
    return () => {
      alive = false;
    };
  }, [accountId]);

  useEffect(() => {
    let alive = true;
    listMessages(accountId, folder, query)
      .then((data) => alive && setListResult({ key: listKey, data }))
      .catch(
        (e) => alive && setListResult({ key: listKey, error: describeError(e, "Não foi possível carregar os e-mails.") }),
      );
    return () => {
      alive = false;
    };
  }, [accountId, folder, query, listKey]);

  const folders = folderResult?.key === accountId ? (folderResult.folders ?? []) : null;
  const loading = listResult?.key !== listKey;
  const data = listResult?.data ?? null;
  const error = (!loading && listResult?.error) || (folderResult?.key === accountId ? folderResult.error : undefined);

  /** Próxima página por cursor de UID; anexa à lista. Se a pasta mudou no servidor, recomeça. */
  async function loadMore() {
    if (!data || data.nextBefore === null) return;
    const key = listKey;
    setLoadingMore(true);
    try {
      const next = await listMessages(accountId, folder, query, { before: data.nextBefore, uidValidity: data.uidValidity });
      setListResult((cur) =>
        cur?.key === key && cur.data
          ? { key, data: { ...next, total: cur.data.total, messages: [...cur.data.messages, ...next.messages] } }
          : cur,
      );
    } catch (e) {
      if (e instanceof ApiError && e.code === "pasta_mudou") {
        setNotice("A pasta mudou no servidor. A lista foi recarregada.");
        setReloads((n) => n + 1);
      } else {
        setNotice(describeError(e, "Não foi possível carregar mais e-mails."));
      }
    } finally {
      setLoadingMore(false);
    }
  }

  function select(nextFolder: string, nextAccount = accountId) {
    setAccountId(nextAccount);
    setFolder(nextFolder);
    setNotice(null);
    setOpen(null);
    setAssist(false);
    setReadOnlyWarning(false);
  }

  /** Atualiza uma linha da lista sem recarregar (lida/estrela). */
  function patchMessage(uid: number, flags: { seen?: boolean; flagged?: boolean }) {
    setListResult((cur) =>
      cur?.data
        ? {
            ...cur,
            data: { ...cur.data, messages: cur.data.messages.map((m) => (m.uid === uid ? { ...m, ...flags } : m)) },
          }
        : cur,
    );
  }

  function removeMessage(uid: number, message: string) {
    setOpen(null);
    setNotice(message);
    setListResult((cur) =>
      cur?.data
        ? {
            ...cur,
            data: { ...cur.data, total: Math.max(0, cur.data.total - 1), messages: cur.data.messages.filter((m) => m.uid !== uid) },
          }
        : cur,
    );
  }

  return (
    <div className={`mail ${open || composing ? "reading" : ""}`}>
      <aside className="sidebar">
        <button
          className="compose-button"
          onClick={() => startCompose({ accountId, mode: "new" })}
        >
          ✎ Escrever
        </button>
        <button className={`secondary assist-button ${assist ? "active" : ""}`} aria-pressed={assist} onClick={() => setAssist((v) => !v)}>
          ✨ AssistAI
        </button>
        <select
          aria-label="Conta"
          value={accountId}
          onChange={(e) => select("INBOX", Number(e.target.value))}
        >
          {accounts.map((a) => (
            <option key={a.id} value={a.id}>
              {a.label}
              {a.readOnly ? " (somente leitura)" : ""}
            </option>
          ))}
        </select>
        <nav aria-label="Pastas">
          {!folders && <p className="muted small">Carregando pastas…</p>}
          {folders?.map((f) => (
            <button
              key={f.path}
              className={`folder ${f.path === folder ? "active" : ""}`}
              onClick={() => select(f.path)}
            >
              <span>{f.name}</span>
              {f.unseen ? <span className="badge">{f.unseen}</span> : null}
            </button>
          ))}
        </nav>
        <button className="secondary" onClick={() => onManageAccounts()}>
          Gerenciar contas
        </button>
        <button className="secondary" onClick={onAiSettings}>
          Configurar IA
        </button>
      </aside>

      {assist && (
        <AssistAi
          key={accountId}
          accountId={accountId}
          onClose={() => setAssist(false)}
          onOpen={(ref) => {
            setNotice(null);
            setOpen(ref);
          }}
          onOpenSettings={onAiSettings}
        />
      )}

      <section className="list" hidden={assist}>
        <form
          className="search"
          onSubmit={(e) => {
            e.preventDefault();
            setNotice(null);
            setQuery(search.trim());
          }}
        >
          <input
            type="search"
            aria-label="Buscar"
            placeholder="Buscar por assunto ou remetente"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
          <button type="submit" className="secondary">
            Buscar
          </button>
        </form>

        {currentAccount.readOnly && (
          <div className="readonly-banner" role="status">
            Conta somente leitura: o envio não está disponível.
          </div>
        )}
        {readOnlyWarning && currentAccount.readOnly && (
          <div className="readonly-offer" role="alert">
            <p>
              <strong>O envio não está disponível para esta conta.</strong> Ela foi salva como somente leitura porque o
              servidor de envio (SMTP) não respondeu. Edite os servidores e teste a conexão de novo para liberar o envio.
            </p>
            <div className="actions">
              <button type="button" onClick={() => onManageAccounts(currentAccount.id)}>
                Editar servidores e testar de novo
              </button>
              <button type="button" className="secondary" onClick={() => setReadOnlyWarning(false)}>
                Fechar
              </button>
            </div>
          </div>
        )}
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
        {data?.truncated && !loading && (
          <p className="muted small" role="status">
            Resultados truncados: a busca mostra só os mais recentes. Refine os termos para achar mensagens antigas.
          </p>
        )}
        {!error && loading && !data && <p className="muted">Carregando e-mails…</p>}
        {data && data.messages.length === 0 && !loading && (
          <p className="muted">{query ? "Nenhum e-mail encontrado." : "Esta pasta está vazia."}</p>
        )}

        <ul className="messages" aria-busy={loading}>
          {data?.messages.map((m) => (
            <li key={m.uid}>
              <button
                className={`message ${m.seen ? "" : "unread"} ${open?.uid === m.uid ? "selected" : ""}`}
                aria-current={open?.uid === m.uid ? "true" : undefined}
                onClick={() => {
                  setNotice(null);
                  setOpen({ accountId, folder, uid: m.uid, uidValidity: data.uidValidity });
                }}
              >
                <span className="from">{m.from ? m.from.name || m.from.address : "(sem remetente)"}</span>
                <span className="subject">
                  {m.flagged && <span title="Com estrela">★ </span>}
                  {m.subject || "(sem assunto)"}
                </span>
                <span className="meta">
                  {m.hasAttachments && <span title="Tem anexo">📎 </span>}
                  {formatDate(m.date)}
                </span>
              </button>
            </li>
          ))}
        </ul>

        {data && !loading && data.messages.length > 0 && (
          <div className="pager">
            <span className="muted small">
              {data.messages.length} de {data.total}
            </span>
            {data.nextBefore !== null && (
              <button className="secondary" disabled={loadingMore} onClick={() => void loadMore()}>
                {loadingMore ? "Carregando…" : "Carregar mais antigos"}
              </button>
            )}
          </div>
        )}
      </section>

      {composing && (
        <Composer
          key={`${composing.accountId}|${composing.mode}|${composing.original?.uid ?? "novo"}`}
          request={composing}
          onClose={() => setComposing(null)}
          onSent={(message) => {
            setComposing(null);
            setNotice(message);
            setReloads((n) => n + 1);
          }}
          onFolderChanged={() => {
            setComposing(null);
            setOpen(null);
            setNotice("A pasta mudou no servidor. A lista foi recarregada.");
            setReloads((n) => n + 1);
          }}
        />
      )}

      {open && !composing && (
        <Reader
          onCompose={(mode, aiDraft) => startCompose({ accountId: open.accountId, mode, original: open, aiDraft })}
          onOpenAiSettings={onAiSettings}
          key={`${open.accountId}|${open.folder}|${open.uid}`}
          messageRef={open}
          onClose={() => setOpen(null)}
          onFlags={patchMessage}
          onRemoved={removeMessage}
          onFolderChanged={() => {
            setOpen(null);
            setNotice("A pasta mudou no servidor. A lista foi recarregada.");
            setReloads((n) => n + 1);
          }}
        />
      )}
    </div>
  );
}

function formatDate(iso: string | null): string {
  if (!iso) return "";
  const d = new Date(iso);
  const today = new Date();
  if (d.toDateString() === today.toDateString()) {
    return d.toLocaleTimeString("pt-BR", { hour: "2-digit", minute: "2-digit" });
  }
  return d.toLocaleDateString("pt-BR", { day: "2-digit", month: "short" });
}
