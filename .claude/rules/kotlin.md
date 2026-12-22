---
paths:
  - "backend/**/*.kt"
  - "backend/**/*.kts"
---

# Kotlin e código assíncrono

- Tudo que faz I/O é `suspend` ou `Flow`. Nada de `runBlocking` fora de testes.
- Trabalho bloqueante fica isolado em um dispatcher próprio e limitado.
- O cálculo do GraphHopper roda em `runInterruptible`. A interrupção só tem efeito se a função de peso a conferir
  (`createWeightingFactory`); cada cálculo também leva `timeout_ms`.
- Nunca engula `CancellationException`.
- Logging com `KotlinLogging.logger {}`, nunca `println`.
- Imports explícitos, sem curinga.
