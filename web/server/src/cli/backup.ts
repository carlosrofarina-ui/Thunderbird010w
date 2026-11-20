import Database from "better-sqlite3";
import { createReadStream, createWriteStream, existsSync, mkdtempSync, renameSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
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
  // O banco copiado está em modo WAL: abrir para conferir pode ter criado -wal/-shm ao lado; apague-os.
  rmSync(`${staged}-wal`, { force: true });
  rmSync(`${staged}-shm`, { force: true });
  let kept: string | null = null;
  if (existsSync(target)) {
    kept = `${target}.antes-da-restauracao-${stamp(now)}`;
    for (let n = 2; existsSync(kept); n++) kept = `${target}.antes-da-restauracao-${stamp(now)}-${n}`;
    renameSync(target, kept);
  }
  rmSync(`${target}-wal`, { force: true });
  rmSync(`${target}-shm`, { force: true });
  renameSync(staged, target);
  return kept;
}

async function main(): Promise<void> {
  const [cmd, arg] = process.argv.slice(2);
  const dataDir = process.env.MANDAI_DATA_DIR ?? "./data";
  if (cmd === "backup" && arg) {
    if (arg === "-") {
      // Backup na saída padrão (usado pelo backup.sh via docker compose exec).
      const dir = mkdtempSync(join(tmpdir(), "mandai-backup-"));
      const file = join(dir, "mandai.db");
      try {
        await backupDatabase(dataDir, file);
        await pipeline(createReadStream(file), process.stdout);
      } finally {
        rmSync(dir, { recursive: true, force: true });
      }
    } else {
      await backupDatabase(dataDir, arg);
      console.error(`Backup gravado em ${arg}`);
    }
    return;
  }
  if (cmd === "restore" && arg) {
    let file = arg;
    let dir: string | null = null;
    if (arg === "-") {
      // Lê o arquivo da entrada padrão para uma pasta temporária.
      dir = mkdtempSync(join(tmpdir(), "mandai-restore-"));
      file = join(dir, "entrada.db");
      await pipeline(process.stdin, createWriteStream(file));
    }
    try {
      const kept = await restoreDatabase(dataDir, file);
      console.error(kept ? `Restaurado. O banco anterior ficou em ${kept}` : "Restaurado (não havia banco anterior).");
    } finally {
      if (dir) rmSync(dir, { recursive: true, force: true });
    }
    return;
  }
  console.error("Uso: backup <arquivo|-> | restore <arquivo|->  (pasta de dados em MANDAI_DATA_DIR)");
  process.exit(2);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  main().catch((e: unknown) => {
    console.error(`Erro: ${e instanceof Error ? e.message : String(e)}`);
    process.exit(1);
  });
}
