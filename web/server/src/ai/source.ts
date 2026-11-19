import type { ImapFlow } from "imapflow";
import { parsedCacheKey, type ParsedCache } from "../mail/cache.js";
import { MailError, type Address } from "../mail/client.js";
import {
  isoDate,
  loadMessage,
  parseMessage,
  withFolder,
  type CacheSlot,
  type MessageRef,
  type ParsedMessage,
} from "../mail/read.js";

/** O que a IA recebe de uma mensagem: cabeçalhos básicos e o texto (o do HTML já convertido pelo mailparser). */
export interface MessageForAi {
  subject: string;
  from: string;
  date: string | null;
  text: string;
}

export interface DigestSource extends MessageForAi {
  uid: number;
}

export interface UnreadDigestSources {
  uidValidity: string;
  /** Total de não lidos na pasta (o resumo cobre só os mais recentes). */
  totalUnread: number;
  messages: DigestSource[];
}

/** Mensagens acima disso entram só com cabeçalhos (o resumo dos não lidos não baixa e-mails enormes). */
const MAX_DIGEST_FETCH_BYTES = 2 * 1024 * 1024;

function fromLabel(from: Address | null): string {
  if (!from) return "";
  return from.name ? `${from.name} <${from.address}>` : from.address;
}

/** Texto da mensagem para a IA. Mensagem grande demais (não analisada) é recusada, não enviada pela metade. */
export async function readMessageForAi(client: ImapFlow, ref: MessageRef, slot?: CacheSlot): Promise<MessageForAi> {
  return withFolder(client, ref, true, async () => {
    const { parsed } = await loadMessage(client, ref, slot);
    if (!parsed) throw new MailError("original_grande", "Este e-mail é grande demais para a IA ler.");
    return { subject: parsed.subject, from: fromLabel(parsed.from), date: parsed.date, text: parsed.text };
  });
}

/** Os `count` não lidos mais recentes da pasta, só leitura (BODY.PEEK: nada vira "lido"). Mais novo primeiro. */
export async function readUnreadForDigest(
  client: ImapFlow,
  folder: string,
  count: number,
  accountId: number,
  cache?: ParsedCache,
): Promise<UnreadDigestSources> {
  const lock = await client.getMailboxLock(folder, { readOnly: true });
  try {
    const mailbox = client.mailbox;
    if (!mailbox) throw new MailError("falha_servidor", "Não foi possível abrir a pasta.");
    const uidValidity = String(mailbox.uidValidity);
    const found = (await client.search({ seen: false, deleted: false }, { uid: true })) || [];
    const newest = [...found].sort((a, b) => b - a).slice(0, count);
    const messages: DigestSource[] = [];
    for (const uid of newest) {
      const meta = await client.fetchOne(String(uid), { uid: true, size: true, envelope: true }, { uid: true });
      if (!meta) continue;
      const envFrom = meta.envelope?.from?.[0];
      let parsed: ParsedMessage | undefined;
      const key = parsedCacheKey(accountId, folder, uidValidity, uid);
      if ((meta.size ?? 0) <= MAX_DIGEST_FETCH_BYTES) {
        parsed = cache?.get(key);
        if (!parsed) {
          const full = await client.fetchOne(String(uid), { uid: true, source: true }, { uid: true });
          if (full && full.source) {
            try {
              parsed = await parseMessage(full.source);
              cache?.set(key, parsed);
            } catch {
              parsed = undefined;
            }
          }
        }
      }
      messages.push({
        uid,
        subject: parsed?.subject ?? meta.envelope?.subject ?? "",
        from: parsed ? fromLabel(parsed.from) : fromLabel(envFrom ? { name: envFrom.name ?? "", address: envFrom.address ?? "" } : null),
        date: parsed?.date ?? isoDate(meta.envelope?.date),
        text: parsed?.text ?? "",
      });
    }
    return { uidValidity, totalUnread: found.length, messages };
  } finally {
    lock.release();
  }
}
