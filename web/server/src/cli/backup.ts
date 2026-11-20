import Database from "better-sqlite3";
import { createReadStream, createWriteStream, existsSync, mkdirSync, mkdtempSync, readdirSync, renameSync, rmSync, statSync } from "node:fs";
import { join } from "node:path";
import type { Readable, Writable } from "node:stream";
import { pipeline } from "node:stream/promises";
import { pathToFileURL } from "node:url";

/** Confere um arquivo de banco SQLite: abre só leitura, integrity_check e tabela `users` do MandAI Web. */
export function verifyDatabaseFile(file: string): void {
  const db = new Database(file, { readonly: true, fileMustExist: true });
  try {
    const rows = db.pragma("integrity_check") as { integrity_check: string }[];
    if (rows.length !== 1 || rows[0]?.integrity_check !== "ok") {
      throw new Error("integrity_check falhou: o arquivo está corrompido.");
    }
    const t = db.prepare("SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'users'").all();
    if (t.length === 0) throw new Error("o arquivo não parece ser um banco do MandAI Web (sem a tabela users).");
  } finally {
    db.close();
  }
}

/** Cópia consistente com o servidor ligado (API de backup online do SQLite). Confere o resultado. */
export async function backupDatabase(dataDir: string, dest: string): Promise<void> {
  const source = join(dataDir, "mandai.db");
  if (!existsSync(source)) throw new Error(`banco não encontrado em ${source}`);
  const tmp = `${dest}.parcial`;
  const db = new Database(source, { readonly: true, fileMustExist: true });
  try {
    await db.backup(tmp);
  } finally {
    db.close();
  }
  try {
    verifyDatabaseFile(tmp);
  } catch (e) {
    rmSync(tmp, { force: true });
    throw e;
  }
  renameSync(tmp, dest);
}

/** Apaga sobras (`*.novo`, `*.parcial`, `.tmp-*`) de execuções interrompidas com mais de 1 hora. */
export function cleanOrphans(dataDir: string, nowMs = Date.now()): void {
  if (!existsSync(dataDir)) return;
  for (const name of readdirSync(dataDir)) {
    if (!/\.(novo|parcial)$/.test(name) && !name.startsWith(".tmp-mandai-")) continue;
    const full = join(dataDir, name);
    try {
      if (nowMs - statSync(full).mtimeMs > 3600_000) rmSync(full, { recursive: true, force: true });
    } catch {
      // some entre a listagem e a leitura: nada a fazer
    }
  }
}

function stamp(d: Date): string {
  return d.toISOString().replace(/[-:]/g, "").replace(/\..*/, "");
}

/**
 * Troca o banco de `dataDir` pelo arquivo `src` (depois de conferi-lo). O banco atual não é apagado:
 * vira `mandai.db.antes-da-restauracao-<data>`. O servidor precisa estar parado.
 * Devolve o caminho do banco antigo (ou null se não havia).
 */
export async function restoreDatabase(dataDir: string, src: string, now = new Date()): Promise<string | null> {
  verifyDatabaseFile(src);
  const target = join(dataDir, "mandai.db");
  const staged = `${target}.novo`;
  // Copia pela API de backup: gera um arquivo único e consistente (sem depender de -wal/-shm do original).
  const db = new Database(src, { readonly: true });
  try {
    await db.backup(staged);
  } finally {
    db.close();
  }
  verifyDatabaseFile(staged);
  // Sessões abertas no momento do backup não devem voltar a valer: todo mundo entra de novo.
  const st = new Database(staged);
  try {
    st.pragma("foreign_keys = ON");
    st.prepare("DELETE FROM sessions").run();
  } finally {
    st.close();
  }
  // O banco copiado está em modo WAL: abrir para conferir pode ter criado -wal/-shm ao lado; apague-os.
  rmSync(`${staged}-wal`, { force: true });
  rmSync(`${staged}-shm`, { force: true });
  let kept: string | null = null;
  if (existsSync(target)) {
    // Leva para o arquivo principal o que ainda estiver no -wal (se o app caiu sem fechar o banco).
    try {
      const cur = new Database(target, { fileMustExist: true });
      try {
        cur.pragma("wal_checkpoint(TRUNCATE)");
      } finally {
        cur.close();
      }
    } catch {
      // banco atual ilegível: mesmo assim ele é guardado como está, com seus -wal/-shm.
    }
    kept = `${target}.antes-da-restauracao-${stamp(now)}`;
    for (let n = 2; existsSync(kept); n++) kept = `${target}.antes-da-restauracao-${stamp(now)}-${n}`;
    renameSync(target, kept);
    for (const ext of ["-wal", "-shm"]) {
      if (existsSync(`${target}${ext}`)) renameSync(`${target}${ext}`, `${kept}${ext}`);
    }
  }
  renameSync(staged, target);
  return kept;
}

/** Os temporários ficam na pasta de dados (mesmo volume, sem o limite do /tmp em memória do contêiner). */
export async function runCli(
  args: string[],
  dataDir: string,
  stdin: Readable = process.stdin,
  stdout: Writable = process.stdout,
): Promise<number> {
  const [cmd, arg] = args;
  if ((cmd === "backup" || cmd === "restore") && arg) {
    cleanOrphans(dataDir);
  }
  if (cmd === "backup" && arg) {
    if (arg === "-") {
      // Backup na saída padrão (usado pelo backup.sh via docker compose exec).
      const dir = mkdtempSync(join(dataDir, ".tmp-mandai-backup-"));
      try {
        const file = join(dir, "mandai.db");
        await backupDatabase(dataDir, file);
        await pipeline(createReadStream(file), stdout, { end: false });
        await new Promise<void>((resolve) => stdout.write("", () => resolve()));
      } finally {
        rmSync(dir, { recursive: true, force: true });
      }
    } else {
      await backupDatabase(dataDir, arg);
      console.error(`Backup gravado em ${arg}`);
    }
    return 0;
  }
  if (cmd === "restore" && arg) {
    let file = arg;
    let dir: string | null = null;
    if (arg === "-") {
      // Lê o arquivo da entrada padrão para uma pasta temporária no volume de dados.
      mkdirSync(dataDir, { recursive: true });
      dir = mkdtempSync(join(dataDir, ".tmp-mandai-restore-"));
      file = join(dir, "entrada.db");
      await pipeline(stdin, createWriteStream(file));
    }
    try {
      const kept = await restoreDatabase(dataDir, file);
      console.error(kept ? `Restaurado. O banco anterior ficou em ${kept}` : "Restaurado (não havia banco anterior).");
    } finally {
      if (dir) rmSync(dir, { recursive: true, force: true });
    }
    return 0;
  }
  console.error("Uso: backup <arquivo|-> | restore <arquivo|->  (pasta de dados em MANDAI_DATA_DIR)");
  return 2;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  runCli(process.argv.slice(2), process.env.MANDAI_DATA_DIR ?? "./data")
    .then((code) => process.exit(code))
    .catch((e: unknown) => {
      console.error(`Erro: ${e instanceof Error ? e.message : String(e)}`);
      process.exit(1);
    });
}
