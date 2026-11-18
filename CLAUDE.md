# Fork do Thunderbird para Android — instruções para o assistente

Este repositório é um fork privado do Thunderbird para Android que recebe funcionalidades próprias (assistente de IA,
organização da caixa de entrada), um pull request por vez.

Antes de qualquer trabalho, leia nesta ordem:

1. `docs/fork/guia-de-continuacao.md` — estado atual, como trabalhar aqui, armadilhas já encontradas e a
   especificação dos próximos PRs.
2. `docs/fork/plano-implementacao.md` — o plano completo, com as decisões do dono do projeto.
3. `docs/fork/plano-gmail-outlook.md` — plano das contas Gmail e Outlook com login próprio.
4. `AGENTS.md` — regras de arquitetura herdadas do projeto original.

Regras que não podem ser esquecidas:

- Responda ao usuário em português do Brasil.
- A branch de integração é `develop`. `main` é espelho do projeto original e não recebe commits próprios.
- Uma branch `feat/NN-nome` e um PR por funcionalidade, sempre contra `develop`, integrado com squash.
- Só faça merge quando o usuário pedir. Ele testa o APK no celular antes.
- Nada compila neste ambiente: o Gradle não baixa as dependências. A única verificação é o workflow
  `Fork - Build test APK` do GitHub Actions, disparado pelo PR. Diga isso com clareza ao relatar o que foi verificado.
- Toda funcionalidade nasce atrás de uma feature flag e não altera tabelas existentes do banco.

