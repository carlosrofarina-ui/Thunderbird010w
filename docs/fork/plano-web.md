# Plano — MandAI Web (cliente de e-mail com IA no navegador)

Plano criado em 19/11/2026 a pedido do dono do projeto: um cliente de e-mail web com as mesmas funções de IA do app,
desenvolvido e testado no GitHub e depois migrado para a VPS do dono.

## 1. Objetivo da primeira versão

- Entrar no painel (usuário e senha do MandAI Web, com proteção contra força bruta).
- Cadastrar uma ou mais contas de e-mail IMAP/SMTP (Gmail e Outlook com **senha de app**; demais provedores com a
  senha normal ou senha de app).
- Ver pastas, lista de e-mails (com busca simples), ler e-mails com acentos corretos e anexos para baixar.
- Escrever, responder, responder a todos e encaminhar.
- IA (OpenRouter, chave do usuário): resumir e-mail, sugerir resposta, "o que preciso fazer?" e o resumo dos últimos
  5/10/20 não lidos, como o AssistAI do app.
- Interface em português, clara e com o visual do app (cartão branco da IA, ícone ✨).

Fora da primeira versão: "Entrar com Google/Microsoft" (depende do `plano-gmail-outlook.md`), notificações push,
calendário, vários usuários com planos pagos, aplicativo instalável (PWA).

## 2. Tecnologia

|  Parte   |                                      Escolha                                       |                                    Motivo                                    |
|----------|------------------------------------------------------------------------------------|------------------------------------------------------------------------------|
| Servidor | Node.js 22 + TypeScript + Fastify                                                  | Bibliotecas maduras de e-mail; leve para VPS pequena.                        |
| E-mail   | `imapflow` (IMAP), `nodemailer` (SMTP), `mailparser` (MIME, charsets)              | Padrão de mercado, mantidas, tratam acentos e anexos.                        |
| Banco    | SQLite (arquivo único, `better-sqlite3`)                                           | Sem servidor de banco; backup = copiar um arquivo.                           |
| Tela     | React + Vite + TypeScript                                                          | Rápido de desenvolver; gera arquivos estáticos servidos pelo próprio Fastify. |
| IA       | OpenRouter (mesmo modelo/configuração do app), chamado **pelo servidor**           | A chave nunca vai para o navegador.                                          |
| Entrega  | Uma imagem Docker + `docker-compose.yml` com Caddy (HTTPS automático) na VPS       | Um comando para subir; certificado grátis e renovado sozinho.                |

Código na pasta `web/` deste repositório, com workflow próprio (`.github/workflows/fork-web.yml`) que só roda quando
`web/` muda. Não interfere no app Android.

## 3. Segurança

- Senhas de e-mail e chave OpenRouter guardadas **criptografadas** (AES-256-GCM) com uma chave mestra que vem de
  variável de ambiente (`MANDAI_SECRET`), fora do banco. Sem a chave, o arquivo do banco não revela as senhas.
- Senha do painel com hash Argon2; sessão em cookie `HttpOnly`, `Secure`, `SameSite=Strict`; proteção CSRF.
- Limite de tentativas de login por IP e por usuário; bloqueio temporário.
- HTML dos e-mails exibido **sanitizado** (DOMPurify) dentro de `iframe` isolado; imagens externas bloqueadas até o
  usuário permitir (evita rastreamento).
- Cabeçalhos de segurança (CSP, HSTS via Caddy). Dependências verificadas no CI (`npm audit`).
- Primeira versão: **um usuário administrador** (você) que cria os demais acessos. Sem cadastro público.

## 4. Como será testado no GitHub (sem VPS)

1. **Testes automáticos**: o CI sobe o GreenMail (servidor IMAP/SMTP falso) como serviço e testa login, listagem,
   leitura com acentos, envio e anexos. A IA é testada com um servidor OpenRouter falso.
2. **Prints das telas**: Playwright abre o painel, faz o fluxo completo e anexa prints de cada tela ao resultado do CI.
3. **Uso real**: GitHub Codespaces com o painel pronto para abrir no navegador (botão no README de `web/`), usando
   suas contas reais. As horas grátis mensais do GitHub bastam para testar.
4. **Imagem Docker** gerada no CI e guardada como artefato; na hora da VPS é a mesma imagem.

## 5. PRs

| PR  |           Branch            |                                         Entrega                                         |
|-----|-----------------------------|-----------------------------------------------------------------------------------------|
| W1  | `feat/49-web-plan`          | Este plano.                                                                             |
| W2  | `feat/50-web-base`          | Esqueleto servidor + tela, login do painel, SQLite, Docker, CI com GreenMail.           |
| W3  | `feat/51-web-accounts`      | Cadastro de contas IMAP/SMTP (com teste de conexão), pastas e lista de e-mails.         |
| W4  | `feat/52-web-read`          | Leitura de e-mail: HTML seguro, texto, acentos, anexos, marcar lido/estrela/excluir.    |
| W5  | `feat/53-web-compose`       | Escrever, responder, responder a todos, encaminhar, rascunho.                           |
| W6  | `feat/54-web-ai`            | IA: resumo, resposta sugerida, ações, resumo dos não lidos (AssistAI Web).              |
| W7  | `feat/55-web-security`      | Revisão de segurança, limites, cabeçalhos, auditoria de dependências.                   |
| W8  | `feat/56-web-deploy`        | Codespaces pronto + guia de migração para a VPS (Docker Compose + Caddy + backup).      |

Cada PR passa no CI (testes + prints) antes do merge, igual ao app.

### Fluxo de cada PR (com revisor crítico)

1. **Implementar**: o código é escrito numa branch isolada.
2. **Revisão crítica antes de publicar**: um subagente revisor, separado de quem escreveu, recebe só o diff e o
   objetivo do PR e procura defeitos: bugs, falhas de segurança (senhas, HTML de e-mail, sessão), casos de borda
   (acentos, anexos grandes, conexão caída), testes faltando e desvios deste plano. Ele não recebe a opinião de quem
   implementou, para não ser influenciado.
3. **Corrigir**: todo defeito confirmado é corrigido; o que for descartado fica justificado na descrição do PR.
   Se houve correção relevante, o revisor roda de novo.
4. **Publicar**: só então o PR vai para o GitHub como pronto, com a lista "Revisão crítica: o que foi achado e
   corrigido" na descrição.
5. **CI** (testes, prints, imagem Docker) verde → merge.

## 6. Decisões do dono (podem esperar até o W8)

1. Domínio para a VPS (ex.: `mail.suaempresa.com.br`).
2. Sistema da VPS (recomendado Ubuntu 24.04 com Docker).
3. Se outras pessoas vão usar: quem cria os acessos.
