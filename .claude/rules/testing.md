---
paths:
  - "**/src/test/**"
---

# Testes

- JUnit 6, nomes entre crases que descrevem o caso: o que entra e o que se espera.
- Toda correção começa por um teste que falha.
- Domínio testado sem infraestrutura; integração com Testcontainers.
- Todas as implementações de fila passam pelo mesmo conjunto de testes.
- Dados de teste pequenos e inventados. Nunca gravações reais de GPS.
