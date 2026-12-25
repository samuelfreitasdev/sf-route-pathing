[English](SECURITY.md)

# Política de segurança

## Relatar uma vulnerabilidade

Vulnerabilidade é uma falha que alguém poderia usar para causar dano. **Não a relate em uma issue pública.** Use o
[formulário de aviso privado](https://github.com/samuelfreitasdev/sf-route-pathing/security/advisories/new): só quem mantém o projeto vê.

Diga o que acontece, como reproduzir e qual versão (commit) você usou. Não inclua posições reais, chaves ou senhas. Este
é um projeto pessoal: não há prazo prometido de resposta, mas os avisos são lidos e respondidos.

## Versão atendida

Só o código mais recente da `main` recebe correções.

## Antes de expor o sistema

Ele foi feito para rodar em uma máquina. Ainda não tem HTTPS (a criptografia dos endereços web), e a porta 8081, de
saúde e métricas, não pede chave. Não o publique na internet como está.
