#!/usr/bin/env python3
"""Confere no GreenMail se a resposta enviada pelo app chegou ao destinatario."""

import email
import imaplib
import time
from email.header import decode_header, make_header

HOST = "127.0.0.1"
IMAP_PORT = 3143
USER = "contato@exemplo.com.br"
PASSWORD = "senha-contato"
EXPECTED_BODY = "Resposta automática do teste E2E."
TIMEOUT_SECONDS = 90


def decode(value):
    if value is None:
        return ""
    return str(make_header(decode_header(value)))


def find_reply():
    conn = imaplib.IMAP4(HOST, IMAP_PORT)
    try:
        conn.login(USER, PASSWORD)
        conn.select("INBOX")
        status, data = conn.search(None, "ALL")
        if status != "OK":
            return False
        for message_id in data[0].split():
            status, payload = conn.fetch(message_id, "(RFC822)")
            if status != "OK":
                continue
            raw = next((part[1] for part in payload if isinstance(part, tuple)), None)
            if raw is None:
                continue
            message = email.message_from_bytes(raw)
            subject = decode(message["Subject"])
            body = ""
            for part in message.walk():
                if part.get_content_type() in ("text/plain", "text/html"):
                    payload = part.get_payload(decode=True)
                    if payload is not None:
                        body += payload.decode(part.get_content_charset() or "utf-8", "replace")
            if "MandAI" in subject and EXPECTED_BODY in body:
                return True
        return False
    finally:
        try:
            conn.logout()
        except imaplib.IMAP4.error:
            pass


def main():
    deadline = time.time() + TIMEOUT_SECONDS
    while time.time() < deadline:
        try:
            if find_reply():
                print("reply: resposta encontrada no GreenMail", flush=True)
                return 0
        except (imaplib.IMAP4.error, OSError) as error:
            print(f"reply: tentando de novo ({error})", flush=True)
        time.sleep(3)
    print("reply: a resposta nao chegou ao GreenMail", flush=True)
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
