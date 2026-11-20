import Database from "better-sqlite3";
import { mkdtempSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { backupDatabase, restoreDatabase, verifyDatabaseFile } from "../src/cli/backup.js";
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
});
