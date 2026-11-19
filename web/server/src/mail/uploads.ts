import { randomBytes } from "node:crypto";
import { mkdtempSync, rmSync } from "node:fs";
import { unlink, writeFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { safeFilename } from "./read.js";

/**
 * Anexos enviados pela tela antes do envio. Ficam em arquivos temporários (nunca no banco), presos ao
 * usuário que enviou, com limite de tamanho por usuário e prazo de validade. São apagados depois do envio,
 * ao descartar, ao expirar ou quando o servidor fecha.
 */

export const MAX_UPLOAD_BYTES = 20 * 1024 * 1024;
export const MAX_UPLOADS_PER_USER = 20;
export const UPLOAD_TTL_MS = 2 * 60 * 60 * 1000;

export interface UploadInfo {
  id: string;
  filename: string;
  contentType: string;
  size: number;
}

interface Entry extends UploadInfo {
  userId: number;
  path: string;
  createdAt: number;
}

const CONTENT_TYPE_RE = /^[a-z0-9][a-z0-9!#$&^_.+-]{0,63}\/[a-z0-9][a-z0-9!#$&^_.+-]{0,127}$/;

export function safeContentType(value: unknown): string {
  const v = typeof value === "string" ? value.trim().toLowerCase() : "";
  return CONTENT_TYPE_RE.test(v) ? v : "application/octet-stream";
}

export class UploadError extends Error {
  constructor(
    public readonly code: string,
    public readonly userMessage: string,
    public readonly status: number,
  ) {
    super(code);
  }
}

export class UploadStore {
  private readonly dir: string;
  private readonly entries = new Map<string, Entry>();
  private readonly timer: NodeJS.Timeout;

  constructor(
    private readonly now: () => number = Date.now,
    private readonly limits = { maxBytesPerUser: MAX_UPLOAD_BYTES, maxFilesPerUser: MAX_UPLOADS_PER_USER, ttlMs: UPLOAD_TTL_MS },
  ) {
    this.dir = mkdtempSync(join(tmpdir(), "mandai-anexos-"));
    this.timer = setInterval(() => void this.sweep(), 10 * 60 * 1000);
    this.timer.unref();
  }

  private userEntries(userId: number): Entry[] {
    return [...this.entries.values()].filter((e) => e.userId === userId);
  }

  async add(userId: number, filename: string, contentType: string, content: Buffer): Promise<UploadInfo> {
    await this.sweep();
    if (content.length === 0) throw new UploadError("anexo_vazio", "O arquivo está vazio.", 400);
    const mine = this.userEntries(userId);
    if (mine.length >= this.limits.maxFilesPerUser) {
      throw new UploadError("muitos_anexos", "Muitos anexos pendentes. Envie ou descarte a mensagem atual.", 413);
    }
    const used = mine.reduce((sum, e) => sum + e.size, 0);
    if (used + content.length > this.limits.maxBytesPerUser) {
      throw new UploadError("anexos_grandes", "Os anexos passam de 20 MB no total.", 413);
    }
    const id = randomBytes(16).toString("hex");
    const path = join(this.dir, id);
    await writeFile(path, content, { mode: 0o600 });
    const entry: Entry = {
      id,
      userId,
      path,
      filename: safeFilename(filename) || "anexo",
      contentType: safeContentType(contentType),
      size: content.length,
      createdAt: this.now(),
    };
    this.entries.set(id, entry);
    return { id, filename: entry.filename, contentType: entry.contentType, size: entry.size };
  }

  /** Anexos do usuário pelos ids; outro usuário (ou id expirado) = null. */
  resolve(userId: number, ids: string[]): (UploadInfo & { path: string })[] | null {
    const out: (UploadInfo & { path: string })[] = [];
    for (const id of ids) {
      const e = this.entries.get(id);
      if (!e || e.userId !== userId || this.now() - e.createdAt > this.limits.ttlMs) return null;
      out.push({ id: e.id, filename: e.filename, contentType: e.contentType, size: e.size, path: e.path });
    }
    return out;
  }

  async remove(userId: number, id: string): Promise<boolean> {
    const e = this.entries.get(id);
    if (!e || e.userId !== userId) return false;
    this.entries.delete(id);
    await unlink(e.path).catch(() => undefined);
    return true;
  }

  async sweep(): Promise<void> {
    const t = this.now();
    for (const e of [...this.entries.values()]) {
      if (t - e.createdAt > this.limits.ttlMs) {
        this.entries.delete(e.id);
        await unlink(e.path).catch(() => undefined);
      }
    }
  }

  close(): void {
    clearInterval(this.timer);
    this.entries.clear();
    rmSync(this.dir, { recursive: true, force: true });
  }
}
