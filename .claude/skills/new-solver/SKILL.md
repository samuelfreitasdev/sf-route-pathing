---
name: new-solver
description: Cria um novo Solver de rotas como módulo próprio. Use ao pedir um novo solver ou motor de cálculo.
---

Se o solver souber contornar regiões (`RouteRequest.avoid`), declare `avoidsAreas = true` e teste; senão, não declare.

1. Crie `backend/libs/route-solvers/<nome>-solver`, copiando o `build.gradle.kts` do `haversine-solver`.
2. Inclua em `backend/settings.gradle.kts` e nas dependências de `backend/services/route-app`.
3. Implemente `Solver` no pacote `br.com.sf.route.solver.<nome>`: `name` único, veículos atendidos, cancelável.
4. Crie um `SolverProvider` e registre em
   `src/main/resources/META-INF/services/br.com.sf.route.core.solver.SolverProvider` (sem isso o solver não aparece).
5. Teste o cálculo e o cancelamento. Rode a skill `verify`.
6. Atualize a tabela de módulos no `CLAUDE.md` e no desenho.
