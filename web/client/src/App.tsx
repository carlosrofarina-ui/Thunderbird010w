import { useEffect, useState, type FormEvent } from "react";
import { ApiError, getSession, login, logout, type SessionInfo } from "./api";
import { MailHome } from "./Mail";
import { SecurityPanel } from "./Security";

type State = { kind: "loading" } | { kind: "anon" } | { kind: "ready"; session: SessionInfo } | { kind: "error" };

export function App() {
  const [state, setState] = useState<State>({ kind: "loading" });

  useEffect(() => {
    getSession()
      .then((s) => setState(s ? { kind: "ready", session: s } : { kind: "anon" }))
      .catch(() => setState({ kind: "error" }));
  }, []);

  if (state.kind === "loading") return <div className="center muted">Carregando…</div>;
  if (state.kind === "error") return <div className="center">Não foi possível falar com o servidor.</div>;
  if (state.kind === "anon") return <LoginPage onLogin={(s) => setState({ kind: "ready", session: s })} />;
  return <Home session={state.session} onLogout={() => setState({ kind: "anon" })} />;
}

function errorMessage(e: unknown): string {
  if (e instanceof ApiError) {
    if (e.status === 401) return "Usuário ou senha incorretos.";
    if (e.status === 429) {
      const minutes = Math.max(1, Math.ceil((e.retryAfter ?? 60) / 60));
      return `Muitas tentativas. Tente de novo em ${minutes} min.`;
    }
  }
  return "Não foi possível entrar. Tente novamente.";
}

function LoginPage({ onLogin }: { onLogin: (s: SessionInfo) => void }) {
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      onLogin(await login(username, password));
    } catch (err) {
      setError(errorMessage(err));
      setPassword("");
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="center">
      <form className="card login" onSubmit={submit}>
        <h1>
          MandAI <span className="sparkle">✨</span>
        </h1>
        <p className="muted">Entre para acessar seus e-mails</p>
        <label>
          Usuário
          <input autoComplete="username" value={username} onChange={(e) => setUsername(e.target.value)} required />
        </label>
        <label>
          Senha
          <input
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
          />
        </label>
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
        <button type="submit" disabled={busy}>
          {busy ? "Entrando…" : "Entrar"}
        </button>
      </form>
    </main>
  );
}

function Home({ session, onLogout }: { session: SessionInfo; onLogout: () => void }) {
  const [showSecurity, setShowSecurity] = useState(false);
  async function doLogout() {
    await logout().catch(() => undefined);
    onLogout();
  }

  return (
    <div className="layout">
      <header className="topbar">
        <strong>
          MandAI <span className="sparkle">✨</span>
        </strong>
        <span className="spacer" />
        <span className="muted">{session.user.username}</span>
        <button className="secondary" onClick={() => setShowSecurity(true)}>
          Segurança
        </button>
        <button className="secondary" onClick={doLogout}>
          Sair
        </button>
      </header>
      <MailHome />
      {showSecurity && <SecurityPanel session={session} onClose={() => setShowSecurity(false)} onSignedOut={onLogout} />}
    </div>
  );
}
