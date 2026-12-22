[English](README.md)

# SF Route, o app de gravação

App de iPhone que grava um trajeto e o exporta num arquivo para o sistema. Só grava quando você manda, guarda tudo no
celular e não precisa de internet para gravar (o mapa ao fundo precisa).

<img src="../docs/images/pt/app.gif" width="300" alt="Animação do app: lista de trajetos, gravação, trajeto gravado e veículo">

| Trajetos | Gravando | Trajeto gravado | Veículo |
|---|---|---|---|
| <img src="../docs/images/pt/app-trips.jpg" width="200" alt="Trajetos"> | <img src="../docs/images/pt/app-recording.jpg" width="200" alt="Gravando"> | <img src="../docs/images/pt/app-trip.jpg" width="200" alt="Trajeto gravado"> | <img src="../docs/images/pt/app-vehicle.jpg" width="200" alt="Veículo"> |

É preciso um Mac com o [Xcode](https://developer.apple.com/xcode/) (a ferramenta da Apple para criar apps) e o
[XcodeGen](https://github.com/yonaskolb/XcodeGen), que cria o projeto do Xcode a partir de `project.yml`:

```bash
brew install xcodegen
```

## Rodar no seu iPhone

```bash
make ios-project
```

Abra `ios/RouteRecorder.xcodeproj`, escolha sua conta Apple em *Signing & Capabilities* (*Team*), selecione o seu iPhone
no topo e aperte Run. Com conta gratuita, o app deixa de abrir depois de 7 dias; instale de novo para renovar.

## Uso

Antes de sair, toque em **Alterar** (acima do botão de gravar) e diga o veículo: carro, moto ou caminhão e, se quiser,
altura, largura e peso. O celular não tem como medir isso. O veículo vai no arquivo exportado.

1. Toque em **Gravar trajeto** e permita a localização "Durante o Uso do App". A gravação continua com a tela bloqueada.
2. Toque em **Parar** no fim.
3. Abra o trajeto e toque em **Exportar arquivo**. Envie ao computador (AirDrop, Arquivos).
4. Na interface web, aba "Gravações", **Importar GPX ou JSON**. Vale o veículo declarado no arquivo, e o planejador do site passa a usar as medidas dele.

É guardada no máximo uma posição a cada 2 segundos, e nenhuma de antes do toque em "Gravar" (o iPhone costuma
entregar primeiro a última que ele lembrava). Os trajetos ficam fora do backup do iCloud; apague-os no app quando
não precisar mais. O arquivo exportado mostra por onde você passou: trate-o como dado pessoal.

## Visual

O app usa a mesma identidade do site: o logotipo, as cores (tema **Claro** com o iPhone no claro, **Neon** no escuro) e os
cantos pouco arredondados. Segue as [diretrizes de interface da Apple](https://developer.apple.com/design/human-interface-guidelines/):
acompanha a aparência e o tamanho de texto do sistema, funciona com o celular deitado e pergunta antes de apagar. O app
não coleta dados, e declara isso no arquivo de privacidade (`App/PrivacyInfo.xcprivacy`).

## Código

| Pasta | O que tem |
|---|---|
| `TrackKit/` | A gravação, o armazenamento e o arquivo exportado; testado no Mac com `make ios-test` |
| `App/` | As telas (SwiftUI) e a leitura da posição |

`make ios-build` compila o app para o simulador.
