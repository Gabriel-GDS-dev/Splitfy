const { test } = require("node:test");
const assert = require("node:assert/strict");
const vm = require("node:vm");
const fs = require("node:fs");
const path = require("node:path");
const assets = path.resolve(__dirname, "../../main/resources/static/assets");
const app = fs.readFileSync(path.join(assets, "app.js"), "utf8");

function nodes() {
    const map = new Map();
    const node = selector => {
        if (!map.has(selector)) map.set(selector, { value: "", textContent: "", hidden: false, style: {}, scrollIntoView() {} });
        return map.get(selector);
    };
    return { node, document: { querySelector: node } };
}

test("usar resultado da busca preserva o album existente escolhido", () => {
    const h = nodes();
    h.node('[name="albumId"]').value = "42";
    const context = { document: h.document, state: { editor: {} } };
    vm.createContext(context);
    vm.runInContext(app.slice(app.indexOf("    function applyMusicResult("), app.indexOf("    function bindEvents(")), context);
    context.applyMusicResult({ fonte: "SPOTIFY", titulo: "Outra faixa", artista: "Cantor", album: "Outro album", url: "spotify" });
    assert.equal(h.node('[name="albumId"]').value, "42");
});

test("trocar o resultado substitui metadados e invalida o album da selecao anterior", () => {
    const h = nodes();
    const context = { document: h.document, state: { editor: {} } };
    vm.createContext(context);
    vm.runInContext(app.slice(app.indexOf("    function applyMusicResult("), app.indexOf("    function bindEvents(")), context);
    const first = { fonte: "YOUTUBE", titulo: "Primeira", artista: "Cantor A", album: "Album A", url: "primeira", duracaoSegundos: 200 };
    context.applyMusicResult(first);
    context.state.editor.importAlbumId = 5;
    h.node('[name="spotifyUrl"]').value = "fonte-da-faixa-antiga";
    context.applyMusicResult({ ...first, titulo: "Segunda", artista: "Cantor B", album: "Album B", url: "segunda", duracaoSegundos: null });
    assert.equal(h.node('[name="titulo"]').value, "Segunda");
    assert.equal(h.node('[name="duracaoSegundos"]').value, "");
    assert.equal(h.node("#import-artist").value, "Cantor B");
    assert.equal(h.node("#import-album").value, "Album B");
    assert.equal(h.node('[name="spotifyUrl"]').value, "");
    assert.equal(context.state.editor.importAlbumId, null);
});

test("adicionar outra fonte preserva titulo, duracao e album da musica escolhida", () => {
    const h = nodes();
    const context = { document: h.document, state: { editor: {} } };
    vm.createContext(context);
    vm.runInContext(app.slice(app.indexOf("    function applyMusicResult("), app.indexOf("    function bindEvents(")), context);
    context.applyMusicResult({ fonte: "SPOTIFY", titulo: "Faixa", artista: "Cantor", album: "Album", url: "spotify", duracaoSegundos: 210 });
    context.state.editor.importAlbumId = 7;
    context.applyMusicResult({ fonte: "YOUTUBE", titulo: "Faixa (video oficial)", artista: "Canal", url: "youtube", duracaoSegundos: 220 }, true);
    assert.equal(h.node('[name="titulo"]').value, "Faixa");
    assert.equal(h.node('[name="duracaoSegundos"]').value, 210);
    assert.equal(context.state.editor.importAlbumId, 7);
    assert.equal(h.node('[name="spotifyUrl"]').value, "spotify");
    assert.equal(h.node('[name="youtubeUrl"]').value, "youtube");
});

for (const rejects of [false, true]) test(`resposta atrasada do MP3 nao altera a nova faixa (${rejects ? "bloqueio" : "sucesso"})`, async () => {
    const h = nodes();
    let resolveOld, rejectOld;
    const pending = new Promise((resolve, reject) => { resolveOld = resolve; rejectOld = reject; });
    let plays = 0;
    const registered = [];
    const songs = [{ id: 1, titulo: "Antiga" }, { id: 2, titulo: "Atual" }];
    const context = {
        document: h.document, state: { activeUserId: 1, songs }, failedSources: new Set(), playbackRequest: 0,
        window: { splitfyAuth: { getSession: () => ({ token: "teste" }) } },
        songById: id => songs.find(song => song.id === id), userById: () => ({ ativo: true }),
        availableSources: () => ["MP3"], renderPlayer() {}, showToast() {},
        clearAudio() { context.playbackRequest++; },
        registerPlayback: song => registered.push(song.id), URL: { createObjectURL: () => "blob:teste" },
        fetch: async () => ({ ok: true, status: 200, blob: async () => ({}) }),
        audio: { play: () => ++plays === 1 ? pending : Promise.resolve() }
    };
    vm.createContext(context);
    vm.runInContext(app.slice(app.indexOf("    async function playSong("), app.indexOf("    function adjacentSong(")), context);
    const first = context.playSong(1);
    while (plays === 0) await new Promise(resolve => setImmediate(resolve));
    await context.playSong(2);
    if (rejects) { const error = new Error("blocked"); error.name = "NotAllowedError"; rejectOld(error); }
    else resolveOld();
    await first;
    assert.deepEqual(registered, [2]);
    assert.equal(h.node("#provider-status").textContent, "Reproduzindo o MP3 salvo no Splitfy.");
});

function providers() {
    const callbacks = [];
    const embeds = [];
    const host = { replaceChildren() {}, appendChild() {} };
    const context = {
        window: {}, URL, location: { origin: "https://splitfy.test" },
        document: {
            querySelector: selector => selector === "#provider-embed" ? host : selector.includes("input") ? { value: "70" } : null,
            createElement: () => ({}), head: { appendChild() {} }
        },
        setTimeout: () => 1, clearTimeout() {}, setInterval: () => 2, clearInterval() {}
    };
    vm.createContext(context);
    vm.runInContext(fs.readFileSync(path.join(assets, "providers.js"), "utf8"), context);
    const api = { createController(host, options, callback) {
        const listeners = {};
        const embed = { listeners, plays: 0, destroyed: 0, addListener(name, fn) { listeners[name] = fn; },
            play() { this.plays++; }, destroy() { this.destroyed++; } };
        embeds.push(embed); callbacks.push(() => callback(embed));
    } };
    return { context, callbacks, embeds, api, player: context.window.splitfyProviders };
}

test("Spotify pronto depois da troca nao inicia a faixa antiga", async () => {
    const h = providers();
    const events = { onStarted() {}, onState() {}, onProgress() {} };
    const old = h.player.play("SPOTIFY", "https://open.spotify.com/track/primeira", events);
    h.context.window.onSpotifyIframeApiReady(h.api);
    await new Promise(resolve => setImmediate(resolve));
    h.callbacks[0]();
    const current = h.player.play("SPOTIFY", "https://open.spotify.com/track/segunda", events);
    await new Promise(resolve => setImmediate(resolve));
    h.callbacks[1]();
    h.embeds[0].listeners.ready();
    h.embeds[1].listeners.ready();
    await Promise.all([old, current]);
    assert.equal(h.embeds[0].plays, 0);
    assert.equal(h.embeds[1].plays, 1);
    assert.ok(h.embeds[0].destroyed > 0);
});

for (const source of ["MP3", "YOUTUBE", "SPOTIFY"]) test(`${source}: fim avanca uma vez e evento antigo nao pula a faixa atual`, async () => {
    const h = nodes();
    const songs = [{ id: 1, titulo: "Primeira" }, { id: 2, titulo: "Segunda" }];
    const callbacks = [];
    const advances = [];
    const context = {
        document: h.document, state: { activeUserId: 1, songs }, failedSources: new Set(), playbackRequest: 0,
        window: { splitfyAuth: { getSession: () => ({ token: "teste" }) },
            splitfyProviders: { play: async (source, url, events) => callbacks.push(events) } },
        songById: id => songs.find(song => song.id === id), userById: () => ({ ativo: true }),
        availableSources: () => [source], renderPlayer() {}, showToast() {},
        clearAudio() { context.playbackRequest++; }, registerPlayback() {},
        adjacentSong: (...args) => advances.push(args), URL: { createObjectURL: () => "blob:teste" },
        fetch: async () => ({ ok: true, status: 200, blob: async () => ({}) }), audio: { play: async () => {} }
    };
    vm.createContext(context);
    vm.runInContext(app.slice(app.indexOf("    async function playSong("), app.indexOf("    function adjacentSong(")), context);
    await context.playSong(1);
    const ended = source === "MP3" ? context.audio.onended : callbacks[0].onEnded;
    ended(); ended();
    assert.deepEqual(advances, [[1, true]]);
    await context.playSong(2);
    ended();
    assert.equal(advances.length, 1);
});

test("avanco automatico segue a ordem e volta ao inicio no fim da lista", () => {
    const calls = [];
    const context = { state: { songs: [{ id: 10 }, { id: 20 }], currentSongId: 10 }, playSong: (...args) => calls.push(args) };
    vm.createContext(context);
    vm.runInContext(app.slice(app.indexOf("    function adjacentSong("), app.indexOf("    async function handleAction(")), context);
    context.adjacentSong(1, true);
    context.state.currentSongId = 20;
    context.adjacentSong(1, true);
    context.state.songs = [];
    context.adjacentSong(1, true);
    assert.deepEqual(calls, [[20, null, false, true], [10, null, false, true]]);
});

test("Spotify so sinaliza fim na duracao final, uma vez, sem confundir pausa ou buffering", async () => {
    const h = providers(); let ended = 0;
    const pending = h.player.play("SPOTIFY", "https://open.spotify.com/track/faixa", {
        onStarted() {}, onState() {}, onProgress() {}, onEnded() { ended++; }
    });
    h.context.window.onSpotifyIframeApiReady(h.api);
    await new Promise(resolve => setImmediate(resolve));
    h.callbacks[0](); h.embeds[0].listeners.ready(); await pending;
    const events = h.embeds[0].listeners;
    const update = data => events.playback_update({ data: { duration: 180000, position: 0, isPaused: true, isBuffering: false, ...data } });
    update({ position: 180000 }); // Um evento inicial nao representa reproducao encerrada.
    events.playback_started();
    update({ position: 179900 }); // Pausa perto do final nao encerra a faixa.
    update({ position: 180000, isBuffering: true });
    assert.equal(ended, 0);
    update({ position: 180000 }); update({ position: 180000 });
    assert.equal(ended, 1);
    h.player.stop(); update({ position: 180000 });
    assert.equal(ended, 1);
});

test("YouTube avanca apenas no estado encerrado e ignora eventos depois de parar", async () => {
    const h = providers(); let events; let ended = 0;
    h.context.window.YT = { Player: function(host, options) {
        events = options.events;
        return { destroy() {}, getCurrentTime: () => 0, getDuration: () => 180 };
    } };
    const pending = h.player.play("YOUTUBE", "https://www.youtube.com/watch?v=abcdefghijk", {
        onStarted() {}, onState() {}, onProgress() {}, onEnded() { ended++; }
    });
    h.context.window.onYouTubeIframeAPIReady();
    await new Promise(resolve => setImmediate(resolve));
    events.onReady({ target: { setVolume() {}, playVideo() {} } }); await pending;
    events.onStateChange({ data: 0 });
    events.onStateChange({ data: 1 });
    events.onStateChange({ data: 2 });
    events.onStateChange({ data: 3 });
    assert.equal(ended, 0);
    events.onStateChange({ data: 0 }); events.onStateChange({ data: 0 });
    assert.equal(ended, 1);
    h.player.stop(); events.onStateChange({ data: 0 });
    assert.equal(ended, 1);
});
for (const paused of [true, false]) test(`MP3: alterar tempo preserva estado ${paused ? 'pausado' : 'tocando'} e limita a duracao`, () => {
    const h = nodes();
    h.node('#player-seek').setAttribute = () => {};
    const context = { state: { currentSongId: 1, playbackDuration: 180, progressSeconds: 0 }, activeSource: 'MP3',
        audio: { currentTime: 0, paused }, elements: { playerSeek: h.node('#player-seek'), playerProgress: h.node('#player-progress') },
        formatDuration: String, showToast: message => { throw Error(message); } };
    vm.createContext(context);
    vm.runInContext(app.slice(app.indexOf('    function updateProgress('), app.indexOf('    function renderPlayer(')), context);
    context.seekPlayback(90); assert.equal(context.audio.currentTime, 90); assert.equal(context.audio.paused, paused);
    assert.equal(context.elements.playerSeek.value, '90'); assert.equal(context.elements.playerProgress.style.width, '50%');
    context.seekPlayback(999); assert.equal(context.audio.currentTime, 180);
    context.seekPlayback(-5); assert.equal(context.audio.currentTime, 0);
    context.seekPlayback(NaN); assert.equal(context.audio.currentTime, 0);
    context.state.playbackDuration = 0; context.seekPlayback(20); assert.equal(context.audio.currentTime, 0);
    context.updateProgress(); assert.equal(context.elements.playerSeek.disabled, true);
});

test('barra preserva a previa enquanto o usuario arrasta e encaminha seek ao provedor', () => {
    const h = nodes(); h.node('#player-seek').setAttribute = () => {};
    h.node('#player-seek').value = '75';
    const calls = [];
    const context = { state: { currentSongId: 1, playbackDuration: 180, progressSeconds: 20, seeking: true }, activeSource: 'YOUTUBE',
        elements: { playerSeek: h.node('#player-seek'), playerProgress: h.node('#player-progress') }, formatDuration: String,
        window: { splitfyProviders: { seek: value => { calls.push(value); return true; } } }, showToast() {} };
    vm.createContext(context);
    vm.runInContext(app.slice(app.indexOf('    function updateProgress('), app.indexOf('    function renderPlayer(')), context);
    context.updateProgress(); assert.equal(context.elements.playerSeek.value, '75');
    context.seekPlayback(75); assert.deepEqual(calls, [75]); assert.equal(context.state.progressSeconds, 75);
    context.window.splitfyProviders.seek = () => false;
    context.seekPlayback(120); assert.equal(context.state.progressSeconds, 75);
});

test('Spotify encaminha seek em segundos sem iniciar reproducao e ignora controlador removido', async () => {
    const h = providers(); const calls = [];
    assert.equal(h.player.seek(20), false);
    const pending = h.player.play('SPOTIFY', 'https://open.spotify.com/track/faixa', { onStarted() {}, onState() {}, onProgress() {} });
    h.context.window.onSpotifyIframeApiReady(h.api); await new Promise(resolve => setImmediate(resolve));
    h.callbacks[0](); h.embeds[0].seek = value => calls.push(value); h.embeds[0].listeners.ready(); await pending;
    const plays = h.embeds[0].plays;
    assert.equal(h.player.seek(42.9), true); assert.deepEqual(calls, [42]); assert.equal(h.embeds[0].plays, plays);
    h.player.stop(); assert.equal(h.player.seek(50), false);
});

test('YouTube permite seek tocando e pausado sem retomar uma faixa pausada', async () => {
    const h = providers(); const calls = []; let events;
    const controller = { destroy() {}, seekTo: (...args) => calls.push(args), pauseVideo: () => calls.push('pause') };
    h.context.window.YT = { Player: function(host, options) { events = options.events; return controller; } };
    const pending = h.player.play('YOUTUBE', 'https://www.youtube.com/watch?v=abcdefghijk', { onStarted() {}, onState() {}, onProgress() {} });
    h.context.window.onYouTubeIframeAPIReady(); await new Promise(resolve => setImmediate(resolve));
    events.onReady({ target: { setVolume() {}, playVideo() {} } }); await pending;
    events.onStateChange({ data: 2 }); h.player.seek(30);
    assert.deepEqual(calls, [[30, true], 'pause']); calls.length = 0;
    events.onStateChange({ data: 1 }); h.player.seek(60);
    assert.deepEqual(calls, [[60, true]]);
    assert.equal(h.player.seek(-1), false); assert.equal(h.player.seek(NaN), false);
});
for (const delayed of [false, true]) test(`faixa importada busca link automaticamente e ${delayed ? 'ignora resposta apos troca' : 'inicia o player com o link salvo'}`, async () => {
    const h=nodes(), calls=[];
    const songs=[{id:1,titulo:'Importada'},{id:2,titulo:'Outra',audioDisponivel:true}];
    let resolveLookup;
    const pending=new Promise(resolve=>resolveLookup=resolve);
    const context={document:h.document,state:{activeUserId:1,songs},failedSources:new Set(),playbackRequest:0,
        window:{splitfyAuth:{getSession:()=>({token:'teste',role:'ADMIN'})},splitfyProviders:{play:async (...args)=>calls.push(args)}},
        songById:id=>songs.find(s=>s.id===id),userById:()=>({ativo:true}),availableSources:s=>s.youtubeUrl?['YOUTUBE']:s.audioDisponivel?['MP3']:[],
        renderPlayer(){},showToast(){},clearAudio(){context.playbackRequest++},registerPlayback(){},request:async ()=>pending,
        URL:{createObjectURL:()=> 'blob:teste'},fetch:async()=>({ok:true,status:200,blob:async()=>({})}),audio:{play:async()=>{}}};
    vm.createContext(context);vm.runInContext(app.slice(app.indexOf('    async function playSong('),app.indexOf('    function adjacentSong(')),context);
    const play=context.playSong(1);
    if(delayed)await context.playSong(2);
    resolveLookup({musica:{...songs[0],youtubeUrl:'https://www.youtube.com/watch?v=abcdefghijk'},avisos:[]});await play;
    if(delayed){assert.equal(context.state.currentSongId,2);assert.equal(calls.length,0);}
    else{assert.equal(calls[0][0],'YOUTUBE');assert.equal(calls[0][1],'https://www.youtube.com/watch?v=abcdefghijk');assert.equal(context.state.songs[0].youtubeUrl,calls[0][1]);}
});
