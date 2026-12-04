# Phonon MHS

Motor de **texto para fala** para Android com voz neural, **100% offline** para falar, que roda direto no celular
e funciona como a voz do sistema (TalkBack e outros leitores de tela). Feito para usuários cegos
e com baixa visão, e pensado para responder rápido ao leitor de telas.

O APK traz **uma única voz**, a **Michel**, clonada no Gradium Studio, falando português do Brasil. O motor também fala
inglês, espanhol, francês e alemão com a voz escolhida. A diferença para os outros motores desta família: você pode
**importar a sua própria voz** (um arquivo `.safetensors` feito para este modelo) e **levar o seu dicionário de
pronúncias** de um celular para outro. A voz se troca na tela do app e **a troca vale na hora**, sem reiniciar o
leitor de telas.

> **Uso não comercial.** O modelo de voz (Phonon 40M, da Gradium) é CC BY-NC 4.0.
> Veja [THIRD_PARTY.md](THIRD_PARTY.md).

Este projeto é o sucessor do Michel Henrique TTS e do Vozes Coisas de Cego: mesmo motor, com cache de frases,
atualização pelo GitHub, e agora importação de vozes e de dicionários. Os três apps podem ficar instalados juntos
(pacotes diferentes).

## Baixar

Na página de **Releases**: o APK (`Phonon-MHS-1.0.apk`, cerca de 100 MB, só arm64) e o **manual** em texto
(`Manual do Phonon MHS.txt`).

**Atualizações pelo próprio app.** Na tela do app, em **Atualizações**, o botão **Verificar atualizações** procura a
versão mais nova nesta página de Releases. Se houver, o app mostra o que mudou, baixa o APK (continuando de onde parou
se a conexão cair), confere que o arquivo é mesmo do app (mesmo pacote, versão mais nova e o mesmo certificado) e abre
a instalação do Android, onde você confirma. Uma vez por dia o app também procura sozinho e avisa por notificação (dá
para desligar). **Só essa verificação usa a internet**: a voz continua falando 100% offline.

Para ativar: Ajustes do Android, Texto para fala, Mecanismo preferido, **Phonon MHS**.

## Importar uma voz

Uma voz é um arquivo `.safetensors` exportado do Gradium Studio para o **mesmo modelo** (Phonon 40M multilingual).
Dois jeitos de importar:

- **Dentro do app**: botão **Importar uma voz de um arquivo**, escolha o arquivo no seletor do Android.
- **Por fora**: no gerenciador de arquivos, no WhatsApp, no Telegram, no e-mail (qualquer app que abra ou compartilhe
  arquivos), escolha **Importar para Phonon MHS** na lista de apps.

O app **confere o arquivo pelo conteúdo** (um bloco `speaker_wavs`, F32, 1 × 512 × 125, só números normais) e só então
pergunta o nome da voz e importa. Um arquivo que não é uma voz deste motor recebe um aviso e não entra: o motor é
nativo, e uma voz com forma errada poderia derrubar o app. A assinatura (`sig`) e a época (`epoch`) gravadas na voz
**não são exigidas**: elas dizem de qual versão do modelo a voz saiu, e vozes de outras versões, como as do AccessGPVoice
(`sig` 70d2e649), também falam neste modelo. A voz importada aparece na lista de vozes
do app e na lista de vozes do Android, e dá para **removê-la** pelo botão **Remover uma voz importada**. A voz Michel
vem no APK e não sai.

## Dicionário de pronúncias: exportar e importar

Na tela **Dicionário de pronúncias**:

- **Exportar dicionário (compartilhar)**: manda o arquivo `Dicionario Phonon MHS.phonondic` pelo menu de compartilhar
  do Android (WhatsApp, Telegram, e-mail, nuvem...).
- **Salvar dicionário em um arquivo**: grava o mesmo arquivo na pasta que você escolher.
- **Importar dicionário de um arquivo**, ou **Importar para Phonon MHS** por fora, como as vozes. O app pergunta se
  **junta** as palavras do arquivo ao seu dicionário (se uma palavra já existe, vale a do arquivo) ou se **substitui** o
  seu, e diz quantas palavras entraram, mudaram ou já eram iguais.

O arquivo é texto simples em UTF-8:

```
#phonondic 1
# Dicionário de pronúncias do Phonon MHS. Uma palavra por linha: palavra=como falar.
RHVoice=erre agá voice
Imagens=imájens
```

## O que ele faz

- **Voz Michel no APK, outras por importação**, com troca **em tempo real**: o app lê a voz escolhida a cada frase
  e o motor troca de voz em cerca de 1 ms, sem recarregar o modelo.
- **A lista de vozes do Android mostra as vozes**: um app que deixa escolher a voz do motor, como o ZapFalado, lista os
  nomes, e a voz escolhida por ele vale só para os pedidos dele. O leitor de telas, que escolhe só o idioma, segue a
  voz da tela do app.
- **Velocidade, tom e volume** ajustáveis, junto com os do Android e do TalkBack (dá para ignorar os do Android).
- **Cache de frases**, separado por voz: guarda o áudio de cada frase já falada (memória e disco) e pré-gera, com o
  celular parado, cerca de 200 frases comuns de leitor de telas. Frases repetidas tocam na hora. Um botão prepara todas
  de uma vez.
- **Emojis lidos pelo nome em português** (4.328 emojis, do CLDR), com repetidos como "nome, 3 vezes".
- **Correção de pronúncia**: regras do app, letras soltas pelo nome e o **dicionário** seu (adicionar, editar, remover,
  exportar e importar).
- **Corta o silêncio do começo** de cada fala, para responder mais rápido.
- **Taxa de amostragem da saída** ajustável (16000, 22050, 24000, 32000, 44100 ou 48000 Hz). A voz nasce a 24000 Hz;
  outra taxa é uma conversão com filtro (a voz não muda de velocidade nem de tom). Serve para achar a taxa que o seu
  celular toca melhor, por exemplo a 48000 Hz, em que o mixer de áudio do Android costuma trabalhar.
- **Modo de fala** (início rápido, automático ou sem engasgos), reserva de áudio e número de núcleos do processador.
- Tela de ajustes feita para leitor de tela, com **"Última fala"**: mostra a voz usada, o que o Android
  pediu, o tempo até o primeiro som e quantas frases vieram do cache.

## Como funciona

Um `TextToSpeechService` do Android chama o motor nativo do Phonon (`libptts_ffi.so`) por JNA.
O áudio passa por um processador próprio (velocidade e tom sem robotizar, por sobreposição de trechos
parecidos; volume com limitador) e é entregue ao sistema em 24 kHz. Código principal em
`app/src/main/java/com/mhs/phononmhs/`.

A voz de cada pedido é lida das preferências no começo da fala. Se for diferente da que está no
motor, `PhononEngine` chama `ptts_set_voice` na própria thread do motor (única que o toca), e o cache
usado é o daquela voz (`Vozes.kt`).

As vozes importadas ficam em `files/vozes_importadas/` e são copiadas para `files/model/voices/`, de onde o motor as lê
pelo nome. Quando o modelo é copiado de novo do APK (atualização do app), `GerenciadorVozes.sincronizar` as devolve à
pasta de vozes. O que se importa é validado em `Importacao.kt` (`ValidadorVoz`) antes de gravar qualquer coisa.

## Como compilar

O repositório tem só o **código**. O modelo, as bibliotecas nativas e a voz **não** estão no Git
(veja `.gitignore` e [THIRD_PARTY.md](THIRD_PARTY.md)); você precisa colocá-los antes de compilar:

| Arquivo | Onde colocar |
|---|---|
| `config.json`, `tokenizer.json` e `model.q8.gguf` do Phonon 40M multilingual | `app/src/main/assets/model/` |
| A voz exportada do Gradium Studio (`Michel.safetensors`, e uma cópia `default.safetensors`) | `app/src/main/assets/model/voices/` |
| `libptts_ffi.so` e `libptts_ffi_compat.so` (arm64) | `app/src/main/jniLibs/arm64-v8a/` |

Para trocar a voz que vem no APK: coloque o arquivo em `voices/`, mude `Vozes.EMBUTIDAS` e `Vozes.PADRAO` e troque
`ModelStore.PACOTE`.

Depois, com JDK 17 e o SDK do Android 34 (crie `local.properties` com `sdk.dir=...`):

```
gradlew.bat assembleRelease
```

O APK sai em `app/build/outputs/apk/release/`. Os testes de JVM (áudio, cache, dicionário, emojis,
texto, vozes, importação) rodam com `gradlew.bat testDebugUnitTest`.

**Atualização:** o app procura a versão nova em `Atualizacao.REPOSITORIO` (`MHS-Softwares/Phonon-MHS`).
Para publicar uma versão, suba `versionCode` e `versionName` no `app/build.gradle.kts`, compile, e crie uma
Release no GitHub com a etiqueta `v` + o número (por exemplo `v1.1`) e o APK como arquivo. O app só oferece
um APK com o **mesmo certificado** do que está instalado: a chave de assinatura não pode mudar entre versões.

O `build.gradle.kts` assina o APK com a chave de depuração do Android (`~/.android/debug.keystore`).
Para distribuir como seu, troque por a sua chave.

## Créditos

Gradium (Phonon), Kyutai (Pocket TTS e Mimi), Unicode (CLDR), autores do JNA e do AndroidX.
Detalhes e licenças em [THIRD_PARTY.md](THIRD_PARTY.md).

Código por Michel Henrique da Silva, feito com a ajuda do Claude (Anthropic). Licença MIT para o código.
