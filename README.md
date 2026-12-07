# Soundgym — versão de teste para Android

O Soundgym inteiro roda dentro do app, sem precisar de internet
(o arquivo do app fica em `app/src/main/assets/index.html`).

## Como gerar o APK

1. Crie um repositório no GitHub e envie todo o conteúdo desta pasta,
   incluindo a pasta oculta `.github`.
2. Abra a aba **Actions** e espere o processo "Gerar APK" ficar verde (uns 5 minutos).
3. Abra a seção **Releases** do repositório pelo celular e toque em **Soundgym.apk**.
4. Abra o arquivo baixado para instalar. Se o Android pedir, permita instalar apps
   desta fonte. O Play Protect pode avisar que o app é desconhecido: toque em
   "Instalar mesmo assim".

## Atualizar o Soundgym dentro do app

Troque `app/src/main/assets/index.html` pela versão nova do Soundgym e envie de novo.
O GitHub gera um APK novo sozinho.

## Limitações desta versão de teste

- A música pode parar quando a tela apaga ou o app vai para segundo plano.
- "Salvar no cartão de memória" (.zip) não funciona dentro do app.
- A aba Explorar precisa de internet para buscar e tocar músicas e rádios.
- As músicas adicionadas em "Minhas músicas" e as baixadas no Explorar ficam salvas no app.
  Se você limpar os dados do app nas configurações do Android, elas são apagadas.

Fontes: Pixelify Sans e Space Grotesk, licença SIL Open Font License
(arquivos de licença em `app/src/main/assets/fonts`).
