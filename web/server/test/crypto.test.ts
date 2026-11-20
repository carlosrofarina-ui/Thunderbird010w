import { describe, expect, it } from "vitest";
import { SecretBox } from "../src/crypto.js";

const SECRET = "x".repeat(40);

describe("SecretBox", () => {
  it("criptografa e descriptografa, inclusive acentos", () => {
    const box = new SecretBox(SECRET);
    const payload = box.encrypt("senha-ção-ü 🔐");
    expect(payload.startsWith("v2:k1:")).toBe(true);
    expect(payload).not.toContain("senha");
    expect(box.decrypt(payload)).toBe("senha-ção-ü 🔐");
  });

  it("gera resultados diferentes para o mesmo texto (IV aleatório)", () => {
    const box = new SecretBox(SECRET);
    expect(box.encrypt("abc")).not.toBe(box.encrypt("abc"));
  });

  it("falha com outra chave mestra", () => {
    const payload = new SecretBox(SECRET).encrypt("abc");
    expect(() => new SecretBox("y".repeat(40)).decrypt(payload)).toThrow();
  });

  it("falha se os dados forem adulterados", () => {
    const box = new SecretBox(SECRET);
    const parts = box.encrypt("abcdef").split(":");
    const data = Buffer.from(parts[3], "base64");
    data[0] ^= 1;
    parts[3] = data.toString("base64");
    expect(() => box.decrypt(parts.join(":"))).toThrow();
  });

  it("amarra o segredo ao contexto (associatedData)", () => {
    const box = new SecretBox(SECRET);
    const payload = box.encrypt("abc", "conta:1");
    expect(box.decrypt(payload, "conta:1")).toBe("abc");
    expect(() => box.decrypt(payload, "conta:2")).toThrow();
  });

  it("rejeita formato inválido", () => {
    const box = new SecretBox(SECRET);
    expect(() => box.decrypt("lixo")).toThrow("Formato");
    expect(() => box.decrypt("v3:a:b:c")).toThrow("Formato");
    expect(() => box.decrypt("v2:a:b:c")).toThrow("Formato");
  });

  it("grava o id da chave e recusa outro id", () => {
    const payload = new SecretBox(SECRET, "k7").encrypt("abc");
    expect(payload.startsWith("v2:k7:")).toBe(true);
    expect(new SecretBox(SECRET, "k7").decrypt(payload)).toBe("abc");
    expect(() => new SecretBox(SECRET, "k8").decrypt(payload)).toThrow("outra chave");
    expect(() => new SecretBox(SECRET, "k 8")).toThrow();
  });

  it("ainda lê o formato antigo v1 (sem id)", () => {
    // v1 gerado pela versão anterior: mesma derivação de chave, sem o campo do id.
    const box = new SecretBox(SECRET);
    const [, , iv, tag, data] = box.encrypt("antigo", "x").split(":");
    expect(box.decrypt(["v1", iv, tag, data].join(":"), "x")).toBe("antigo");
  });
});
