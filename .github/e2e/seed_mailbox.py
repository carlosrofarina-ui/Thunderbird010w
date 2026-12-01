#!/usr/bin/env python3
"""Prepara o GreenMail para os testes E2E: pastas padrao e uma mensagem na caixa de entrada."""

import imaplib
import smtplib
import socket
import sys
import time
from email.message import EmailMessage

HOST = "127.0.0.1"
IMAP_PORT = 3143
SMTP_PORT = 3025
USER = "mandai@exemplo.com.br"
PASSWORD = "senha-mandai"
SENDER = "contato@exemplo.com.br"
SUBJECT = "Bem-vindo ao MandAI"
BODY = "Olá! Esta é a mensagem de teste do MandAI."
FOLDERS = ["Sent", "Drafts", "Trash", "Spam", "Archive"]


def wait_for_port(port, timeout=90):
    deadline = time.time() + timeout
    while time.time() < deadline:
        try:
            with socket.create_connection((HOST, port), timeout=2):
                print(f"seed: porta {port} pronta", flush=True)
                return
        except OSError:
            time.sleep(2)
    raise SystemExit(f"seed: porta {port} nao respondeu")


def create_folders():
    conn = imaplib.IMAP4(HOST, IMAP_PORT)
    try:
        conn.login(USER, PASSWORD)
        for folder in FOLDERS:
            try:
                conn.create(f'"{folder}"')
            except imaplib.IMAP4.error as error:
                print(f"seed: pasta {folder} ja existe ({error})", flush=True)
    finally:
        try:
            conn.logout()
        except imaplib.IMAP4.error:
            pass


def send_welcome_message():
    message = EmailMessage()
    message["From"] = SENDER
    message["To"] = USER
    message["Subject"] = SUBJECT
    message.set_content(BODY)

    with smtplib.SMTP(HOST, SMTP_PORT, timeout=30) as smtp:
        smtp.send_message(message)
    print("seed: mensagem inicial enviada", flush=True)


if __name__ == "__main__":
    wait_for_port(SMTP_PORT)
    wait_for_port(IMAP_PORT)
    create_folders()
    send_welcome_message()
    print("seed: pronto", flush=True)
    sys.exit(0)
