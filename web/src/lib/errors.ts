import type { Language } from './i18n'

/** The server writes its messages in English. These are the ones a person using this page can run into, in Portuguese. */
const PORTUGUESE: [RegExp, string][] = [
  [/^no route was found for leg (\d+)$/, 'nenhuma rota encontrada no trecho $1'],
  [/^a point of leg (\d+) is not near any road of the map$/, 'um ponto do trecho $1 está longe de qualquer via do mapa'],
  [/^point (\d+) is not near any road of the map$/, 'o ponto $1 está longe de qualquer via do mapa'],
  [/^the route took longer than .+$/, 'o cálculo da rota demorou demais'],
  [/^the server is busy computing other routes$/, 'o servidor está ocupado calculando outras rotas; tente de novo'],
  [/^too many requests$/, 'pedidos demais em pouco tempo; tente de novo'],
  [/^missing or invalid API key$/, 'chave de acesso ausente ou errada'],
  [/^solver '(.+)' cannot answer now$/, 'o solver $1 não pode responder agora'],
  [/^there is no solver named '(.+)'$/, 'não existe o solver $1'],
  [/^solver '(.+)' does not support vehicle .+$/, 'o solver $1 não atende este veículo'],
  [/^solver '(.+)' cannot avoid areas$/, 'o solver $1 não evita zonas'],
  [/^area (\d+) is not a valid polygon: its sides must not cross$/, 'a zona $1 é inválida: os lados não podem se cruzar'],
  [/^at most (\d+) areas to avoid$/, 'no máximo $1 zonas a evitar'],
  [/^at most (\d+) points per route$/, 'no máximo $1 paradas por rota'],
  [/^a route needs at least two points$/, 'uma rota precisa de pelo menos duas paradas'],
  [/^the height must be from .+$/, 'a altura deve ir de 0,5 a 6 metros'],
  [/^the width must be from .+$/, 'a largura deve ir de 0,5 a 5 metros'],
  [/^the weight must be from .+$/, 'o peso deve ir de 0,1 a 100 toneladas'],
  [/^the database is not available$/, 'o banco de dados está fora do ar'],
  [/^request body is too large$/, 'o conteúdo enviado é grande demais'],
  [/^malformed request$/, 'pedido mal formado'],
  [/^the file is neither a valid GPX nor a valid track JSON$/, 'o arquivo não é um GPX nem um JSON de trajeto válido'],
  [/^the file has no positions with time$/, 'o arquivo não tem posições com horário'],
  [/^unknown version of the track JSON: (.+)$/, 'versão desconhecida do JSON de trajeto: $1'],
  [/^a recording holds at most (\d+) positions$/, 'uma gravação guarda no máximo $1 posições'],
  [/^the recording no longer receives positions$/, 'a gravação não recebe mais posições'],
  [/^no segment has enough passages to learn a speed$/, 'nenhum trecho tem passagens suficientes para aprender uma velocidade'],
  [/^no such (route|job|recording|calibration)$/, 'não encontrado'],
  [/^the job has already finished$/, 'o pedido já terminou'],
]

/** The message in the chosen language; one not listed stays as the server wrote it. */
export function explain(message: string, language: Language): string {
  if (language !== 'pt') return message
  const found = PORTUGUESE.find(([pattern]) => pattern.test(message))
  return found ? message.replace(found[0], found[1]) : message
}
