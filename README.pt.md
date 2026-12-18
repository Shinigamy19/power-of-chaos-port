# Power of Chaos - port para Godot

Idiomas: [Español](README.md) · [English](README.en.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Italiano](README.it.md) · [日本語](README.ja.md) · **Português (Brasil)**

Port não oficial para Godot da trilogia Yu-Gi-Oh! Power of Chaos (Yugi the Destiny, Kaiba the Revenge e Joey the Passion) para desktop e Android. Leva o motor de duelo e a apresentação originais para o Godot e lê em tempo de execução os recursos das suas próprias cópias dos jogos.

Este repositório não distribui dados dos jogos originais: nem ilustrações de cartas, nem vozes, música, texto ou executáveis. Você precisa das suas próprias cópias dos jogos para jogar.

## O que há neste repositório

| Caminho | O que é |
| --- | --- |
| `.` (raiz) | O port jogável: launcher, motor de duelo, duelos LAN, editor de decks, lista de cartas e testes headless. |
| `android/` | Port nativo de Android: app Kotlin com núcleo em C++, compilado com Gradle. Seu histórico começa em 2026-10-21. |
| `web/` | Port de navegador em TypeScript, em desenvolvimento. |
| `server/` | Relay de salas WebSocket que pareia dois clientes. |
| `godot/` | Um projeto anterior de Godot para desktop. |

A raiz é o projeto jogável. As quatro pastas são projetos separados, mantidos como referência e evidência de decodificação; cada uma tem sua própria build e seu próprio conjunto de ferramentas (Gradle para `android/`, npm para `web/` e `server/`, e o editor Godot para `godot/`). Você não precisa delas para jogar nem para desenvolver o port da raiz.

## Requisitos

- Godot 4.7 ou mais recente (renderizador GL Compatibility).
- Suas próprias cópias dos jogos Power of Chaos, convertidas para uma pasta de recursos local (`PoC Data`). O port lê esses recursos em tempo de execução; eles nunca fazem parte deste repositório.

## Execução

1. Coloque a pasta `PoC Data` convertida ao lado deste projeto, ou indique ao launcher onde encontrá-la.
2. Abra `project.godot` no Godot e execute o projeto.
3. Escolha um jogo cujos recursos estejam disponíveis.

## Exportação para Android

A build de Android inclui o app, não os dados do jogo: o launcher importa uma vez um pacote de conteúdo (`.pck`) criado a partir dos seus recursos convertidos, e as configurações e os saves ficam no armazenamento do app. `export_presets.cfg` contém os presets do launcher do Windows e do tablet Android.

## Recursos

- Um launcher para os três jogos, cada um com seu próprio tema.
- Duelos com as regras e a apresentação originais, além do editor de decks, da lista de cartas, dos replays e das opções.
- Duelos LAN entre duas instâncias via ENet, com descoberta de sessões por UDP; disponível a partir de qualquer um dos três jogos.
- Configurações de tela: proporção, limite de FPS, velocidade de simulação e jogo rápido.
- Interface localizada via `Assets.pick` em sete idiomas; algumas traduções ainda estão em andamento. Texto de cartas em espanhol aprimorado, opcional.
- Overlays opcionais: cada tela (duelos, decks, lista de cartas, resultado, tutorial, LAN) pode usar sua própria arte se você a colocar na pasta de dados local; o repositório não distribui essas imagens.
- Sincronização opcional com o Google Drive para saves e replays.
- Mouse no desktop e controles por toque no Android.

## Estrutura do projeto

- `autoload/` - serviços globais registrados em `project.godot`: caminhos, atualizações, recursos, áudio, banco de cartas, dados de save, configurações do launcher, sincronização em nuvem, traduções de cartas, fluxo de jogo, entrada de plataforma, depuração e LAN.
- `core/` - pequenos auxiliares compartilhados, sem estado de jogo.
- `engine/` - o motor de duelo: regras do jogo e as rotinas originais portadas.
- `ui/` - todas as telas que o jogador vê: boot, launcher, títulos, duelo, LAN, editor de decks e lista de cartas.
- `tests/` - verificações headless.

`docs/ARCHITECTURE.md` descreve as camadas, a fronteira entre cena e motor e o protocolo LAN.

## Testes

Headless, um script por verificação, por exemplo:

```
godot --headless --path . --script res://tests/launcher_ui_test.gd
godot --headless --path . --script res://tests/native_font_test.gd
godot --headless --path . --script res://tests/lan_duel_test.gd
godot --headless --path . --script res://tests/transfer_test.gd
```

`tests/duel_trace.gd` é o oráculo determinístico: joga um duelo com semente fixa e respostas automáticas, e grava uma impressão digital da memória do motor a cada poucos quadros. Execute antes e depois de um refactor e compare as duas trilhas; se forem iguais, a mudança preservou o comportamento exato.

Os testes do pacote Android (`android_bundle_test.gd`, `android_engine_bundle_test.gd`) verificam um pacote exportado e esperam um argumento `-- --report=<path>`.

## Próximos passos

- Trazer os mods do Joey (Marik e outros personagens).
- Abrir salas para jogar online à distância.
- Dar ao modo LAN um estilo visual próprio.

## Licença

MIT. Qualquer pessoa pode usar, copiar, modificar e distribuir este projeto, desde que mantenha o aviso de copyright. Copyright (c) 2026 Shinigamy19. O texto completo está em [LICENSE](LICENSE).

## Aviso legal

Projeto de fã não oficial, sem afiliação ou endosso da Konami. Yu-Gi-Oh! e Power of Chaos são marcas registradas dos seus respectivos proprietários. Este repositório não distribui dados originais dos jogos: nem ilustrações, nem vozes, nem música, nem texto, nem executáveis. Você deve possuir os jogos para usar este port.

## Versão

0.1.0-alpha.100
