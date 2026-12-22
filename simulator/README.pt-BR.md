[English](README.md)

# Simulador de trajetos

Inventa gravações de GPS sobre ruas de verdade, em Fortaleza, para testar o sistema sem dados de ninguém. Cada trecho de
rua recebe uma velocidade "verdadeira" que o resto do sistema não conhece. A velocidade de um trecho é a mesma em
todos os trajetos, e menor nos horários de pico, para conferir se o sistema a descobre a partir das gravações.

Precisa do [Python](https://www.python.org) 3.9 ou mais novo, sem instalar nada além dele. Com o sistema no ar:

```bash
make simulate SEED=1 TRIPS=3
```

- `SEED` escolhe os trajetos: o mesmo número gera os mesmos arquivos, desde que o mapa seja o mesmo.
- Os arquivos vão para `data/simulated/`, que não entra no git, e são importados no sistema.
- `truth-<SEED>.json` guarda as velocidades verdadeiras.
- `python3 simulator/simulate.py --help` mostra as outras opções (veículo, intervalo entre leituras, erro de posição).

Para medir o erro das previsões em trajetos novos, antes e depois de "Aprender com as gravações":

```bash
make evaluate TRIPS=50
```

Ele pede rotas sorteadas, fora do pico e no pico, e compara o tempo previsto com o tempo "verdadeiro" do mesmo caminho.

Os pedidos de rota que o simulador faz aparecem no histórico, porque ele usa a mesma chave que você.
