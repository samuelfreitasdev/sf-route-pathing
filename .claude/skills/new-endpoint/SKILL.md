---
name: new-endpoint
description: Adiciona ou altera um endereço da API REST seguindo os padrões do projeto.
---

1. Siga `.claude/rules/api.md`.
2. Regra de negócio em `route-core`; o controller só traduz HTTP, com funções `suspend`.
3. Defina os limites de carga e a resposta quando estourarem.
4. Teste: sucesso, `401`, entrada inválida e limite.
5. Acrescente as métricas (skill `new-metric`) e a linha na tabela de chamadas do desenho, nos dois idiomas.
