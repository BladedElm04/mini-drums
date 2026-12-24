# Mini Drums (Android)

Bateria virtual acústica, horizontal, offline, sem anúncios, sem analytics e sem compras internas.

## Sons
No build, o GitHub Actions baixa o pacote Big Rusty (CC0 1.0) e seleciona gravações WAV reais:
bumbo, caixa, tons, hi-hat aberto/fechado, crash, ride e side stick.
Fonte/licença: https://audizer.com/free-drum-kits/big-rusty/

## Gerar o APK
1. Crie um repositório GitHub vazio e envie todo o conteúdo desta pasta para a branch `main`.
2. Abra **Actions** no repositório.
3. Execute **Build Mini Drums APK** (ou aguarde o build automático após o push).
4. Abra a execução concluída e baixe o artifact **MiniDrums-APK**.
5. Extraia o ZIP e instale `app-release-unsigned.apk` no Android. Talvez seja necessário autorizar a instalação pelo navegador/gerenciador de arquivos.

## Observações
- O APK é unsigned (não publicado na Play Store), mas pode ser instalado manualmente.
- Não há permissão de internet no app; os samples são baixados apenas durante a compilação.
- Primeiro protótipo: pads multitouch e samples reais em uma camada de velocidade. Ajustes finos de posicionamento/latência podem ser feitos após o teste no aparelho.
