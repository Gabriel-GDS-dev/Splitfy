// Executar somente contra banco descartável: cria e altera registros de teste.
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');
const assert = require('node:assert/strict');
const base = process.env.SPLITFY_TEST_URL || 'http://127.0.0.1:18080';
if (!process.env.SPLITFY_TEST_DISPOSABLE) throw Error('Defina SPLITFY_TEST_DISPOSABLE=1 e use um banco descartável.');
const results = [];
function sql(q) {
  return execFileSync(process.env.SPLITFY_TEST_PSQL || 'C:/Program Files/PostgreSQL/18/bin/psql.exe',
    ['-h','127.0.0.1','-p','55439','-U','splitfy_test','-d','splitfy_validation','-At','-c',q], {encoding:'utf8'}).trim();
}
async function req(label, method, path, expected, body, token, check) {
  const r = await fetch(base + path, {method, headers:{...(body ? {'Content-Type':'application/json'}:{}), ...(token ? {Authorization:'Bearer '+token}:{})}, body:body ? JSON.stringify(body):undefined});
  const text = await r.text(); let data; try {data=JSON.parse(text)} catch {data=text}
  try {assert.equal(r.status, expected, text); if(check) check(data); results.push({label,status:'PASS',http:r.status});}
  catch(e) {results.push({label,status:'FAIL',http:r.status,error:e.message}); console.error(label,e.message);}
  return data;
}
(async()=>{
  const userData = (nome,email) => ({nome,email,senha:'TesteLocal123!',dataNascimento:'2000-01-01'});
  await req('Frontend público','GET','/',200);
  await req('Swagger público','GET','/swagger-ui/index.html',200);
  for(const group of ['splitfy-completo','generos-e-musicas','seguranca-historico']) await req('OpenAPI '+group,'GET','/v3/api-docs/'+group,200);
  await req('API sem token','GET','/api/musicas',401);
  const a=await req('Cadastro público','POST','/api/usuarios',201,userData('Admin Teste','admin@validation.local'));
  const u=await req('Segundo cadastro USER','POST','/api/usuarios',201,userData('User Teste','user@validation.local'));
  await req('Cadastro público não atribui ADMIN','POST','/api/usuarios',401,{...userData('Ataque','ataque@validation.local'),role:'ADMIN'});
  assert.ok(sql("select senha_hash from usuario where id="+u.id).startsWith('$2'));
  results.push({label:'Senha persistida com BCrypt',status:'PASS'});
  sql("update usuario set role='ADMIN' where id="+a.id);
  await req('Login com senha incorreta','POST','/api/auth/login',401,{email:'user@validation.local',senha:'errada'});
  const login = async email => (await req('Login '+email,'POST','/api/auth/login',200,{email,senha:'TesteLocal123!'},null,d=>{assert.equal(d.tipo,'Bearer');assert.equal(d.expiraEmSegundos,3600)})).tokenAcesso;
  const admin=await login('admin@validation.local'), user=await login('user@validation.local');
  await req('Token inválido','GET','/api/musicas',401,null,user+'x');
  await req('USER não lista usuários','GET','/api/usuarios',403,null,user);
  await req('ADMIN lista usuários','GET','/api/usuarios',200,null,admin);
  await req('ADMIN consulta usuário','GET','/api/usuarios/'+u.id,200,null,admin);
  await req('ADMIN atualiza usuário','PUT','/api/usuarios/'+u.id,200,{...userData('Nome atualizado','user@validation.local'),role:'USER'},admin);
  const perfil='/api/usuarios/'+u.id+'/perfil';
  await req('Criar perfil','POST',perfil,201,{nomeExibicao:'Teste',bio:'Bio'},user);
  await req('Perfil único','POST',perfil,400,{nomeExibicao:'Duplicado'},user);
  await req('Consultar perfil','GET',perfil,200,null,user);
  await req('Atualizar perfil','PUT',perfil,200,{nomeExibicao:'Atualizado',bio:'Nova bio'},user);
  await req('Excluir perfil','DELETE',perfil,204,null,user);
  await req('USER não altera catálogo','POST','/api/generos',403,{nome:'Bloqueado'},user);
  const artista=await req('Criar artista','POST','/api/artistas',201,{nome:'Artista Teste',pais:'Brasil',inicioCarreira:'2020-01-01'},admin);
  const albumBody={titulo:'Álbum Teste',anoLancamento:2025,artistaId:artista.id};
  const album=await req('Criar álbum','POST','/api/albuns',201,albumBody,admin);
  const genero=await req('Criar gênero','POST','/api/generos',201,{nome:'Gênero Teste',descricao:'Teste'},admin);
  const musicBody={titulo:'Música Teste',duracaoSegundos:180,numeroFaixa:1,albumId:album.id,generoId:genero.id};
  await req('Música valida álbum','POST','/api/musicas',404,{...musicBody,albumId:999999},admin);
  await req('Música valida gênero','POST','/api/musicas',404,{...musicBody,generoId:999999},admin);
  const musica=await req('Criar música','POST','/api/musicas',201,musicBody,admin);
  for(const [tipo,obj,body] of [['artistas',artista,{nome:'Artista Atualizado',pais:'Brasil'}],['albuns',album,{...albumBody,titulo:'Álbum Atualizado'}],['generos',genero,{nome:'Gênero Atualizado',descricao:'Teste'}],['musicas',musica,{...musicBody,titulo:'Música Atualizada'}]]) {
    await req('Listar '+tipo,'GET','/api/'+tipo,200,null,user);
    await req('Consultar '+tipo,'GET','/api/'+tipo+'/'+obj.id,200,null,user);
    await req('Atualizar '+tipo,'PUT','/api/'+tipo+'/'+obj.id,200,body,admin);
  }
  for(const filter of ['titulo=Atualizada','albumId='+album.id,'generoId='+genero.id]) await req('Filtro música '+filter,'GET','/api/musicas?'+filter,200,null,user,d=>assert.ok(d.some(x=>x.id===musica.id)));
  await req('Álbuns por artista','GET','/api/artistas/'+artista.id+'/albuns',200,null,user,d=>assert.equal(d.content[0].id,album.id));
  await req('Músicas por álbum','GET','/api/albuns/'+album.id+'/musicas',200,null,user,d=>assert.equal(d[0].id,musica.id));
  await req('Não excluir artista com álbum','DELETE','/api/artistas/'+artista.id,409,null,admin);
  await req('Não excluir álbum com música','DELETE','/api/albuns/'+album.id,409,null,admin);
  await req('Play do próprio usuário','POST','/api/musicas/'+musica.id+'/play',200,{usuarioId:u.id},user,d=>assert.equal(d.reproducoes,1));
  await req('Segundo play','POST','/api/musicas/'+musica.id+'/play',200,{usuarioId:u.id},user,d=>assert.equal(d.reproducoes,2));
  await req('Histórico recente e limite','GET','/api/usuarios/'+u.id+'/historico?limite=1',200,null,user,d=>{assert.equal(d.length,1);assert.equal(d[0].musicaId,musica.id)});
  await req('Limite zero inválido','GET','/api/usuarios/'+u.id+'/historico?limite=0',400,null,user);
  await req('Limite 101 inválido','GET','/api/usuarios/'+u.id+'/historico?limite=101',400,null,user);
  await req('USER não consulta outro histórico','GET','/api/usuarios/'+a.id+'/historico',403,null,user);
  await req('USER não registra play para outro','POST','/api/musicas/'+musica.id+'/play',403,{usuarioId:a.id},user);
  await req('Play usuário inexistente','POST','/api/musicas/'+musica.id+'/play',404,{usuarioId:999999},admin);
  await req('Contador preservado após falha','GET','/api/musicas/'+musica.id,200,null,user,d=>assert.equal(d.reproducoes,2));
  assert.equal(sql('select count(*) from historico_reproducao'), '2');
  results.push({label:'Banco confirma histórico sem registro após falha',status:'PASS'});
  const playlistBody={nome:'Playlist Teste',descricao:'Teste',publica:true,usuarioId:u.id};
  const playlist=await req('Criar playlist','POST','/api/playlists',201,playlistBody,user);
  const pp='/api/playlists/'+playlist.id;
  await req('Listar playlists','GET','/api/playlists',200,null,user);
  await req('Consultar playlist','GET',pp,200,null,user);
  await req('Atualizar playlist','PUT',pp,200,{...playlistBody,nome:'Atualizada'},user);
  await req('Playlists por usuário','GET','/api/usuarios/'+u.id+'/playlists',200,null,user);
  await req('Adicionar música à playlist','POST',pp+'/musicas',201,{musicaId:musica.id,usuarioId:u.id},user);
  await req('Listar músicas da playlist','GET',pp+'/musicas',200,null,user,d=>assert.equal(d.length,1));
  const avaliacao={usuarioId:u.id,musicaId:musica.id,curtido:true,nota:5};
  await req('Criar avaliação','POST','/api/avaliacoes',201,avaliacao,user);
  const ap='/api/avaliacoes/'+u.id+'/'+musica.id;
  await req('Consultar avaliação','GET',ap,200,null,user);
  await req('Contar curtidas','GET','/api/avaliacoes/musicas/'+musica.id+'/curtidas',200,null,user,d=>assert.equal(d.total,1));
  await req('Atualizar avaliação','PUT',ap,200,{...avaliacao,nota:4,curtido:false},user);
  await req('Curtida removida','GET','/api/avaliacoes/musicas/'+musica.id+'/curtidas',200,null,user,d=>assert.equal(d.total,0));
  await req('Excluir avaliação','DELETE',ap,204,null,user);
  await req('Remover música da playlist','DELETE',pp+'/musicas/'+musica.id+'?usuarioId='+u.id,204,null,user);
  await req('Excluir playlist','DELETE',pp+'?usuarioId='+u.id,204,null,user);
  await req('Desativar usuário','DELETE','/api/usuarios/'+u.id,204,null,admin);
  await req('Login desativado bloqueado','POST','/api/auth/login',401,{email:'user@validation.local',senha:'TesteLocal123!'});
  await req('Reativar usuário','PATCH','/api/usuarios/'+u.id+'/ativar',204,null,admin);
  await login('user@validation.local');
  // Exclusão em dados independentes, sem histórico de reprodução.
  const temp=await req('Música descartável para exclusão','POST','/api/musicas',201,{...musicBody,titulo:'Excluir',numeroFaixa:2},admin);
  await req('Excluir música','DELETE','/api/musicas/'+temp.id,204,null,admin);
  const g=await req('Gênero descartável para exclusão','POST','/api/generos',201,{nome:'Excluir'},admin);
  await req('Excluir gênero','DELETE','/api/generos/'+g.id,204,null,admin);
  const ar=await req('Artista descartável para exclusão','POST','/api/artistas',201,{nome:'Excluir'},admin);
  const al=await req('Álbum descartável para exclusão','POST','/api/albuns',201,{titulo:'Excluir',anoLancamento:2025,artistaId:ar.id},admin);
  await req('Excluir álbum sem músicas','DELETE','/api/albuns/'+al.id,204,null,admin);
  await req('Excluir artista sem álbuns','DELETE','/api/artistas/'+ar.id,204,null,admin);
})().catch(e=>{results.push({label:'Execução',status:'FAIL',error:e.stack});}).finally(()=>{
  fs.mkdirSync('.codex-validation',{recursive:true});
  fs.writeFileSync('.codex-validation/readme-e2e.json',JSON.stringify(results,null,2));
  console.log(JSON.stringify({total:results.length,pass:results.filter(x=>x.status==='PASS').length,fail:results.filter(x=>x.status==='FAIL').length}));
  if(results.some(x=>x.status==='FAIL')) process.exitCode=1;
});
