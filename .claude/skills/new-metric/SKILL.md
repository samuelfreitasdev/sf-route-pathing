---
name: new-metric
description: Cria uma métrica e a coloca em um painel do Grafana. Use ao medir algo novo ou mudar um painel.
---

1. Registre a métrica com Micrometer, com nome começando por `route.` e unidade clara.
2. Rótulos com poucos valores possíveis (solver, veículo, resultado). Nunca coordenadas, identificadores ou chaves.
3. Edite o painel em `infra/observability/grafana/dashboards/*.json`. O Grafana carrega os arquivos ao subir; mudança
   feita só na tela se perde, então exporte o JSON e grave no arquivo.
4. Confira que o nome usado no painel é o que o Prometheus expõe.
