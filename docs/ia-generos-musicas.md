# IA de gêneros e músicas no backend

Implementação do escopo de Gabriel: orquestração da importação, classificação de gênero e busca inteligente. Os endpoints ficam no grupo Swagger `generos-e-musicas`. O frontend continua consumindo as APIs anteriores; a nova integração pode ser feita separadamente.

## Endpoints

Todas as chamadas exigem JWT. Importações e classificação exigem ADMIN; busca inteligente aceita USER ou ADMIN.

| Método e rota | Comportamento |
| --- | --- |
| `POST /api/importacoes/previa` | Consulta MusicBrainz e informa álbuns/faixas já cadastrados, sem gravar. |
| `POST /api/importacoes` | Grava a fila e retorna 202 e `Location`. Não inicia processamento em segundo plano. |
| `POST /api/importacoes/{id}/continuar` | Processa um álbum pendente, grava faixas e atualiza contadores. |
| `GET /api/importacoes/{id}` | Retorna progresso e erros. |
| `DELETE /api/importacoes/{id}` | Cancela os álbuns pendentes, preservando as faixas importadas. |
| `POST /api/musicas/{id}/classificar-genero` | Recebe `{"aplicar":false}` para sugerir; `true` para aplicar. |
| `POST /api/musicas/busca-inteligente` | Recebe `{"consulta":"rock do Radiohead","limite":20}`. |

Para prévia e criação, use `tipo` (`ALBUM` ou `ARTISTA`), `fonte` (`MUSICBRAINZ`) e `idExterno` (UUID do release-group ou artista). Na criação, `albunsSelecionados` contém IDs de release-groups pertencentes ao artista. Para `ALBUM`, a lista pode ser omitida. `resolverFontes` é ligado por padrão quando omitido; `classificarGenero` começa em `false`. A interface sempre solicita os links de reprodução. A API ainda aceita `resolverFontes=false` para importações deliberadamente limitadas a metadados.

```json
{
  "tipo": "ALBUM",
  "fonte": "MUSICBRAINZ",
  "idExterno": "b1392450-e666-3926-a536-22c65f834433",
  "resolverFontes": true,
  "classificarGenero": true
}
```

O identificador deve ser conferido no MusicBrainz antes de uma importação real. Os exemplos executáveis estão em `Splitfy/http/`.

## Importação e persistência

A migration nova é **V14**, pois V11 a V13 já existiam neste código. Ela acrescenta identificadores externos à música, tags externas, fila, erros e tabelas auxiliares do adaptador do catálogo. Não reutilize o V13 sugerido pelo PDF. Os próximos integrantes precisam combinar os próximos números a partir deste estado real.

Uma chamada de `continuar` executa uma transação por álbum, com savepoint por faixa: se uma inserção falhar no PostgreSQL, as faixas válidas continuam. Os erros ficam consultáveis. Uma falha completa do álbum desfaz esse álbum e registra seu erro em outra transação. O progresso pode terminar em `CONCLUIDA`, `CONCLUIDA_COM_ERROS`, `FALHOU` ou `CANCELADA`.

O índice único usa fonte e **track MBID da edição**; recording MBID pode se repetir em álbuns diferentes. Reimportar a mesma edição reaproveita as faixas já presentes e tenta completar os links das que ainda não têm fonte, quando a busca de fontes está ligada. A seleção prefere a edição oficial mais antiga disponível; se o catálogo externo mudar a edição escolhida, seus track MBIDs podem mudar e exigir revisão administrativa. A prévia recalcula o catálogo na execução; não é um snapshot imutável.

Um lock no banco serializa as importações para impedir duplicações entre requisições concorrentes e durante a resolução dos registros locais. Isso privilegia consistência neste projeto pequeno; não é uma fila distribuída de alto volume. O cancelamento aguarda a transação do álbum em execução e cancela apenas os pendentes.

O cliente externo tem timeout, cache limitado e intervalo mínimo de 1,1 segundo entre chamadas por instância. A prévia aceita até 20 álbuns por chamada; para discografias maiores, consulte as prévias dos álbuns individualmente. A fila aceita até 100 álbuns. A busca de links acontece antes da transação do álbum, sem manter conexão ou lock do banco enquanto aguarda as APIs. Ela acrescenta chamadas externas por faixa; o processamento continua sendo de um álbum por requisição.

## Gênero e busca

As tags trazidas pelo MusicBrainz são persistidas junto à faixa. A classificação tenta correspondência e aliases com os gêneros existentes. Em caso ambíguo, pode chamar a IA. Somente IDs do conjunto enviado e confiança entre 0,6 e 1 são aceitos. Sem evidência, retorna o gênero local `Sem classificação`, criado pela migration. `aplicar=false` preserva o gênero da música.

A busca recebe da IA termos de título, nomes de gêneros existentes e nomes de artistas. O backend valida tipos, tamanhos e gêneros e monta SQL parametrizado. Termos de título são combinados com AND; gêneros e artistas aceitam alternativas. Não há filtro de humor no esquema: pedidos como “calmo” dependem dos metadados existentes. Se não houver interpretação válida, busca pelo título usando a consulta original. O cache de interpretação dura 10 minutos, é limitado a 200 entradas e não armazena resultados do banco.

A resolução automática de fontes reutiliza `BuscaMusicalService` com as credenciais do servidor (`YOUTUBE_API_KEY` e/ou `SPOTIFY_CLIENT_ID` + `SPOTIFY_CLIENT_SECRET`). Entre os resultados do YouTube, compara título, duração, canal, indicação de áudio oficial e termos de cover/live/remix. No Spotify exige título normalizado igual, artista compatível e duração próxima. Salva os links de ambas as fontes quando disponíveis, validando seus formatos e preservando links já cadastrados. Sem candidato seguro ou diante de falha/cota do provedor, mantém a faixa e registra avisos na importação. Não há download de áudio nem geração de URLs por IA.

Para recuperar faixas antigas, ADMIN pode usar **Buscar links do álbum** na tela Álbuns; a interface processa uma faixa por chamada. Ao tentar tocar uma faixa sem fonte como ADMIN, o player também chama `POST /api/musicas/{id}/resolver-fontes`, salva os links encontrados e inicia a reprodução. Esse endpoint é restrito a ADMIN. USER utiliza as fontes já persistidas. Nenhuma migration nova é necessária.

## Configuração da IA

A aplicação inicia sem chave e a IA fica desligada por padrão. Tags e importação continuam disponíveis; a busca usa o título. Para habilitar o adaptador HTTP:

```powershell
$env:SPLITFY_IA_ENABLED = 'true'
$env:IA_API_KEY = '<sua chave definida apenas no ambiente>'
$env:IA_MODELO = '<modelo do provedor com suporte a JSON Schema estrito>'
$env:SPLITFY_IA_CATALOGO_LIMITE_DIARIO = '50'
```

O endpoint padrão é `https://api.openai.com/v1/chat/completions`. Para outro provedor compatível, configure `splitfy.ia.endpoint` (variável Spring `SPLITFY_IA_ENDPOINT`). O modelo não é escolhido automaticamente. O adaptador exige Chat Completions com `response_format.json_schema` estrito e timeout de 15 segundos; não repete automaticamente chamadas pagas. Um provedor sem esse contrato ativa a alternativa sem IA. A compatibilidade com a conta/modelo real precisa ser conferida com as credenciais do ambiente.

As chamadas enviam somente consulta, título, tags e nomes/IDs de gêneros. A autenticação não é enviada ao modelo. Respostas inválidas, falhas HTTP e indisponibilidade usam a alternativa sem IA; cota esgotada retorna 429 com `codigo=LIMITE_IA`. Toda tentativa ao provedor reserva uma unidade, inclusive tentativas que falham. O limite é por usuário e dia em America/Sao_Paulo, persistido em `catalogo_ia_uso`; o cache não gasta cota. Essa tabela registra tentativas do catálogo, não tokens ou custos do provedor.

## Integração com os outros integrantes

`CatalogoIaClient`, `CatalogoExternoClient` e `CatalogoImportResolver` são os pontos de substituição. A base compartilhada do Luis Gabriel e os serviços de importação da Karen não estavam neste checkout. Por isso, foram acrescentados adaptadores locais ao pacote do catálogo, sem implementar recomendações, resumos, playlists de IA, moderação ou mesclagem de artistas.

`LocalCatalogoImportResolver` mantém referências externas em tabela própria e reaproveita nomes/títulos normalizados. Nomes ambíguos retornam erro para revisão. Quando os serviços compartilhados estiverem disponíveis, substitua esses beans por adaptadores que deleguem a eles (remova os componentes locais ou marque o adaptador compartilhado como primário). Centralize também a cota nessa integração para não manter duas contagens. Não suponha que os nomes de classes sugeridos pelo PDF já existam.

## Validação

Conferência em 28/11/2026:

- Suíte completa: **201 testes**, sem falhas, erros ou testes ignorados, usando H2.
- Recorte de catálogo inteligente, clientes HTTP, pontuação e Swagger: **25 testes**, sem falhas ou erros, usando PostgreSQL **18.3** descartável.
- Migrations V1 a V14 aplicadas desde um banco vazio em PostgreSQL, todas com sucesso.
- Consulta manual ao MusicBrainz real retornou **HTTP 503** nesta execução. A disponibilidade externa e uma importação real não foram comprovadas; os contratos e o tratamento dessa indisponibilidade foram verificados com respostas controladas.
- Nenhum modelo pago foi acionado. A comunicação HTTP, saída JSON, cota e alternativas foram testadas com servidor local; falta configurar e validar a conta/modelo real do ambiente.

Na pasta `Splitfy/`, execute `./mvnw.cmd test`. Os testes novos usam catálogo e IA falsos; os testes HTTP dos clientes usam servidor local e chave fictícia. Nenhum teste automatizado chama uma API paga ou grava em produção.

Para repetir os testes novos com um PostgreSQL **descartável**, informe as propriedades de conexão e execute:

```powershell
.\mvnw.cmd '-Dtest=CatalogoInteligenteIntegracaoTest,ClientesCatalogoHttpTest,PontuacaoFonteMusicalTest,SwaggerIntegracaoTest' '-Dspring.datasource.url=jdbc:postgresql://127.0.0.1:55441/splitfy_ia_test' '-Dspring.datasource.driver-class-name=org.postgresql.Driver' '-Dspring.datasource.username=splitfy_ia' test
```

Os testes criam registros e um CHECK temporário de teste, portanto esse comando exige um banco descartável. Eles cobrem prévia sem escrita, reimportação, erro real de inserção com recuperação por savepoint, andamento por álbum, cancelamento, permissões, sugestão/aplicação de gênero, validação de saída da IA, busca, cache, cota, mapeamento MusicBrainz e alternativas sem provedor.

Referências de implementação: [MusicBrainz API](https://musicbrainz.org/doc/MusicBrainz_API), [limites e User-Agent](https://musicbrainz.org/doc/MusicBrainz_API/Rate_Limiting), [Chat Completions](https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create) e [saída estruturada](https://developers.openai.com/api/docs/guides/structured-outputs?api-mode=chat).
