import { lookup } from "node:dns/promises";
import { BlockList, isIP } from "node:net";

/**
 * Proteção contra SSRF: o servidor só conecta em hosts de e-mail públicos.
 * O nome é resolvido uma vez e a conexão é feita no IP verificado (evita "DNS rebinding");
 * o nome original segue como SNI para a validação do certificado TLS.
 */

export type Resolver = (host: string) => Promise<string[]>;

export const defaultResolver: Resolver = async (host) => {
  const results = await lookup(host, { all: true, verbatim: true });
  return results.map((r) => r.address);
};

const blocked = new BlockList();
for (const [net, bits] of [
  ["0.0.0.0", 8],
  ["10.0.0.0", 8],
  ["100.64.0.0", 10],
  ["127.0.0.0", 8],
  ["169.254.0.0", 16],
  ["172.16.0.0", 12],
  ["192.0.0.0", 24],
  ["192.0.2.0", 24],
  ["192.88.99.0", 24],
  ["192.168.0.0", 16],
  ["198.18.0.0", 15],
  ["198.51.100.0", 24],
  ["203.0.113.0", 24],
  ["224.0.0.0", 4],
  ["240.0.0.0", 4],
] as const) {
  blocked.addSubnet(net, bits, "ipv4");
}
for (const [net, bits] of [
  // ::/96 cobre ::, ::1 e o IPv4-compatível obsoleto (::a.b.c.d).
  ["::", 96],
  ["64:ff9b::", 96],
  ["64:ff9b:1::", 48],
  // 6to4 e Teredo embutem IPv4 arbitrário (inclusive privado).
  ["2002::", 16],
  ["2001::", 32],
  ["100::", 64],
  ["2001:db8::", 32],
  ["fc00::", 7],
  ["fe80::", 10],
  ["fec0::", 10],
  ["ff00::", 8],
] as const) {
  blocked.addSubnet(net, bits, "ipv6");
}

/** Endereço privado, local, reservado ou de documentação (não deve ser alvo de conexões do servidor). */
export function isPrivateAddress(address: string): boolean {
  const version = isIP(address);
  if (version === 4) return blocked.check(address, "ipv4");
  if (version !== 6) return true;
  const lower = address.toLowerCase();
  // IPv4 mapeado em IPv6 (::ffff:10.0.0.1): verifica a parte IPv4.
  const mapped = /^::ffff:(\d+\.\d+\.\d+\.\d+)$/.exec(lower);
  if (mapped) return blocked.check(mapped[1], "ipv4");
  const mappedHex = /^::ffff:([0-9a-f]{1,4}):([0-9a-f]{1,4})$/.exec(lower);
  if (mappedHex) {
    const hi = parseInt(mappedHex[1], 16);
    const lo = parseInt(mappedHex[2], 16);
    return blocked.check(`${hi >> 8}.${hi & 255}.${lo >> 8}.${lo & 255}`, "ipv4");
  }
  if (lower.startsWith("::ffff:")) return true;
  return blocked.check(address, "ipv6");
}

export class HostNotAllowedError extends Error {
  constructor() {
    super("host_nao_permitido");
  }
}

export class HostNotFoundError extends Error {
  constructor() {
    super("host_nao_encontrado");
  }
}

export const MAX_ADDRESSES = 3;

export interface ResolvedHost {
  /** Endereços IP verificados, em ordem de tentativa (IPv4 primeiro). */
  addresses: string[];
  /** Nome para SNI/certificado (undefined se o host informado já era um IP). */
  servername?: string;
}

export async function resolveMailHost(host: string, allowPrivate: boolean, resolver: Resolver): Promise<ResolvedHost> {
  if (isIP(host)) {
    if (!allowPrivate && isPrivateAddress(host)) throw new HostNotAllowedError();
    return { addresses: [host] };
  }
  let addresses: string[];
  try {
    addresses = await resolver(host);
  } catch {
    throw new HostNotFoundError();
  }
  if (addresses.length === 0) throw new HostNotFoundError();
  // Se qualquer endereço do nome for privado, recusa: o atacante poderia alternar entre eles.
  if (!allowPrivate && addresses.some(isPrivateAddress)) throw new HostNotAllowedError();
  const unique = [...new Set(addresses)];
  const ordered = [...unique.filter((a) => isIP(a) === 4), ...unique.filter((a) => isIP(a) === 6)];
  // No máximo 3 tentativas por nome: um DNS com dezenas de IPs não vira varredura de rede.
  return { addresses: ordered.slice(0, MAX_ADDRESSES), servername: host };
}

const HOSTNAME_RE = /^(?=.{1,253}$)([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)(\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)*$/i;

export function isValidHostSyntax(host: string): boolean {
  // "%" é escopo de interface IPv6 (fe80::1%eth0): nunca é um destino público válido.
  if (host.includes("%")) return false;
  return isIP(host) !== 0 || HOSTNAME_RE.test(host);
}
