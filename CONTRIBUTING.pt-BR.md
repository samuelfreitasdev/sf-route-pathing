[English](CONTRIBUTING.md)

# Como contribuir

Obrigado por querer ajudar. Esta página diz como relatar um problema e como enviar uma mudança.

## Relatar um problema ou sugerir uma funcionalidade

Abra uma [issue](https://github.com/samuelfreitasdev/sf-route-pathing/issues) (um registro na lista de pendências do
projeto). Procure antes: as ideias já listadas estão lá. Para uma falha de segurança, **não abra uma issue**: siga a
[política de segurança](SECURITY.pt-BR.md).

Para uma funcionalidade nova, converse em uma issue antes de escrever código, para não haver trabalho perdido.

## Enviar uma mudança

1. Faça uma cópia do repositório (*fork*) e um *branch* (uma linha de trabalho separada) a partir de `main`.
2. Instale o que o [README](README.pt-BR.md) lista e rode `make setup`.
3. Faça a menor mudança que resolve o problema, com testes para o comportamento novo.
4. Rode `make check` (formata, compila e testa; precisa do Docker). Se mudou o app de iPhone, rode também
   `make ios-test`.
5. Abra um *pull request* (um pedido para trazer a sua mudança para o projeto). O GitHub então repete essas
   verificações numa cópia limpa (*integração contínua*, ou CI); elas precisam passar. As do app de iPhone
   só rodam num pull request quando ele muda `ios/`, o `Makefile` ou o arquivo do CI, porque o GitHub pode levar vários
   minutos para entregar um Mac; na `main` elas sempre rodam.

## Convenções

- Código, identificadores, mensagens de commit e títulos de pull request em inglês.
- Mensagens de commit no padrão [Conventional Commits](https://www.conventionalcommits.org), como `fix(web): …`.
- A documentação existe em dois idiomas, `X.md` (inglês) e `X.pt-BR.md` (português). Mudou um, mude o outro.
- Arquivos Kotlin e Gradle são indentados com TAB. Versões de dependência ficam em `backend/gradle/libs.versions.toml`.
- `backend/libs/route-core` nunca depende de frameworks. Veja o [desenho do sistema](docs/architecture.pt-BR.md).

## Dados pessoais

Posições de GPS são dados pessoais (LGPD). **Nunca** coloque gravações reais, chaves ou senhas em uma issue, um commit
ou um teste. Use dados inventados: `make simulate` cria trajetos.

## Licença e conduta

O que você envia é distribuído sob a [licença Apache 2.0](LICENSE). Quem participa segue o
[código de conduta](CODE_OF_CONDUCT.pt-BR.md).
