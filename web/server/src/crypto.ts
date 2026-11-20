import { createCipheriv, createDecipheriv, hkdfSync, randomBytes } from "node:crypto";

const ALGORITHM = "aes-256-gcm";
const KEY_LENGTH = 32;
const IV_LENGTH = 12;
const TAG_LENGTH = 16;
const LEGACY_VERSION = "v1";
const VERSION = "v2";
export const DEFAULT_KEY_ID = "k1";
const KEY_ID_RE = /^[A-Za-z0-9_-]{1,32}$/;

export function validKeyId(id: string): boolean {
  return KEY_ID_RE.test(id);
}

/**
 * Criptografia de segredos guardados no banco (senhas de e-mail, chave da OpenRouter).
 * A chave é derivada de MANDAI_SECRET, que nunca vai para o banco.
 * Formato atual: "v2:<id da chave>:<iv base64>:<tag base64>:<dados base64>". O id da chave (MANDAI_SECRET_ID) diz com
 * qual MANDAI_SECRET o dado foi cifrado, para a rotação (`npm run rotate-secret`) saber o que ainda falta recifrar.
 * O formato antigo "v1:<iv>:<tag>:<dados>" (sem id) continua legível.
 */
export class SecretBox {
  private readonly key: Buffer;

  constructor(
    masterSecret: string,
    readonly keyId: string = DEFAULT_KEY_ID,
  ) {
    if (masterSecret.length === 0) {
      throw new Error("masterSecret vazio");
    }
    if (!validKeyId(keyId)) throw new Error("id da chave inválido");
    this.key = Buffer.from(hkdfSync("sha256", masterSecret, "mandai-web", "secret-box-v1", KEY_LENGTH));
  }

  encrypt(plaintext: string, associatedData = ""): string {
    const iv = randomBytes(IV_LENGTH);
    const cipher = createCipheriv(ALGORITHM, this.key, iv, { authTagLength: TAG_LENGTH });
    cipher.setAAD(Buffer.from(`${this.keyId}\0${associatedData}`, "utf8"));
    const data = Buffer.concat([cipher.update(plaintext, "utf8"), cipher.final()]);
    const tag = cipher.getAuthTag();
    return [VERSION, this.keyId, iv.toString("base64"), tag.toString("base64"), data.toString("base64")].join(":");
  }

  decrypt(payload: string, associatedData = ""): string {
    let parts = payload.split(":");
    // v2: o id da chave entra no AAD (trocar o id no texto cifrado invalida a autenticação). v1: AAD como antes.
    let aad = associatedData;
    if (parts.length === 5 && parts[0] === VERSION) {
      if (parts[1] !== this.keyId) throw new Error("Segredo cifrado com outra chave (id diferente)");
      parts = parts.slice(1);
      aad = `${this.keyId}\0${associatedData}`;
    } else if (!(parts.length === 4 && parts[0] === LEGACY_VERSION)) {
      throw new Error("Formato de segredo inválido");
    }
    // A partir daqui: [rótulo, iv, tag, dados] nos dois formatos.
    const iv = Buffer.from(parts[1], "base64");
    const tag = Buffer.from(parts[2], "base64");
    const data = Buffer.from(parts[3], "base64");
    if (iv.length !== IV_LENGTH || tag.length !== TAG_LENGTH) {
      throw new Error("Formato de segredo inválido");
    }
    const decipher = createDecipheriv(ALGORITHM, this.key, iv, { authTagLength: TAG_LENGTH });
    decipher.setAAD(Buffer.from(aad, "utf8"));
    decipher.setAuthTag(tag);
    return Buffer.concat([decipher.update(data), decipher.final()]).toString("utf8");
  }
}

/**
 * Confere, na subida, se algum segredo cifrado no banco usa um id de chave diferente do MANDAI_SECRET_ID atual
 * (sinal de rotação pela metade ou de .env errado). Devolve os ids divergentes (vazio = tudo certo).
 */
export function foreignKeyIds(rows: string[], currentId: string): string[] {
  const found = new Set<string>();
  for (const payload of rows) {
    const parts = payload.split(":");
    if (parts.length === 5 && parts[0] === VERSION && parts[1] !== currentId) found.add(parts[1]);
  }
  return [...found];
}
