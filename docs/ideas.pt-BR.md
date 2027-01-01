[English](ideas.md)

# Ideias para decidir

Funcionalidades que surgiram durante a construção. **Nada daqui está aprovado.** Marque a decisão na última coluna.

| Ideia | Por que ajudaria | Esforço | Decisão |
|---|---|---|---|
| Chaves de acesso no banco, com tela para criar e revogar | Revogar sem reiniciar; previsto no desenho e ainda não feito | Médio | |
| Prazo para apagar rotas e pedidos antigos | Rotas guardam coordenadas, que são dados pessoais (LGPD) | Pequeno | |
| Busca de endereço por nome | Digitar "Praça do Ferreira" em vez de clicar no mapa | Médio | |
| Instruções curva a curva ("vire à direita") | Serve a motoristas e impressiona na apresentação; o GraphHopper já sabe gerar | Pequeno | |
| Rotas alternativas entre dois pontos | Comparar opções, não só solvers | Pequeno | |
| Melhor ordem das paradas | Útil para entregas; está fora do escopo atual | Grande | |
| Área alcançável em N minutos (isócrona) | Visual forte e útil para planejar atendimento | Médio | |
| Comparação lado a lado dos solvers em tabela e gráfico | Mostra o valor de ter vários solvers | Pequeno | |
| Link para compartilhar uma rota | Facilita mostrar um resultado a outra pessoa | Pequeno | |
| Servidor próprio de imagens do mapa | O servidor público do OpenStreetMap não é para uso pesado | Médio | |
| HTTPS e endereço público | Obrigatório antes de expor na internet | Médio | |
| Verificação automática a cada envio de código (CI) | Impede que um erro chegue ao repositório | Pequeno |Feita |
| Avisos dos alertas por e-mail ou mensagem | Hoje os alertas só aparecem no Prometheus | Pequeno | |
| O banco avisar a mudança de um pedido (LISTEN/NOTIFY) | O acompanhamento e a fila deixam de consultar o tempo todo | Médio | |
| Guardar zonas no servidor, com nome, para todos os usuários da mesma origem | Hoje ficam só no navegador | Médio | |
| Editar os cantos de uma zona e desenhar zona circular | Ajustar sem desenhar de novo | Pequeno | |
| Zona que só encarece (evitar se possível) em vez de proibir | Não falha quando não há outro caminho | Pequeno | |
| Zonas que valem em dias e horários | Rodízio e restrição de caminhões no centro | Médio | |
| Importar zonas de um arquivo GeoJSON | Trazer áreas que já existem em outros sistemas | Pequeno | |
| Exportar e apagar todas as gravações de uma vez | Atende pedidos sobre dados pessoais (LGPD) | Pequeno | |
| Reencaixar uma gravação depois de atualizar o mapa | Recupera as que falharam sem importar de novo | Pequeno | |
| Ajustar a tolerância do encaixe pela precisão informada no arquivo | Melhora o encaixe de aparelhos muito bons ou muito ruins | Médio | |
| Trecho sem gravação usar a média dos trechos parecidos (mesmo tipo de rua) | Reduz o erro onde ninguém passou | Médio | |
| Publicar velocidades automaticamente de tempos em tempos | Hoje é um botão | Pequeno | |
| Ver no mapa os trechos com velocidade aprendida, por cor | Mostra onde há dado e onde o mapa erra | Médio | |
| Segundo solver lendo o mapa por conta própria (OSRM ou osm2pgrouting) | Comparar leituras diferentes do mapa, e não só dois cálculos sobre a mesma | Médio | |
| O app enviar o trajeto direto ao sistema, sem passar por arquivo | Menos passos; exige guardar a chave no celular e HTTPS | Médio | |
| Gravação visível na tela bloqueada e na Ilha Dinâmica (*Live Activity*) | A pessoa vê que está gravando e o tempo sem abrir o app | Médio | |
| Ícone do app em camadas (ferramenta Icon Composer, da Apple) | Acompanha melhor o visual atual do iOS | Pequeno | |
| Considerar comprimento, peso por eixo e carga perigosa | Mais restrições de caminhão respeitadas; muda o grafo e há poucos dados no mapa | Médio | |
| Avisar na rota quando ela passa perto de vias sem limite anotado | A pessoa não confia demais num mapa incompleto | Médio | |
| Tornar configurável o número de conexões do solver pgRouting (hoje 4) e medir | Pode aumentar quantas rotas por segundo ele atende | Pequeno |Feita |
