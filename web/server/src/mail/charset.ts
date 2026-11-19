import { Joiner, Splitter } from "@zone-eu/mailsplit";
import type { MimeNode, SplitterChunk } from "@zone-eu/mailsplit/lib/types.js";
import { Readable, Transform, type TransformCallback } from "node:stream";
import { pipeline } from "node:stream/promises";

/**
 * Partes de texto sem charset declarado: muitos clientes antigos mandam Latin-1/Windows-1252 sem avisar.
 * Regra (a mesma do app): se os bytes são UTF-8 válido, é UTF-8; senão, windows-1252.
 * O parser padrão assume UTF-8 e troca os acentos por "�", então o charset é decidido antes de analisar.
 */

const UTF8 = new TextDecoder("utf-8", { fatal: true });

export function isValidUtf8(bytes: Uint8Array): boolean {
  try {
    UTF8.decode(bytes);
    return true;
  } catch {
    return false;
  }
}

/** Charset provável de bytes sem charset declarado. */
export function guessCharset(bytes: Uint8Array): "utf-8" | "windows-1252" {
  return isValidUtf8(bytes) ? "utf-8" : "windows-1252";
}

function decodeTransfer(body: Buffer, encoding: string): Buffer {
  if (encoding === "base64") return Buffer.from(body.toString("latin1").replace(/[^A-Za-z0-9+/=]/g, ""), "base64");
  if (encoding === "quoted-printable") {
    const text = body.toString("latin1").replace(/=\r?\n/g, "");
    return Buffer.from(text.replace(/=([0-9A-Fa-f]{2})/g, (_m, hex: string) => String.fromCharCode(parseInt(hex, 16))), "latin1");
  }
  return body;
}

function needsGuess(node: MimeNode): boolean {
  const type = (node.contentType || "text/plain").toString();
  return type.startsWith("text/") && !node.charset && !node.multipart;
}

/** Guarda o corpo das partes de texto sem charset até o fim, decide o charset e grava no cabeçalho. */
class CharsetFixer extends Transform {
  private pending: { node: MimeNode; body: Buffer[] } | null = null;

  constructor() {
    super({ objectMode: true });
  }

  private flushPending(): void {
    if (!this.pending) return;
    const { node, body } = this.pending;
    this.pending = null;
    const raw = Buffer.concat(body);
    const decoded = decodeTransfer(raw, String(node.encoding || "").toLowerCase());
    if (guessCharset(decoded) === "windows-1252") node.setCharset("windows-1252");
    this.push(node);
    if (raw.length > 0) this.push({ node, type: "body", value: raw });
  }

  override _transform(chunk: SplitterChunk, _enc: BufferEncoding, done: TransformCallback): void {
    if (this.pending && chunk.type === "body" && chunk.node === this.pending.node) {
      this.pending.body.push(chunk.value);
      return done();
    }
    this.flushPending();
    if (chunk.type === "node" && needsGuess(chunk)) {
      this.pending = { node: chunk, body: [] };
      return done();
    }
    this.push(chunk);
    done();
  }

  override _flush(done: TransformCallback): void {
    this.flushPending();
    done();
  }
}

/** Devolve a mensagem com `charset=windows-1252` nas partes de texto sem charset que não são UTF-8 válido. */
export async function fixMissingCharsets(source: Buffer): Promise<Buffer> {
  const chunks: Buffer[] = [];
  const joiner = new Joiner();
  joiner.on("data", (chunk: Buffer) => chunks.push(chunk));
  await pipeline(Readable.from([source]), new Splitter(), new CharsetFixer(), joiner);
  return Buffer.concat(chunks);
}
