import { useCallback, useEffect, useState, type FormEvent } from "react";
import {
  ApiError,
  changePassword,
  createUser,
  listAudit,
  listSessions,
  listUsers,
  removeUser,
  revokeAllSessions,
  revokeSession,
  type AuditItem,
  type SessionInfo,
  type SessionItem,
  type UserItem,
} from "./api";

const EVENTS: Record<string, string> = {
  login_ok: "Login",
  login_fail: "Falha de login",
  lockout: "Bloqueio por tentativas",
  logout: "Saída",
  logout_all: "Saída de todas as sessões",
  session_revoked: "Sessão encerrada",
  password_change: "Troca de senha",
  user_add: "Usuário criado",
  user_remove: "Usuário removido",
  mail_account_add: "Conta de e-mail adicionada",
  mail_account_remove: "Conta de e-mail removida",
  ai_key_set: "Chave de IA salva",
  ai_key_removed: "Chave de IA removida",
  mail_send: "E-mail enviado",
};

const when = (ms: number) => new Date(ms).toLocaleString("pt-BR");

function message(e: unknown, fallback: string): string {
  if (e instanceof ApiError) {
    if (e.serverMessage) return e.serverMessage;
    if (e.status === 429) return "Muitas tentativas. Aguarde alguns minutos.";
  }
  return fallback;
}

export function SecurityPanel({
  session,
  onClose,
  onSignedOut,
}: {
  session: SessionInfo;
  onClose: () => void;
  onSignedOut: () => void;
}) {
  return (
    <div className="sec-overlay" role="dialog" aria-modal="true" aria-label="Segurança">
      <div className="card sec-panel">
        <div className="sec-row">
          <h2>Segurança</h2>
          <button className="secondary" onClick={onClose}>
            Fechar
          </button>
        </div>
        <PasswordForm />
        <Sessions onSignedOut={onSignedOut} />
        {session.user.isAdmin && <Users />}
        {session.user.isAdmin && <Audit />}
      </div>
    </div>
  );
}

function PasswordForm() {
  const [current, setCurrent] = useState("");
  const [next, setNext] = useState("");
  const [status, setStatus] = useState<{ ok: boolean; text: string } | null>(null);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setStatus(null);
    try {
      await changePassword(current, next);
      setCurrent("");
      setNext("");
      setStatus({ ok: true, text: "Senha trocada. As outras sessões foram encerradas." });
    } catch (err) {
      setStatus({ ok: false, text: message(err, "Não foi possível trocar a senha.") });
    }
  }

  return (
    <form onSubmit={submit} aria-label="Trocar senha">
      <h3>Trocar senha</h3>
      <label>
        Senha atual
        <input type="password" autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} required />
      </label>
      <label>
        Nova senha (mínimo 12 caracteres)
        <input type="password" autoComplete="new-password" value={next} onChange={(e) => setNext(e.target.value)} required />
      </label>
      {status && (
        <p className={status.ok ? "sec-ok" : "error"} role="alert">
          {status.text}
        </p>
      )}
      <button type="submit">Trocar senha</button>
    </form>
  );
}

function Sessions({ onSignedOut }: { onSignedOut: () => void }) {
  const [items, setItems] = useState<SessionItem[] | null>(null);
  const load = useCallback(() => {
    listSessions()
      .then((r) => setItems(r.sessions))
      .catch(() => setItems([]));
  }, []);
  useEffect(load, [load]);

  async function revokeAll() {
    await revokeAllSessions().catch(() => undefined);
    onSignedOut();
  }

  return (
    <section>
      <h3>Sessões abertas</h3>
      {(items ?? []).map((s) => (
        <div className="sec-row" key={s.id}>
          <span>
            {s.current ? "Esta sessão" : "Outro dispositivo"} · {s.ip || "IP desconhecido"} · último uso {when(s.lastSeen)}
            <br />
            <span className="muted">{s.userAgent || "navegador desconhecido"}</span>
          </span>
          {!s.current && (
            <button
              className="secondary"
              onClick={() =>
                void revokeSession(s.id)
                  .catch(() => undefined)
                  .then(load)
              }
            >
              Encerrar
            </button>
          )}
        </div>
      ))}
      <button className="danger" onClick={() => void revokeAll()}>
        Sair de todas as sessões
      </button>
    </section>
  );
}

function Users() {
  const [users, setUsers] = useState<UserItem[]>([]);
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [isAdmin, setIsAdmin] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const load = useCallback(() => {
    listUsers()
      .then((r) => setUsers(r.users))
      .catch(() => setUsers([]));
  }, []);
  useEffect(load, [load]);

  async function add(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      await createUser(username, password, isAdmin);
      setUsername("");
      setPassword("");
      setIsAdmin(false);
      load();
    } catch (err) {
      setError(message(err, "Não foi possível criar o usuário."));
    }
  }

  return (
    <section>
      <h3>Usuários</h3>
      {users.map((u) => (
        <div className="sec-row" key={u.id}>
          <span>
            {u.username} {u.isAdmin && <span className="muted">(administrador)</span>}
          </span>
          <button
            className="secondary"
            onClick={() =>
              void removeUser(u.id)
                .catch((err: unknown) => setError(message(err, "Não foi possível remover.")))
                .then(load)
            }
          >
            Remover
          </button>
        </div>
      ))}
      <form onSubmit={add} aria-label="Novo usuário">
        <label>
          Novo usuário
          <input value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="off" required />
        </label>
        <label>
          Senha inicial (mínimo 12 caracteres)
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="new-password" required />
        </label>
        <label>
          <input type="checkbox" checked={isAdmin} onChange={(e) => setIsAdmin(e.target.checked)} /> Administrador
        </label>
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
        <button type="submit">Criar usuário</button>
      </form>
    </section>
  );
}

function Audit() {
  const [entries, setEntries] = useState<AuditItem[]>([]);
  useEffect(() => {
    listAudit()
      .then((r) => setEntries(r.entries))
      .catch(() => setEntries([]));
  }, []);
  return (
    <section>
      <h3>Registro de segurança (90 dias)</h3>
      {entries.map((e) => (
        <div className="sec-row" key={e.id}>
          <span>
            {EVENTS[e.event] ?? e.event}
            {e.username ? ` · ${e.username}` : ""}
            {e.detail ? ` · ${e.detail}` : ""}
          </span>
          <span className="muted">
            {when(e.ts)} · {e.ip ?? ""}
          </span>
        </div>
      ))}
    </section>
  );
}
