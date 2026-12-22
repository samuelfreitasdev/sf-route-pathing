---
paths:
  - "backend/services/route-app/**"
---

# API

- Endereços sob `/api/v1`. Mudança incompatível vai para `/api/v2`.
- Toda chamada exige `X-API-Key`; sem chave válida, `401`. Chave nunca vai para log nem para o git.
- Erros em *Problem Details* (RFC 9457).
- JSON em `camelCase`, com a unidade no nome (`distanceMeters`). Datas ISO 8601 em UTC.
- Caminhos em GeoJSON: a ordem é longitude, latitude.
- Contrapressão em tudo: `429` com `Retry-After`, `413` para excesso, `503` quando algo essencial caiu. Nenhum buffer
  sem limite.
