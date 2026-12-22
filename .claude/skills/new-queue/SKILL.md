---
name: new-queue
description: Cria uma nova implementação da fila de pedidos (ex. RabbitMQ). Use ao trocar ou adicionar tecnologia de fila.
---

Contrato: a fila só entrega identificadores, ao menos uma vez. Situação, limite de tamanho, prazo e tentativas são
regras de `route-core` (seção 7 do desenho).

1. Crie `backend/libs/route-queue/<nome>-queue` e implemente `RouteJobQueue`.
2. Inclua em `backend/settings.gradle.kts` e em `backend/services/route-app`, escolhida por `route.queue.type=<nome>`.
3. Estenda `RouteJobQueueContract` (testFixtures de `route-core`) em um teste com Testcontainers.
4. Se precisar de serviço novo, adicione-o ao Compose em um perfil próprio.
5. Atualize o desenho nos dois idiomas. Rode a skill `verify`.
