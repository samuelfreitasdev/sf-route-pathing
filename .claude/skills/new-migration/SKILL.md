---
name: new-migration
description: Cria uma migration Flyway para mudar tabelas. Use em qualquer mudança de schema.
---

1. Ache o último número em `backend/libs/route-repository/src/main/resources/db/migration`.
2. Crie `V<N>__descricao_em_ingles.sql`. Nunca edite uma migration já aplicada.
3. Não há geração de código: declare tabela e campos no adaptador jOOQ, ajuste os adaptadores e os testes.
4. Atualize a tabela de dados do desenho (seção 8). Rode a skill `verify`.
