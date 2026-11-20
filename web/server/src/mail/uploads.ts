import { randomBytes } from "node:crypto";
import { mkdtempSync, readdirSync, rmSync, statSync } from "node:fs";
import { createWriteStream } from "node:fs";
import { unlink } from "node:fs/promises";
import { Transform, type Readable } from "node:stream";
import { pipeline } from "node:stream/promises";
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
/** Teto global de anexos temporários (todos os usuários): cabe com folga no tmpfs de 256 MB do compose. */
export const MAX_UPLOAD_TOTAL_BYTES = 200 * 1024 * 1024;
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
  /** Reservado e ainda sendo gravado: conta na cota, mas não pode ser usado. */
  pending: boolean;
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
    private readonly limits: {
      maxBytesPerUser: number;
      maxFilesPerUser: number;
      ttlMs: number;
      maxTotalBytes?: number;
    } = {
      maxBytesPerUser: MAX_UPLOAD_BYTES,
      maxFilesPerUser: MAX_UPLOADS_PER_USER,
      ttlMs: UPLOAD_TTL_MS,
      maxTotalBytes: MAX_UPLOAD_TOTAL_BYTES,
    },
  ) {
    removeStaleUploadDirs(this.limits.ttlMs);
    this.dir = mkdtempSync(join(tmpdir(), "mandai-anexos-"));
    this.timer = setInterval(() => void this.sweep(), 10 * 60 * 1000);
    this.timer.unref();
  }

  private userEntries(userId: number): Entry[] {
    return [...this.entries.values()].filter((e) => e.userId === userId);
  }

  /**
   * Reserva espaço (síncrono, antes de qualquer await: pedidos simultâneos não furam a cota) e grava o fluxo no
   * arquivo, contando os bytes. Em qualquer falha a reserva é desfeita e o arquivo apagado.
   */
  async addStream(
    userId: number,
    filename: string,
    contentType: string,
    declaredSize: number,
    stream: Readable,
  ): Promise<UploadInfo> {
    if (!Number.isInteger(declaredSize) || declaredSize <= 0) throw new UploadError("anexo_vazio", "O arquivo está vazio.", 400);
    const mine = this.userEntries(userId);
    if (mine.length >= this.limits.maxFilesPerUser) {
      throw new UploadError("muitos_anexos", "Muitos anexos pendentes. Envie ou descarte a mensagem atual.", 413);
    }
    const used = mine.reduce((sum, e) => sum + e.size, 0);
    if (used + declaredSize > this.limits.maxBytesPerUser) {
      throw new UploadError("anexos_grandes", "Os anexos passam de 20 MB no total.", 413);
    }
    const total = [...this.entries.values()].reduce((sum, e) => sum + e.size, 0);
    if (total + declaredSize > (this.limits.maxTotalBytes ?? MAX_UPLOAD_TOTAL_BYTES)) {
      throw new UploadError("servidor_cheio", "O servidor está com muitos anexos pendentes. Tente de novo em alguns minutos.", 429);
    }
    const id = randomBytes(16).toString("hex");
    const path = join(this.dir, id);
    const entry: Entry = {
      id,
      userId,
      path,
      filename: safeFilename(filename) || "anexo",
      contentType: safeContentType(contentType),
      size: declaredSize,
      createdAt: this.now(),
      pending: true,
    };
    this.entries.set(id, entry);
    let written = 0;
    const counter = new Transform({
      transform(chunk: Buffer, _enc, done) {
        written += chunk.length;
        if (written > declaredSize) done(new UploadError("tamanho_divergente", "O arquivo é maior que o informado.", 400));
        else done(null, chunk);
      },
    });
    try {
      await pipeline(stream, counter, createWriteStream(path, { mode: 0o600 }));
      if (written === 0) throw new UploadError("anexo_vazio", "O arquivo está vazio.", 400);
    } catch (err) {
      this.entries.delete(id);
      await unlink(path).catch(() => undefined);
      if (err instanceof UploadError) throw err;
      throw new UploadError("falha_upload", "Não foi possível receber o arquivo.", 400);
    }
    entry.size = written;
    entry.pending = false;
    void this.sweep();
    return { id, filename: entry.filename, contentType: entry.contentType, size: written };
  }

  /** Bytes ainda livres na cota do usuário (para recusar cedo pelo Content-Length). */
  remaining(userId: number): number {
    return this.limits.maxBytesPerUser - this.userEntries(userId).reduce((sum, e) => sum + e.size, 0);
  }

  /** Anexos do usuário pelos ids; outro usuário (ou id expirado) = null. */
  resolve(userId: number, ids: string[]): (UploadInfo & { path: string })[] | null {
    const out: (UploadInfo & { path: string })[] = [];
    for (const id of ids) {
      const e = this.entries.get(id);
      if (!e || e.pending || e.userId !== userId || this.now() - e.createdAt > this.limits.ttlMs) return null;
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
      if (!e.pending && t - e.createdAt > this.limits.ttlMs) {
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

/**
 * Pastas de anexos deixadas por um processo que morreu sem fechar (queda de energia, kill -9). Só apaga as mais
 * velhas que o dobro do prazo de validade, para nunca tocar na pasta de outro processo em uso.
 */
export function removeStaleUploadDirs(ttlMs: number, base = tmpdir(), now = Date.now()): number {
  let removed = 0;
  try {
    for (const name of readdirSync(base)) {
      if (!name.startsWith("mandai-anexos-")) continue;
      const path = join(base, name);
      try {
        if (now - statSync(path).mtimeMs > ttlMs * 2) {
          rmSync(path, { recursive: true, force: true });
          removed++;
        }
      } catch {
        // some entre a listagem e a leitura: nada a fazer
      }
    }
  } catch {
    // tmpdir ilegível: o mkdtemp logo abaixo vai falhar com a mensagem certa
  }
  return removed;
}
