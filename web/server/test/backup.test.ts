import Database from "better-sqlite3";
import { execFileSync } from "node:child_process";
import { chmodSync, existsSync, mkdirSync, mkdtempSync, readdirSync, rmSync, utimesSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { PassThrough } from "node:stream";
import { fileURLToPath } from "node:url";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { backupDatabase, cleanOrphans, restoreDatabase, runCli, verifyDatabaseFile } from "../src/cli/backup.js";
import { openDatabase } from "../src/db.js";

let dir: string;
beforeEach(() => {
  dir = mkdtempSync(join(tmpdir(), "mandai-bkp-test-"));
});
afterEach(() => rmSync(dir, { recursive: true, force: true }));

function seed(dataDir: string, name: string): void {
  const db = openDatabase(dataDir);
  db.prepare("INSERT INTO users (username, password_hash, is_admin, created_at) VALUES (?, 'h', 1, 1)").run(name);
  db.close();
}
function users(dataDir: string): string[] {
  const db = new Database(join(dataDir, "mandai.db"), { readonly: true });
  const rows = (db.prepare("SELECT username FROM users ORDER BY id").all() as { username: string }[]).map((r) => r.username);
  db.close();
  return rows;
}

describe("backup e restauração do SQLite", () => {
  it("faz backup consistente com o banco aberto (WAL) e restaura", async () => {
    const data = join(dir, "data");
    seed(data, "ana");
    const live = openDatabase(data); // servidor "ligado": conexão aberta em WAL
    live.prepare("INSERT INTO users (username, password_hash, is_admin, created_at) VALUES ('bia', 'h', 0, 2)").run();

    const file = join(dir, "bkp.db");
    await backupDatabase(data, file);
    verifyDatabaseFile(file);
    expect(readdirSync(dir).some((n) => n.endsWith(".parcial"))).toBe(false);
    live.prepare("INSERT INTO users (username, password_hash, is_admin, created_at) VALUES ('cleo', 'h', 0, 3)").run();
    live.close();
    expect(users(data)).toEqual(["ana", "bia", "cleo"]);

    const kept = await restoreDatabase(data, file, new Date("2026-11-20T10:00:00Z"));
    expect(users(data)).toEqual(["ana", "bia"]);
    expect(kept).toContain("antes-da-restauracao-20261120T100000");
    expect(users(dir + "/data").length).toBe(2);
    const old = new Database(kept as string, { readonly: true });
    expect((old.prepare("SELECT count(*) AS n FROM users").get() as { n: number }).n).toBe(3);
    old.close();
  });

  it("restaura em pasta vazia (sem banco anterior)", async () => {
    const a = join(dir, "a");
    seed(a, "ana");
    const file = join(dir, "b.db");
    await backupDatabase(a, file);
    const b = join(dir, "b");
    openDatabase(b).close();
    rmSync(join(b, "mandai.db"));
    rmSync(join(b, "mandai.db-wal"), { force: true });
    rmSync(join(b, "mandai.db-shm"), { force: true });
    expect(await restoreDatabase(b, file)).toBeNull();
    expect(users(b)).toEqual(["ana"]);
  });

  it("recusa arquivo corrompido, que não é do MandAI, e não toca no banco atual", async () => {
    const data = join(dir, "data");
    seed(data, "ana");
    const lixo = join(dir, "lixo.db");
    writeFileSync(lixo, "isto não é um banco sqlite, só texto ".repeat(50));
    await expect(restoreDatabase(data, lixo)).rejects.toThrow();

    const outro = join(dir, "outro.db");
    const o = new Database(outro);
    o.exec("CREATE TABLE x (a)");
    o.close();
    await expect(restoreDatabase(data, outro)).rejects.toThrow(/MandAI/);
    expect(users(data)).toEqual(["ana"]);
    expect(readdirSync(data).filter((n) => n.includes("antes") || n.endsWith(".novo"))).toEqual([]);
  });

  it("backup sem banco falha com mensagem clara", async () => {
    await expect(backupDatabase(join(dir, "vazio"), join(dir, "x.db"))).rejects.toThrow(/não encontrado/);
  });

  it("leva o -wal pendente do banco atual junto na cópia antiga (checkpoint)", async () => {
    const data = join(dir, "data");
    seed(data, "ana");
    const file = join(dir, "b.db");
    await backupDatabase(data, file);
    // Banco "atual" com escrita só no -wal (conexão deixada aberta, como num app que caiu).
    const live = openDatabase(data);
    live.pragma("wal_autocheckpoint = 0");
    live.prepare("INSERT INTO users (username, password_hash, is_admin, created_at) VALUES ('dora', 'h', 0, 9)").run();
    const kept = (await restoreDatabase(data, file)) as string;
    live.close();
    const old = new Database(kept, { readonly: true });
    expect((old.prepare("SELECT username FROM users ORDER BY id").all() as { username: string }[]).map((r) => r.username)).toEqual(["ana", "dora"]);
    old.close();
    expect(users(data)).toEqual(["ana"]);
    expect(readdirSync(data).filter((n) => n.includes(".novo"))).toEqual([]);
  });

  it("restaurar apaga as sessões abertas", async () => {
    const data = join(dir, "data");
    seed(data, "ana");
    const db = openDatabase(data);
    db.prepare("INSERT INTO sessions (id_hash, user_id, csrf_token, created_at, expires_at) VALUES ('h1', 1, 'c', 1, 99999999999)").run();
    db.close();
    const file = join(dir, "b.db");
    await backupDatabase(data, file);
    await restoreDatabase(data, file);
    const r = new Database(join(data, "mandai.db"), { readonly: true });
    expect((r.prepare("SELECT count(*) AS n FROM sessions").get() as { n: number }).n).toBe(0);
    r.close();
  });

  it("limpa sobras antigas (.novo, .parcial, .tmp-mandai-*) e preserva as recentes", () => {
    const data = join(dir, "data");
    mkdirSync(join(data, ".tmp-mandai-backup-x"), { recursive: true });
    writeFileSync(join(data, "mandai.db.novo"), "x");
    writeFileSync(join(data, "recente.parcial"), "x");
    writeFileSync(join(data, "mandai.db"), "x");
    const old = new Date(Date.now() - 2 * 3600_000);
    utimesSync(join(data, ".tmp-mandai-backup-x"), old, old);
    utimesSync(join(data, "mandai.db.novo"), old, old);
    cleanOrphans(data);
    expect(readdirSync(data).sort()).toEqual(["mandai.db", "recente.parcial"]);
  });

  it("CLI: backup para a saída padrão e restore pela entrada padrão, sem sobras", async () => {
    const data = join(dir, "data");
    seed(data, "ana");
    const out = new PassThrough();
    const chunks: Buffer[] = [];
    out.on("data", (c: Buffer) => chunks.push(c));
    expect(await runCli(["backup", "-"], data, undefined, out)).toBe(0);
    const bytes = Buffer.concat(chunks);
    expect(bytes.subarray(0, 15).toString()).toBe("SQLite format 3");
    expect(readdirSync(data).filter((n) => n.startsWith(".tmp"))).toEqual([]);

    const other = join(dir, "other");
    mkdirSync(other);
    const input = new PassThrough();
    input.end(bytes);
    expect(await runCli(["restore", "-"], other, input)).toBe(0);
    expect(users(other)).toEqual(["ana"]);
    expect(readdirSync(other).filter((n) => n.startsWith(".tmp") || n.endsWith(".novo"))).toEqual([]);
    expect(await runCli(["x"], data)).toBe(2);
  });
});

// backup.sh com um "docker" falso que executa o CLI de verdade (tsx) sobre um banco temporário.
describe("scripts/backup.sh", () => {
  const root = fileURLToPath(new URL("../..", import.meta.url));
  it("cria a pasta, resolve caminho relativo, grava .db.gz conferido e aplica a retenção", () => {
    const data = join(dir, "data");
    seed(data, "ana");
    const bin = join(dir, "bin");
    mkdirSync(bin);
    writeFileSync(
      join(bin, "docker"),
      `#!/usr/bin/env bash
# docker compose exec -T mandai node dist/server/cli/backup.js backup -
shift 6
exec "${root}/node_modules/.bin/tsx" "${root}/server/src/cli/backup.ts" "$@"
`,
    );
    chmodSync(join(bin, "docker"), 0o755);
    const env = { ...process.env, PATH: `${bin}:${process.env.PATH ?? ""}`, MANDAI_DATA_DIR: data };
    const work = join(dir, "work");
    mkdirSync(work);
    const velho = join(work, "dest", "mandai-20200101T000000Z.db.gz");
    mkdirSync(join(work, "dest"));
    writeFileSync(velho, "x");
    const old = new Date(Date.now() - 30 * 86400_000);
    utimesSync(velho, old, old);
    const outp = execFileSync("bash", [join(root, "scripts/backup.sh"), "dest", "14"], { cwd: work, env, encoding: "utf8" });
    expect(outp).toContain("backup ok");
    const files = readdirSync(join(work, "dest"));
    expect(files.length).toBe(1);
    expect(existsSync(velho)).toBe(false);
    expect(execFileSync("bash", ["-c", `gzip -dc "${join(work, "dest", files[0] as string)}" | head -c 15`], { encoding: "utf8" })).toBe("SQLite format 3");
    // pasta padrão (web/backups) não existe no repositório limpo: não é testada para não sujar a árvore.
  });
});
