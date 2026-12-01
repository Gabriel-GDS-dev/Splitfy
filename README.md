# Splitfy

API de um sistema de música, desenvolvida em equipe como uma aplicação Spring Boot com um banco PostgreSQL. O projeto usa Spring Data JPA e Flyway. O código da aplicação está na pasta [`Splitfy/`](Splitfy/).

Este README descreve a versão integrada dos módulos da equipe. O Documento de Análise e o DER já foram entregues, conforme informado pela equipe. A segunda entrega foi alterada para conter somente o script de criação do banco, com prazo em 22/10/2026. As funcionalidades citadas abaixo podem continuar evoluindo sem antecipar etapas futuras.

## Como executar

Para publicar a aplicação completa na Vercel com Prisma Postgres, consulte
[`docs/vercel.md`](docs/vercel.md).

Para instalar o site como aplicativo em celular ou computador, consulte
[`docs/pwa.md`](docs/pwa.md). As integrações e os arquivos MP3 são descritos em
[`docs/integracoes-musicais.md`](docs/integracoes-musicais.md).

Requisitos: Java 21 ou superior e PostgreSQL. O projeto inclui o Maven Wrapper, então não é necessário instalar o Maven separadamente.

1. Tenha um banco PostgreSQL chamado `Splitfy`, ou ajuste a URL de conexão para o nome do seu banco.
2. Confira usuário, senha e URL em [`application.properties`](Splitfy/src/main/resources/application.properties). Para usar uma senha local sem editar esse arquivo, defina `SPRING_DATASOURCE_PASSWORD` no ambiente. Também é possível definir `SPRING_DATASOURCE_USERNAME` e `SPRING_DATASOURCE_URL`.
3. Defina uma chave para assinar os JWTs. No PowerShell, gere uma chave para o ambiente local antes de iniciar a aplicação:

   ```powershell
   $env:SPLITFY_JWT_SECRET = [Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
   ```

4. Na pasta `Splitfy/`, execute:

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

O Flyway aplica as migrations de [`db/migration`](Splitfy/src/main/resources/db/migration/) na inicialização. A API fica em `http://localhost:8080/api`. Para rodar a suíte de testes Java, use `.\mvnw.cmd test` na mesma pasta; os testes de integração dessa suíte usam H2 e não substituem uma validação com PostgreSQL.

Abra o frontend em [http://localhost:8080/](http://localhost:8080/), com a aplicação em execução. Clique em **Entrar** e informe o e-mail e a senha de um usuário existente. A sessão fica nesta aba; sair ou expirar o token exige novo login. USER acessa a biblioteca e seu histórico; a administração de usuários e alterações do catálogo exigem ADMIN.

Os testes de autenticação da interface podem ser executados com Node.js: `node --test src/test/frontend/auth.test.cjs`, dentro de `Splitfy/`.

Para executar todos os testes da interface, use `node --test src/test/frontend/*.test.cjs` na mesma pasta. O relatório da conferência de 03/11/2026, incluindo cenários HTTP com PostgreSQL 18 isolado, está em [`apresentacao/validacao-readme.md`](apresentacao/validacao-readme.md).

Obs, Link para o Vercel:

```
   splitfy-kappa.vercel.app
   ```

## Responsabilidades e estado atual

### Testar pelo Swagger

Abra [Swagger UI](http://localhost:8080/swagger-ui/index.html). A opção `splitfy-completo` reúne todas as APIs, incluindo gêneros e músicas; os grupos individuais continuam disponíveis.
Em qualquer grupo, execute `POST /api/auth/login` com seu e-mail e senha. Copie o campo `tokenAcesso`, clique em **Authorize** e cole somente o token, sem `Bearer` e sem URL. A autorização é mantida ao trocar de grupo e recarregar a página; após expirar, faça login novamente.
Uma resposta **401** indica token ausente, inválido ou expirado. **403** indica falta de permissão: consultar usuários e alterar o catálogo exige ADMIN. Informe IDs existentes no banco; `0` no exemplo não representa um registro cadastrado.

Cada integrante mantém sua seção abaixo. **"Banco disponível"** significa que a tabela já tem migration; **"API disponível"** significa que há código Java para atender requisições nesta branch. A presença da tabela, por si só, não indica que o CRUD esteja implementado.

### Luis Gabriel — segurança e histórico de reprodução

- **Banco disponível:** a migration `V10__create_historico_reproducao.sql` define usuário, música, data/hora e índice para consulta por usuário.
- **Base de IA:** `V14__create_ia_uso.sql` registra tentativas, sucesso e tokens por usuário/recurso. A numeração `V11` sugerida no plano já estava ocupada no projeto. `IA_ENABLED=false` por padrão; para habilitar, defina `IA_ENABLED=true`, `IA_API_KEY` e, opcionalmente, `IA_MODELO` no ambiente do servidor. A chave nunca vai para o frontend. O cliente usa a [Responses API](https://developers.openai.com/api/reference/resources/responses/methods/create) com saída JSON estruturada, timeout de 15 s e até uma nova tentativa em falhas temporárias. `IaService.gerarJson` é o ponto de integração dos demais módulos; testes usam cliente falso.
- **Cota e auditoria:** limites diários de 20 chamadas USER e 100 ADMIN (inclusive tentativas com falha), configuráveis por `splitfy.ia.limite-user` e `splitfy.ia.limite-admin`. Respostas idênticas do mesmo usuário ficam em cache de memória por até 10 minutos e não consomem outra chamada. `GET /api/ia/status` exige login e informa `habilitado`; `GET /api/admin/ia/uso?de=&ate=` exige ADMIN e agrega chamadas e tokens por dia/recurso. Erros da base usam `codigo` e `mensagem` (`LIMITE_IA`, `IA_DESABILITADA`, `IA_INDISPONIVEL`). O grupo Swagger é `ia-personalizacao`.
- **Recomendações:** `GET /api/usuarios/{usuarioId}/recomendacoes?limite=20&personalizar=true` aceita o próprio usuário ou ADMIN, com limite de 1 a 50. A personalização exige esse parâmetro explícito: usa histórico e curtidas para encontrar usuários com músicas em comum e recomendar faixas ainda não ouvidas/curtidas. Sem correspondência, usa o gênero favorito ou a popularidade do catálogo. Sem `personalizar=true`, retorna apenas músicas populares sem ler o histórico. Esta primeira versão usa apenas SQL e motivos fixos; não envia dados pessoais ao provedor. A preferência persistente prevista para Airon ainda não existe no esquema atual e deve substituir o parâmetro quando for integrada.
- **Anti-abuso:** plays da mesma música pelo mesmo usuário em menos de 10 segundos retornam HTTP 200 com `registrado:false`; o contador e o histórico não mudam. O primeiro play retorna `registrado:true`. Os demais campos da resposta permanecem os da música, usados pelo frontend atual.
- **Exemplos e validação:** [`ia.http`](Splitfy/http/ia.http), [`ia-uso.http`](Splitfy/http/ia-uso.http) e [`recomendacoes.http`](Splitfy/http/recomendacoes.http). Os testes automatizados cobrem autorização, recomendações, proteção do play, cota concorrente e cliente HTTP simulado. As migrations V1 a V14 e os testes de integração foram executados também em PostgreSQL 17 descartável.
- **API disponível nesta branch:** `POST /api/musicas/{id}/play` recebe `{"usuarioId": 1}`, incrementa o contador da música e grava uma reprodução na mesma transação. `GET /api/usuarios/{usuarioId}/historico` lista as reproduções da mais recente para a mais antiga; o parâmetro opcional `limite` vai de 1 a 100, com padrão 20.
- **Pré-requisito:** usuário e música precisam existir no banco. Nesta etapa, o ID do usuário é informado na requisição. O histórico registra e consulta reproduções; não oferece atualização ou exclusão de registros.
- **Validação:** exemplos em [`historico-reproducao.http`](Splitfy/http/historico-reproducao.http). O histórico, o contador e o desfazimento conjunto em caso de falha foram verificados em PostgreSQL 17.4 temporário.
- **Segurança:** `POST /api/auth/login` recebe `{"email":"usuario@exemplo.com","senha":"suaSenha"}` e devolve `tokenAcesso`, `tipo` (`Bearer`) e `expiraEmSegundos` (3600). Envie `Authorization: Bearer <tokenAcesso>` nas demais chamadas da API. O token é assinado com `SPLITFY_JWT_SECRET`; não há refresh token.
- **Senhas e papéis:** novos cadastros e alterações de senha usam BCrypt. Senhas antigas em texto puro são convertidas para BCrypt no primeiro login correto. `POST /api/usuarios` permanece público para cadastrar usuários USER; somente um ADMIN autenticado pode atribuir ADMIN. Para preparar o primeiro administrador em um banco novo, cadastre um usuário e promova-o diretamente no banco com `UPDATE usuario SET role = 'ADMIN' WHERE email = 'usuario@exemplo.com';`, depois faça login novamente.
- **Autorização:** listar, consultar, atualizar e ativar/desativar usuários, além de alterar o catálogo, exige ADMIN. Histórico e play aceitam o próprio usuário ou ADMIN. Os demais endpoints da API exigem um token válido. Alterações de role ou desativação passam a valer para tokens já emitidos quando eles expirarem. O frontend envia o token obtido no login, trata a expiração da sessão e evita consultas administrativas para contas USER.
- **Validação:** exemplos em [`autenticacao.http`](Splitfy/http/autenticacao.http) e [`historico-reproducao.http`](Splitfy/http/historico-reproducao.http).

### Gabriel — gênero e música

- **IA e importação no backend:** sugestão/aplicação de gênero em `POST /api/musicas/{id}/classificar-genero` (ADMIN), busca inteligente em `POST /api/musicas/busca-inteligente` (USER/ADMIN) e fluxo de prévia, criação, continuação, consulta e cancelamento em `/api/importacoes` (ADMIN). Importação por álbum com deduplicação por ID externo e registro de erros por faixa. A migration de catálogo inteligente é V16 na integração completa.
- **Configuração e integração:** IA opcional, desligada por padrão; sem provedor usa tags e busca comum. Interfaces permitem integração posterior com a base de IA e os serviços de catálogo dos demais integrantes. Veja [contratos, configuração e validação](docs/ia-generos-musicas.md). Exemplos `.http` na pasta `Splitfy/http/` e endpoints no grupo Swagger `generos-e-musicas`.
- **Banco disponível:** migrations `V5__create_genero.sql` e `V6__create_musica.sql`.
- **API disponível nesta branch:** cadastro, consulta, atualização e exclusão de gêneros em `/api/generos` e de músicas em `/api/musicas`. A música possui busca por título, gênero e álbum. O play simulado fica em `/api/musicas/{id}/play` e recebe a integração com o histórico descrita na seção de Luis Gabriel.
- **Integração:** cadastrar uma música exige um álbum e um gênero existentes. A API valida essas referências antes de salvar.
- **Swagger:** com `SplitfyApplication` em execução, abra [Swagger UI](http://localhost:8080/swagger-ui.html). O grupo `generos-e-musicas` documenta o catálogo de gêneros e músicas, incluindo filtros, exemplos JSON, respostas e registro de reprodução. Outros grupos documentam os demais módulos, e `splitfy-completo` reúne a API integrada. As interfaces `GeneroControllerDoc` e `MusicaControllerDoc` seguem o padrão do exemplo fornecido; o projeto usa springdoc 3.1.1 e Spring Boot 4.
- **Execução local no IntelliJ:** `application.properties` importa opcionalmente `application-local.properties`. Esse arquivo fica fora do Git e pode definir `splitfy.jwt.secret` com uma chave aleatória de pelo menos 32 bytes. A variável `SPLITFY_JWT_SECRET`, quando informada, tem prioridade na configuração local. Em outra máquina, configure a variável conforme as instruções acima ou crie seu próprio arquivo local; não publique a chave.
- **Autenticação no Swagger:** em **Select a definition**, selecione **seguranca-historico**. Em **Autenticação → POST /api/auth/login → Try it out**, informe o `email` e a `senha` de um usuário existente e clique em **Execute**. Na resposta 200, copie somente o valor de `tokenAcesso`, sem aspas. Volte para **generos-e-musicas**, abra **Authorize**, remova o valor antigo com **Logout** se houver e cole somente o token, sem `Bearer` e sem URL. Confirme com **Authorize → Close**. O endereço `/.well-known/oauth-protected-resource` é metadado da API, não um token. O login no site não autoriza automaticamente o Swagger. Consultas exigem USER ou ADMIN; cadastro, edição e exclusão exigem ADMIN. Em `/play`, USER informa seu próprio `usuarioId`; ADMIN pode informar outro usuário.
- **OpenAPI:** JSON do catálogo em `/v3/api-docs/generos-e-musicas`, autenticação/histórico em `/v3/api-docs/seguranca-historico` e documentação geral em `/v3/api-docs`. A configuração OpenAPI base é compartilhada; cada grupo delimita suas rotas. A interface e a documentação são públicas; os endpoints da API mantêm a autorização existente.
- **Validação:** `SwaggerIntegracaoTest` verifica as 21 operações do grupo, contratos, autenticação Bearer, abertura pública do Swagger e proteção da API. A suíte completa passou com 201 testes; o recorte de catálogo inteligente e Swagger passou com 25 testes em PostgreSQL 18.3 descartável. Veja as condições e limites em [IA de gêneros e músicas](docs/ia-generos-musicas.md). Execute `mvnw.cmd test` dentro da pasta `Splitfy`.

### Karen — artista e álbum

- **Banco disponível:** migrations `V3__create_artista.sql` e `V4__create_album.sql`.
- **API disponível:** CRUD de artistas em `/api/artistas` e de álbuns em `/api/albuns`. Também estão disponíveis `/api/artistas/{id}/albuns` e `/api/albuns/{id}/musicas`.
- **Regras:** um artista com álbuns e um álbum com músicas não podem ser excluídos antes de suas dependências.
- **Id externo (importação):** `V15__add_id_externo_artista_album.sql` acrescenta `fonte_externa` (até 20) e `id_externo` (até 64) em `artista` e `album`, com índice único em `(fonte_externa, id_externo)`. Cadastros manuais continuam com as duas colunas nulas. A numeração `V12` sugerida no plano já estava ocupada no `main`.
- **Catálogo externo:** fonte MusicBrainz (aberta, sem chave). `MusicBrainzClient` implementa `CatalogoExternoClient` (`buscarArtistas`, `listarAlbuns`, `obterAlbumComFaixas`), manda o User-Agent `Splitfy/1.0 ( contato )`, faz uma chamada por vez com intervalo mínimo de 1,1 s, tenta de novo uma vez quando o MusicBrainz responde 503 (limite) e guarda cache de 1 hora. O contato vem de `MUSICBRAINZ_CONTATO` (padrão: URL do repositório). Só álbuns de estúdio são listados (ao vivo, coletâneas e remixes ficam de fora), percorrendo até 5 páginas de 100. As faixas vêm da edição oficial mais antiga, com disco, número, duração em ms e o id da gravação. Capas são apenas links do Cover Art Archive; se não carregarem, o front usa a arte padrão. Listar um artista grande leva alguns segundos na primeira vez (cerca de 1 s por página).
- **API (ADMIN):** `GET /api/catalogo-externo/artistas?q=`, `GET /api/catalogo-externo/artistas/{idExterno}/albuns` e `GET /api/catalogo-externo/albuns/{idExterno}`. Nenhum deles grava; todos marcam `jaCadastrado` e `idLocal`. Erros trazem `codigo`: `PARAMETRO_INVALIDO` (400), `NAO_ENCONTRADO_NO_CATALOGO_EXTERNO` (404) e `CATALOGO_EXTERNO_INDISPONIVEL` (503). O formato de erro do catálogo ganhou o campo `codigo`, nulo nos erros antigos.
- **Para a importação (Gabriel):** `ArtistaImportService.resolverOuCriar(ArtistaExterno)` e `AlbumImportService.resolverOuCriar(AlbumExterno, Artista)` procuram primeiro pelo id externo, depois pelo nome normalizado entre os cadastros manuais (sem acento, sem pontuação e, no álbum, sem marcas como "Remastered" ou "Deluxe"), que passam a ficar vinculados, e só então criam. São idempotentes. Para a prévia, `encontrarExistentes(...)` devolve o que já existe sem gravar nada. Ano fora de 1900 até o ano atual fica nulo, e textos são cortados no tamanho das colunas.
- **Duplicatas e mesclagem (ADMIN):** `GET /api/artistas/duplicatas?limiar=0.85&usarIa=false` compara nomes normalizados por Levenshtein e devolve até 100 pares com `classificacao` (`PROVAVEL` ≥ 0,90, `REVISAR` de 0,75 a 0,90, `POUCO_PROVAVEL`) e `destinoSugeridoId`. Artistas com ids diferentes na mesma fonte são homônimos e não aparecem. Com `usarIa=true`, até 20 pares `REVISAR` vão para `IaService` (recurso `duplicatas-artista`, cota do ADMIN). A IA só sugere `mesmoArtista`, `confianca` e `motivo`, e o backend descarta pares que ele não enviou. Se a IA estiver desligada ou falhar, a lista sai do mesmo jeito, com `avisoIa` (`IA_DESABILITADA`, `IA_INDISPONIVEL` ou `LIMITE_IA`). `POST /api/artistas/mesclar` com `{"origemId":7,"destinoId":1}` move os álbuns da origem para o destino e exclui a origem numa transação. Se só a origem tiver id externo, ele passa para o destino. Álbuns com o mesmo título não são fundidos (isso mexeria nas músicas); eles aparecem em `avisos`. Repetir a mesclagem devolve 404.
- **Swagger e exemplos:** grupo `ia-e-importacao` (e `splitfy-completo`); exemplos em [`catalogo-externo.http`](Splitfy/http/catalogo-externo.http).
- **Validação:** `TextoNormalizadoTest`, `MusicBrainzClientTest` (HTTP simulado: User-Agent, intervalo, cache, paginação, escolha da edição, 404/503) e `CatalogoExternoIntegracaoTest` (MockMvc + H2, com catálogo e IA falsos: papéis, `jaCadastrado`, idempotência, duplicatas com e sem IA, mesclagem e Swagger). Nenhum teste chama o MusicBrainz ou a IA de verdade. O cliente também foi executado contra o MusicBrainz real (Radiohead: 10 álbuns de estúdio entre 388 registros; OK Computer com 12 faixas). As migrations V1 a V15 foram aplicadas do zero em um PostgreSQL 18.1 descartável, e os 213 testes passaram nesse banco. O índice único e a regra de fonte/id preenchidos juntos foram conferidos direto no PostgreSQL.

### Airon — usuário e perfil

- **Banco disponível:** migrations `V1__create_usuario.sql` e `V2__create_perfil.sql`. A tabela `usuario` já permite a referência usada pelo histórico.
- **API disponível:** cadastro, consulta, atualização e desativação de usuários em `/api/usuarios`. A reativação usa `PATCH /api/usuarios/{id}/ativar`.
- **Perfil:** CRUD em `/api/usuarios/{usuarioId}/perfil`, com um perfil por usuário.

### Victor — playlist e avaliação/curtida

- **Banco disponível:** migrations `V7__create_playlist.sql`, `V8__create_playlist_musica.sql` e `V9__create_avaliacao.sql`.
- **API disponível:** CRUD de playlists em `/api/playlists`, listagem por usuário em `/api/usuarios/{usuarioId}/playlists` e inclusão/remoção de músicas em `/api/playlists/{id}/musicas`.
- **Avaliação/curtida:** operações em `/api/avaliacoes` e contagem de curtidas em `/api/avaliacoes/musicas/{musicaId}/curtidas`.
- **Banco (IA):** `V15__playlist_ia_moderacao.sql` adiciona `playlist.gerada_por_ia` (selo no front) e `playlist.moderacao_status` (`APROVADA` ou `EM_REVISAO`). A numeração `V14` sugerida no plano já estava ocupada pela base de IA; as próximas migrations do plano passam para V16 em diante. A avaliação (V9) só tem curtida e nota, sem texto livre, então a moderação foi aplicada ao nome e à descrição da playlist.
- **Playlist por pedido:** `POST /api/playlists/gerar` com `{"prompt":"treino pesado de 45 min","quantidade":15}` (5 a 30, padrão 15) usa o usuário do token e devolve `nomeSugerido`, `descricao`, `aviso`, `usouIa` e `musicas` (`id`, `titulo`, `artista`, `genero`). Não grava nada: o front salva com `POST /api/playlists` (enviando `"geradaPorIa": true`) e `POST /api/playlists/{id}/musicas`. O backend pré-seleciona até 150 candidatos do catálogo, pontuados pelos termos do pedido (gênero, artista, título, álbum) e pelas curtidas do usuário; a IA só escolhe IDs entre eles. IDs fora da lista e repetidos são descartados e o rascunho é completado com os melhores candidatos restantes. Para a IA vão apenas o pedido e os dados das músicas candidatas, nenhum dado pessoal. Com a IA desligada ou fora do ar, o rascunho é montado pelas regras (`usouIa:false`); se o catálogo for menor que a quantidade, `aviso` explica. Cota esgotada devolve 429 `LIMITE_IA`; pedido claramente ofensivo devolve 422 `CONTEUDO_REJEITADO`.
- **Moderação (`ModeracaoService`, serviço compartilhado):** `analisar(texto)` usa só regras; `analisar(texto, usuarioId, admin)` consulta a IA apenas quando as regras acham o texto suspeito; `exigirPublicavel(...)` lança 422 `CONTEUDO_REJEITADO` para texto reprovado. As listas ficam em `src/main/resources/moderacao/termos-bloqueados.txt` (reprova direto) e `termos-suspeitos.txt` (vai para a IA ou para revisão). Links em excesso e e-mail/telefone ficam em revisão. Criar ou editar playlist passa nome e descrição pela moderação: reprovado não é salvo; em revisão é salvo privado, com `moderacaoStatus: "EM_REVISAO"`, até o texto ser corrigido. Com `IA_ENABLED=false` nada é moderado, como na versão já entregue. O Airon pode reutilizar o serviço no perfil.
- **Autorização:** criar, editar e excluir playlists, adicionar/remover músicas e as operações de `/api/avaliacoes/{usuarioId}/...` aceitam apenas o próprio usuário do token ou ADMIN (antes o `usuarioId` do corpo não era conferido com o token). Outro usuário recebe 403.
- **Curtidas para outros módulos:** `AvaliacaoRepository.listarCurtidas(usuarioId)` devolve `musicaId` e `curtidoEm`, da mais recente para a mais antiga.
- **Exemplos e validação:** [`playlist-ia.http`](Splitfy/http/playlist-ia.http). `PlaylistGeracaoIntegracaoTest` e `ModeracaoServiceTest` usam `IaClient` falso e cobrem IDs inventados, repetidos, quantidade, falha da IA, autenticação e textos ofensivos/suspeitos.

## Como manter este README

Ao integrar uma parte nova, o responsável atualiza sua própria seção com o estado real do banco e da API, os endpoints disponíveis, as dependências de outros módulos e um exemplo de validação. Se mudar o modo de executar a aplicação, atualize também **Como executar**. Documente como concluído apenas o comportamento já presente e validado no código integrado.
## Integração da equipe — 30/11/2026

As alterações novas foram reunidas das branches `karen/catalogo-externo`,
`plalistiavictor`, `ResumoMensal`, `fix/playlist-privada` e do trabalho local em
`codex/reduce-hobby-cpu`, sobre a main atualizada. As branches históricas de
usuário/perfil e catálogo contêm estruturas antigas já substituídas na aplicação
integrada; elas não devem ser mescladas como cópias adicionais do projeto.

No site, **Para você** reúne recomendações, busca inteligente, geração e revisão
de playlists, resumo mensal e autorização para personalização do texto com IA.
**Gerenciar catálogo**, disponível para ADMIN, oferece busca de artistas e álbuns
no MusicBrainz, prévia das faixas, criação/consulta/continuação/cancelamento de
importações, classificação de gênero, revisão de duplicatas e consulta de uso da IA.
Cada clique em continuar processa um álbum; fechar o navegador não executa trabalho
em segundo plano. Guarde o número da importação para recuperar seu progresso.

Os recursos com regras locais funcionam com IA desabilitada. Para ativar o provedor,
configure somente no servidor `IA_API_KEY`, `IA_MODELO` e `IA_ENABLED=true`
(ou `SPLITFY_IA_ENABLED=true`). Importar metadados não fornece arquivos MP3;
a reprodução exige links de provedores ou áudio previamente cadastrado.

As migrations ficaram com versões únicas: V14 uso de IA, V15 IDs externos,
V16 importação/busca/classificação, V17 moderação de playlists e V18 resumo mensal.
As mudanças não foram aplicadas ao banco de produção nesta integração.

Validação local: 246 testes Java em H2, 31 testes Node do frontend e 20 testes
selecionados em PostgreSQL 18 passaram. A aplicação empacotada também foi aberta
no Edge automatizado, com PostgreSQL descartável: recomendações, busca, geração e
salvamento de playlist, resumo, preferência, classificação, duplicatas, consumo de
IA, permissões USER/ADMIN e telas de 1440 e 390 pixels. O fluxo visual de importação
foi validado com respostas controladas; importação e deduplicação no backend foram
cobertas pelos testes Java. Não foi feita chamada a modelo pago nem validada
reprodução real em Spotify/YouTube, disponibilidade ao vivo do MusicBrainz ou
execução em produção na Vercel.

O script `scripts/validar-integracao-front.cjs` exige Playwright, Edge, `psql`, a
aplicação em execução e um banco **descartável**. Defina `SPLITFY_TEST_DISPOSABLE=1`,
`SPLITFY_TEST_URL`, `SPLITFY_TEST_PSQL`, `SPLITFY_TEST_PGPORT`,
`SPLITFY_TEST_PGUSER` e `SPLITFY_TEST_PGDATABASE` conforme o ambiente. O script cria
usuários, promove um usuário de teste para ADMIN e grava dados fictícios. Salva o
resultado e capturas em `.codex-validation/`, fora do Git.

Após despausar a Vercel, confirme que o deployment usa o commit mais recente da
main e aguarde a inicialização e as migrations antes de testar. Esta integração
não despausou o projeto nem realizou publicação manual.

### Links automáticos na importação de álbuns

A importação pela tela **Gerenciar catálogo** busca links de reprodução no YouTube
e Spotify automaticamente, usando as integrações configuradas no servidor. Só
salva resultados compatíveis com os metadados; fontes indisponíveis ou sem
correspondência aparecem nos avisos da importação. Links existentes são preservados.
Para álbuns importados antes dessa correção, ADMIN pode clicar **Buscar links do
álbum** na tela Álbuns, ou tentar reproduzir uma faixa sem fonte para buscar e salvar
o link automaticamente. Reimportar a mesma edição também completa fontes ausentes
sem duplicar músicas. Veja os contratos em [IA de gêneros e músicas](docs/ia-generos-musicas.md).
