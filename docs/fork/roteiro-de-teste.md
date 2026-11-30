# Roteiro de teste no aparelho

Teste único de todas as funcionalidades do fork, a fazer com o APK do último build da `develop`
(workflow `Fork - Build test APK`, evento `push`, artefato `MandAI-debug-<número>`).

Antes de começar:

- Se o Android recusar instalar por cima, desinstale o APK de teste anterior. Depois disso as próximas versões
  instalam por cima, porque o APK passou a ser assinado com a chave fixa do secret `FORK_DEBUG_KEYSTORE_BASE64`.
- Configurações → Configurações gerais → **Assistente de IA**: ativar, colar a chave do OpenRouter, **Salvar**,
  **Testar conexão** ("A conexão funciona").
- Anote o número do item que falhar e o que apareceu na tela. Mensagens "Algo deu errado (…)" trazem entre parênteses
  o tipo do erro; ele é o que mais ajuda na correção.

## 1. Assistente de IA

|  #  |        Onde         |                                    Passos                                    |                                          Esperado                                          |
|-----|---------------------|------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------|
| 1.1 | Leitura de mensagem | Tocar em **Resumir com IA**                                                  | Na primeira vez em cada conta, pedido de consentimento; depois, cartão "Resumo" em tópicos |
| 1.2 | Nova mensagem       | Ícone de raio → pedido curto → **Escrever**                                  | Texto abre com Bom dia / Boa tarde / Boa noite conforme a hora; só o que foi pedido        |
| 1.3 | Resposta            | Ícone de raio → **Positiva**                                                 | Uma ou duas frases, no idioma do e-mail, sem copiar números e nomes do original            |
| 1.4 | Painel com texto    | **Encurtar**, **Formal**, **Traduzir → Inglês**, **Desfazer última mudança** | Cada ação muda o texto; desfazer volta à versão anterior                                   |
| 1.5 | Painel com texto    | **Inserir**                                                                  | Texto entra no topo do corpo, acima da assinatura e da citação                             |

## 2. Envio

|  #  |            Onde            |                    Passos                    |                                  Esperado                                  |
|-----|----------------------------|----------------------------------------------|----------------------------------------------------------------------------|
| 2.1 | Resposta para `no-reply@…` | Tocar em enviar                              | Aviso "Ninguém lê este endereço" com **Enviar mesmo assim** e **Cancelar** |
| 2.2 | Mensagem comum             | Tocar em enviar                              | "Enviando… Desfazer" por 10 s, depois envia                                |
| 2.3 | Mensagem comum             | Enviar e tocar em **Desfazer**               | "Envio cancelado"; a mensagem continua aberta                              |
| 2.4 | Mensagem para si mesmo     | ⋮ → **Enviar mais tarde** → daqui a 3 min    | Fica na Caixa de saída e chega no horário                                  |
| 2.5 | Caixa de saída             | Mensagem agendada → **Mover para rascunhos** | Vai para Rascunhos e não é enviada                                         |

## 3. Organização da caixa de entrada

|  #  |        Onde         |                          Passos                          |                            Esperado                             |
|-----|---------------------|----------------------------------------------------------|-----------------------------------------------------------------|
| 3.1 | Leitura de mensagem | ⋮ → **Fixar no topo**                                    | Na lista, a mensagem fica no topo com 📌                        |
| 3.2 | Lista               | Toque longo → ⋮ → **Desafixar**                          | Volta à posição normal                                          |
| 3.3 | Leitura de mensagem | ⋮ → **Adiar** → **Escolher data e hora** → daqui a 2 min | "Adiada até…"; some da lista                                    |
| 3.4 | —                   | Esperar o horário                                        | Notificação "Uma mensagem adiada voltou"; tocar abre a mensagem |
| 3.5 | Lista               | Toque longo em duas → ⋮ → **Adiar** → **Amanhã**         | As duas somem                                                   |

## 4. Central Copiloto (lista de mensagens → ⋮ → **Copiloto**)

|  #  |                 Passos                  |                                    Esperado                                    |
|-----|-----------------------------------------|--------------------------------------------------------------------------------|
| 4.1 | Abrir a central                         | Saudação, quatro atalhos e o campo de pergunta                                 |
| 4.2 | **Ler novos e-mails importantes**       | Não lidas de pessoas; tocar abre a mensagem                                    |
| 4.3 | **Enviar respostas pendentes**          | Lidas e não respondidas; **Responder** abre a resposta                         |
| 4.4 | **Cancelar assinatura de boletins**     | Remetentes frequentes; **Cancelar assinatura** abre e-mail pronto ou navegador |
| 4.5 | **Ver quem leu seus e-mails**           | Confirmações de leitura recebidas, se houver                                   |
| 4.6 | Perguntar "quando é a reunião técnica?" | Consentimento na primeira vez; resposta com a mensagem citada abaixo           |

## 5. Agenda automática (boletos, faturas e reuniões)

Configurações → Configurações gerais → **Assistente de IA** → **Agenda automática** (só aparece no APK de teste, com a
flag `ai_calendar_auto`). A conta precisa ter dado consentimento ao assistente.

|  #  |                     Passos                      |                                                                       Esperado                                                                        |
|-----|-------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------|
| 5.1 | Abrir a tela                                    | Explicação e cartão "Acesso à agenda"; o botão da agenda só vale depois da permissão                                                                  |
| 5.2 | **Permitir acesso à agenda** → Permitir         | Lista de agendas com o nome da conta Google; a agenda Google principal vem escolhida                                                                  |
| 5.3 | Ligar **Colocar boletos na minha agenda**       | A chave liga e continua ligada ao sair e voltar                                                                                                       |
| 5.4 | Modo **Perguntar** sem notificações permitidas  | Cartão "Notificações"; **Permitir notificações** abre o pedido do Android (Android 13+)                                                               |
| 5.5 | Marcar/desmarcar lembretes e mudar a frequência | As escolhas ficam salvas ao voltar à tela                                                                                                             |
| 5.6 | Receber um e-mail de boleto e esperar a rodada  | Notificação com **Adicionar** e **Ignorar** (modo Perguntar)                                                                                          |
| 5.7 | **Sugestões e histórico**                       | O boleto aparece como "Sugerido" com **Adicionar** e **Ignorar**                                                                                      |
| 5.8 | **Adicionar**                                   | "Adicionado à agenda"; o evento existe na agenda Google, 9h do vencimento, com lembretes; com a opção da linha digitável ligada, ela vai na descrição |
| 5.9 | **Desfazer**; depois, modo **Só sugerir**       | O evento some; no modo Só sugerir não há notificação, só a lista                                                                                      |

### Reuniões e compromissos (PR-70)

Na mesma tela, depois de **Reuniões e compromissos** ligado (vem desligado). A agenda e o modo são os dos boletos.

|  #   |                             Passos                              |                                                    Esperado                                                    |
|------|-----------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------|
| 5.10 | Ligar **Reuniões e compromissos**                               | Aparece a seção **Lembretes das reuniões** (padrão: 15 minutos antes); os dois interruptores são independentes |
| 5.11 | Receber um convite do Google Agenda ou do Outlook (`.ics`)      | Notificação "Reunião: título — data hora" com **Adicionar** e **Ignorar**; funciona sem a IA                   |
| 5.12 | **Adicionar**                                                   | O evento está na agenda no horário real do convite (fuso certo), com a duração, o local e o lembrete           |
| 5.13 | Receber a atualização do mesmo convite (novo horário)           | O evento existente muda de horário, sem criar outro; notificação "Reunião atualizada"                          |
| 5.14 | Receber o cancelamento do convite                               | O evento some da agenda; notificação "Reunião cancelada"; no histórico, "Cancelada pelo remetente"             |
| 5.15 | Receber um e-mail sem `.ics`: "Reunião amanhã às 15h na sala 2" | Sugestão com início amanhã 15h, 60 minutos, local "sala 2"; sem hora no texto, nada é sugerido                 |
| 5.16 | Receber o mesmo convite duas vezes (ou encaminhado)             | Só um evento; o segundo é descartado                                                                           |
| 5.17 | Deixar só **Reuniões** ligado, depois só **Boletos**            | Cada tipo só aparece quando seu interruptor está ligado; o histórico mostra o tipo de cada item                |
| 5.18 | Um e-mail com boleto e convite ao mesmo tempo                   | Duas entradas separadas no histórico (boleto e reunião)                                                        |

## 6. Regressão

|  #  |                          Passos                          |           Esperado            |
|-----|----------------------------------------------------------|-------------------------------|
| 6.1 | Ler, rolar, abrir anexos, passar para a próxima mensagem | Igual ao Thunderbird original |
| 6.2 | Puxar para atualizar, receber e-mail novo                | Igual ao original             |
| 6.3 | Escrever, anexar, salvar rascunho                        | Igual ao original             |

