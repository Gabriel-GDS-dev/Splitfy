(() => {
    "use strict";
    const app = window.splitfyApp;
    if (!app) return;
    const { escapeHtml: esc } = app;
    async function request(path, options) {
        const current = generation;
        const result = await app.request(path, options);
        if (current !== generation) throw new Error("O usuário ativo mudou. Consulte novamente.");
        return result;
    }
    const byId = id => document.getElementById(id);
    const field = (name, label, type = "text", value = "") => `<label class="form-field">${label}<input name="${name}" type="${type}" value="${esc(value)}" required></label>`;
    const button = (text, action, id = "") => `<button class="secondary-button" type="button" data-discover="${action}" data-id="${esc(id)}">${text}</button>`;
    const status = id => `<p id="${id}" class="feature-status" role="status" aria-live="polite"></p>`;
    let draft = null, savedDraft = null, preview = null, importJob = null, generation = 0;
    let initialized = false;
    const admin = () => window.splitfyAuth.getSession()?.role === "ADMIN";
    const userId = () => app.state.activeUserId;
    const post = (path, body) => request(path, { method: "POST", body });
    const songRows = (items, idKey = "id") => items.length ? items.map(item => `<div class="feature-result"><div><strong>${esc(item.titulo)}</strong><p>${esc(item.artista || item.motivo || "")}</p></div>${button("Reproduzir", "play", item[idKey])}</div>`).join("") : "<p>Nenhuma música encontrada. Adicione músicas ao catálogo para começar.</p>";

    function initialize() {
        initialized = true;
        const today = new Date();
        const month = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}`;
        byId("discover-root").innerHTML = `
            <div class="feature-grid">
                <section class="content-block"><h2>Recomendações</h2><p>Explore as mais populares ou use seu histórico e curtidas para personalizar.</p>
                    <label class="feature-check"><input id="recommend-personal" type="checkbox"> Usar meu histórico e curtidas nesta consulta</label>
                    ${button("Buscar recomendações", "recommend")}${status("recommend-status")}<div id="recommend-results"></div></section>
                <section class="content-block"><h2>Busca inteligente</h2><p>Descreva o que procura. Sem IA disponível, buscamos pelo título.</p>
                    <form data-feature-form="search">${field("consulta", "O que você quer ouvir?")}<button class="primary-button">Buscar</button></form>
                    ${status("search-status")}<div id="smart-results"></div></section>
                <section class="content-block feature-wide"><h2>Criar playlist por um pedido</h2><p>Descreva seu momento e revise as faixas antes de salvar. A seleção também funciona por regras quando a IA está indisponível.</p>
                    <form data-feature-form="generate">${field("prompt", "Seu pedido", "text", "")}
                    <label class="form-field">Quantidade<input name="quantidade" type="number" min="5" max="30" value="15" required></label><button class="primary-button">Gerar prévia</button></form>
                    ${status("generate-status")}<div id="draft-results"></div></section>
                <section class="content-block feature-wide"><h2>Seu resumo mensal</h2><p>Reproduções registradas e duração estimada pelas faixas. A personalização do texto depende da sua autorização.</p>
                    <form data-feature-form="summary">${field("periodo", "Mês", "month", month)}<button class="primary-button">Ver resumo</button></form>
                    <div class="feature-toolbar">${button("Consultar preferência de IA", "preference")}${button("Editar meu perfil", "profile")}</div>
                    <div id="preference-results"></div>${status("summary-status")}<div id="summary-results"></div></section>
            </div>`;
        byId("catalog-root").innerHTML = `
            <div class="feature-grid">
                <section class="content-block feature-wide"><h2>Catálogo externo</h2><p>Busque artistas no MusicBrainz e escolha um álbum para conferir as faixas antes de importar.</p>
                    <form data-feature-form="external">${field("q", "Nome do artista")}<button class="primary-button">Buscar artistas</button></form>
                    ${status("external-status")}<div id="external-results"></div><div id="external-albums"></div>
                    <form data-feature-form="preview"><label class="form-field">Tipo<select name="tipo"><option value="ALBUM">Álbum</option><option value="ARTISTA">Artista</option></select></label>${field("idExterno", "ID do MusicBrainz")}
                    <button class="secondary-button">Consultar prévia pelo ID</button></form>
                    ${status("preview-status")}<div id="preview-results"></div>${status("import-status")}<div id="import-results"></div>
                    <form data-feature-form="resume">${field("jobId", "ID de uma importação anterior", "number")}<button class="secondary-button">Consultar importação</button></form>
                </section>
                <section class="content-block"><h2>Classificar gênero</h2><p>Revise a sugestão antes de aplicá-la à música.</p><form data-feature-form="classify">
                    <label class="form-field">Música<select name="musicaId" id="classify-song" required></select></label><button class="primary-button">Sugerir gênero</button></form>
                    ${status("classify-status")}<div id="classify-results"></div></section>
                <section class="content-block"><h2>Artistas duplicados</h2><p>Confira o par e escolha qual cadastro preservar. Os álbuns serão transferidos para ele.</p>
                    <form data-feature-form="duplicates"><label class="form-field">Similaridade mínima<input name="limiar" type="number" min="0.5" max="1" step="0.01" value="0.85" required></label>
                    <label class="feature-check"><input name="usarIa" type="checkbox"> Pedir opinião da IA</label><button class="primary-button">Revisar duplicatas</button></form>
                    ${status("duplicates-status")}<div id="duplicates-results"></div></section>
                <section class="content-block feature-wide"><h2>Uso de IA</h2><p>Disponibilidade do provedor e consumo diário dos últimos 30 dias.</p>${button("Consultar disponibilidade e uso", "usage")}${status("usage-status")}<div id="usage-results"></div></section>
            </div>`;
        refreshCatalogOptions();
    }
    function refreshCatalogOptions() {
        if (byId("classify-song")) byId("classify-song").innerHTML = app.state.songs.map(s => `<option value="${s.id}">${esc(s.titulo)}</option>`).join("");
    }
    function showDraft() {
        byId("draft-results").innerHTML = `<form data-feature-form="save-draft">${field("nome", "Nome da playlist", "text", draft.nomeSugerido)}
            <label class="form-field">Descrição<textarea name="descricao">${esc(draft.descricao)}</textarea></label>
            <label class="feature-check"><input name="publica" type="checkbox"> Tornar pública (sujeita à moderação)</label>
            <div>${draft.musicas.map(s => `<label class="feature-check"><input name="track" type="checkbox" value="${s.id}" checked ${savedDraft ? "disabled" : ""}> ${esc(s.titulo)} · ${esc(s.artista)}</label>`).join("")}</div>
            <button class="primary-button">${savedDraft ? "Tentar incluir faixas pendentes" : "Salvar playlist"}</button></form>`;
    }
    function showImport(job) {
        importJob = job;
        const pending = !["CONCLUIDA", "CONCLUIDA_COM_ERROS", "CANCELADA", "FALHOU"].includes(job.status) && job.albunsProcessados < job.totalAlbuns;
        byId("import-results").innerHTML = `<h3>Importação #${job.id}</h3><p>${esc(job.status)} · ${job.albunsProcessados}/${job.totalAlbuns} álbuns · ${job.faixasCriadas} faixas criadas · ${job.faixasIgnoradas} ignoradas</p>
            <progress value="${job.albunsProcessados}" max="${job.totalAlbuns || 1}" aria-label="Álbuns processados"></progress>
            ${(job.erros || []).map(e => `<p>${esc(e.item)}: ${esc(e.mensagem)}</p>`).join("")}
            <div class="feature-toolbar">${pending ? button("Processar próximo álbum", "continue-import") + button("Cancelar pendentes", "cancel-import") : ""}${button("Atualizar progresso", "refresh-import")}</div>`;
    }
    async function execute(name, data) {
        if (["external", "preview", "resume", "classify", "duplicates"].includes(name) && !admin()) throw new Error("Acesso reservado à administração.");
        if (name === "search") {
            const r = await post("/api/musicas/busca-inteligente", { consulta: data.get("consulta"), limite: 30 });
            byId("smart-results").innerHTML = songRows(r.resultados);
            return ["search-status", r.usouIa ? "Filtros interpretados com IA." : "Resultados da busca por título."];
        }
        if (name === "generate") {
            draft = await post("/api/playlists/gerar", { prompt: data.get("prompt"), quantidade: Number(data.get("quantidade")) }); savedDraft = null; showDraft();
            return ["generate-status", [draft.usouIa ? "Prévia gerada com IA." : "Prévia gerada por regras.", draft.aviso].filter(Boolean).join(" ")];
        }
        if (name === "save-draft") {
            if (!draft) throw new Error("Gere uma prévia primeiro.");
            const ids = savedDraft ? draft.musicas.map(s => s.id) : data.getAll("track").map(Number);
            if (!ids.length) throw new Error("Selecione ao menos uma faixa.");
            if (!savedDraft) savedDraft = await post("/api/playlists", { nome: data.get("nome"), descricao: data.get("descricao"), publica: data.has("publica"), usuarioId: userId(), geradaPorIa: draft.usouIa });
            const existing = await request(`/api/playlists/${savedDraft.id}/musicas`);
            const failures = [];
            for (const id of ids) {
                if (existing.some(s => s.musicaId === id)) continue;
                try { await post(`/api/playlists/${savedDraft.id}/musicas`, { musicaId: id, usuarioId: savedDraft.usuarioId }); }
                catch (e) { failures.push(e.message); }
            }
            await app.reload({ quiet: true });
            if (failures.length) { draft.musicas = draft.musicas.filter(s => ids.includes(s.id)); showDraft(); throw new Error(`Playlist #${savedDraft.id} salva, mas ${failures.length} faixas ficaram pendentes. Tente novamente: ${failures[0]}`); }
            byId("draft-results").innerHTML = `<p>Playlist ${esc(savedDraft.nome)} salva. ${savedDraft.moderacaoStatus === "EM_REVISAO" ? "Permanece privada enquanto estiver em revisão." : ""}</p><button class="secondary-button" data-route="playlists">Abrir playlists</button>`;
            draft = null; savedDraft = null;
            return ["generate-status", "Playlist salva com as faixas selecionadas."];
        }
        if (name === "summary") {
            const r = await request(`/api/usuarios/${userId()}/resumo?periodo=${encodeURIComponent(data.get("periodo"))}`);
            byId("summary-results").innerHTML = `<h3>${esc(r.periodo)}</h3><p>${r.totalReproducoes} reproduções · ${Number(r.horasOuvidas).toLocaleString("pt-BR", { maximumFractionDigits: 1 })} horas estimadas</p><p>${esc(r.texto)}</p>
                <div class="feature-grid">${[["Músicas", r.topMusicas], ["Artistas", r.topArtistas], ["Gêneros", r.topGeneros]].map(([title, list]) => `<div><h3>${title}</h3><ol>${list.map(i => `<li>${esc(i.nome)} · ${i.reproducoes}</li>`).join("") || "<li>Sem reproduções neste mês.</li>"}</ol></div>`).join("")}</div>`;
            return ["summary-status", r.textoGeradoPorIa ? "Texto personalizado com IA." : "Resumo calculado a partir das reproduções registradas."];
        }
        if (name === "external") {
            const list = await request(`/api/catalogo-externo/artistas?q=${encodeURIComponent(data.get("q"))}`);
            byId("external-albums").innerHTML = "";
            byId("external-results").innerHTML = list.map(a => `<div class="feature-result"><div><strong>${esc(a.nome)}</strong><p>${esc(a.pais || "")} · ${esc(a.desambiguacao || a.tipo || "")}</p></div>${button("Ver álbuns", "albums", a.idExterno)}</div>`).join("") || "<p>Nenhum artista encontrado.</p>";
            return ["external-status", `${list.length} artistas encontrados.`];
        }
        if (name === "preview") {
            const pedido = { tipo: data.get("tipo"), fonte: "MUSICBRAINZ", idExterno: data.get("idExterno").trim() };
            const r = await post("/api/importacoes/previa", pedido); preview = { pedido, albuns: r.albuns };
            byId("preview-results").innerHTML = `<h3>Revise os álbuns e faixas</h3><form data-feature-form="import">
                ${r.albuns.map(a => `<details open><summary><label><input type="checkbox" name="album" value="${esc(a.idExterno)}" checked> ${esc(a.titulo)} · ${esc(a.artista)} ${a.jaCadastrado ? "(álbum já cadastrado)" : ""}</label></summary><ol>${a.faixas.map(f => `<li>${esc(f.titulo)} ${f.jaCadastrada ? "· já cadastrada" : ""}</li>`).join("")}</ol></details>`).join("")}
                <label class="feature-check"><input name="resolverFontes" type="checkbox"> Buscar links de reprodução (aumenta o tempo de importação)</label>
                <label class="feature-check"><input name="classificarGenero" type="checkbox"> Sugerir gênero das faixas</label><button class="primary-button">Criar importação selecionada</button></form>`;
            return ["preview-status", `${r.totais.faixasNovas} faixas novas na prévia. Os metadados não incluem áudio MP3.`];
        }
        if (name === "import") {
            if (!admin() || !preview) throw new Error("Consulte uma prévia como administrador.");
            const selected = data.getAll("album"); if (!selected.length) throw new Error("Selecione ao menos um álbum.");
            const job = await post("/api/importacoes", { ...preview.pedido, albunsSelecionados: selected, resolverFontes: data.has("resolverFontes"), classificarGenero: data.has("classificarGenero") });
            showImport(job); byId("preview-results").innerHTML = ""; preview = null;
            return ["import-status", "Importação criada. Processe um álbum por vez usando o botão abaixo."];
        }
        if (name === "resume") { showImport(await request(`/api/importacoes/${Number(data.get("jobId"))}`)); return ["import-status", "Progresso recuperado."]; }
        if (name === "classify") {
            const r = await post(`/api/musicas/${Number(data.get("musicaId"))}/classificar-genero`, { aplicar: false });
            byId("classify-results").innerHTML = `<p>Sugestão: <strong>${esc(r.sugestao.nome)}</strong> · ${esc(r.origem)} · ${Math.round(r.confianca * 100)}% de confiança</p>${button("Aplicar sugestão", "apply-genre", r.musicaId)}`;
            return ["classify-status", "Revise o gênero sugerido antes de aplicar."];
        }
        if (name === "duplicates") {
            const r = await request(`/api/artistas/duplicatas?limiar=${Number(data.get("limiar"))}&usarIa=${data.has("usarIa")}`);
            byId("duplicates-results").innerHTML = r.pares.map(p => `<div class="feature-duplicate"><p><strong>${esc(p.artistaA.nome)}</strong> (#${p.artistaA.id}, ${p.artistaA.totalAlbuns} álbuns) e <strong>${esc(p.artistaB.nome)}</strong> (#${p.artistaB.id}, ${p.artistaB.totalAlbuns} álbuns)</p><p>${Math.round(p.similaridade * 100)}% · ${esc(p.classificacao)}${p.sugestaoIa ? " · " + esc(p.sugestaoIa.motivo) : ""}</p>${button(`Preservar #${p.artistaA.id}`, "merge", `${p.artistaB.id}:${p.artistaA.id}`)} ${button(`Preservar #${p.artistaB.id}`, "merge", `${p.artistaA.id}:${p.artistaB.id}`)}</div>`).join("") || "<p>Nenhuma duplicata encontrada nesse limite.</p>";
            return ["duplicates-status", r.avisoIa || `${r.total} pares para revisar.`];
        }
    }
    const statuses = { search: "search-status", generate: "generate-status", "save-draft": "generate-status", summary: "summary-status", external: "external-status", preview: "preview-status", import: "import-status", resume: "import-status", classify: "classify-status", duplicates: "duplicates-status" };
    document.addEventListener("submit", async event => {
        const form = event.target.closest("[data-feature-form]"); if (!form) return;
        event.preventDefault();
        const target = byId(statuses[form.dataset.featureForm]);
        const token = generation;
        target.textContent = "Processando…";
        const controls = [...form.querySelectorAll("button")]; controls.forEach(b => b.disabled = true);
        try { const result = await execute(form.dataset.featureForm, new FormData(form)); if (generation === token && result) byId(result[0]).textContent = result[1]; }
        catch (e) { if (generation === token) target.textContent = e.message; }
        finally { controls.forEach(b => b.disabled = false); }
    });
    document.addEventListener("click", async event => {
        const b = event.target.closest("[data-discover]"); if (!b || b.disabled) return;
        b.disabled = true;
        const action = b.dataset.discover, id = b.dataset.id;
        try {
            if (!window.splitfyAuth.getSession()) throw new Error("Entre na sua conta.");
            if (["albums", "album-preview", "continue-import", "cancel-import", "refresh-import", "apply-genre", "merge", "usage"].includes(action) && !admin()) throw new Error("Acesso reservado à administração.");
            if (action === "play") await app.play(Number(id));
            if (action === "profile") app.openEditor("perfil", app.state.profiles.get(userId()), { userId: userId() });
            if (action === "recommend") {
                byId("recommend-status").textContent = "Buscando…";
                const r = await request(`/api/usuarios/${userId()}/recomendacoes?limite=20&personalizar=${byId("recommend-personal").checked}`);
                byId("recommend-results").innerHTML = songRows(r.itens, "musicaId"); byId("recommend-status").textContent = `Origem: ${r.origem}.`;
            }
            if (action === "preference") {
                const r = await request(`/api/usuarios/${userId()}/perfil/preferencia-ia`);
                byId("preference-results").innerHTML = `<p>Personalização do texto com IA: ${r.permitirPersonalizacao ? "autorizada" : "desativada"}.</p>${button(r.permitirPersonalizacao ? "Revogar autorização" : "Autorizar uso das estatísticas para o texto com IA", "toggle-preference", String(!r.permitirPersonalizacao))}`;
            }
            if (action === "toggle-preference") {
                await request(`/api/usuarios/${userId()}/perfil/preferencia-ia`, { method: "PUT", body: { permitirPersonalizacao: id === "true" } });
                byId("preference-results").innerHTML = "<p>Preferência salva. Você pode consultar e alterar a qualquer momento.</p>";
            }
            if (action === "albums") {
                byId("external-status").textContent = "Consultando álbuns…";
                const list = await request(`/api/catalogo-externo/artistas/${encodeURIComponent(id)}/albuns`);
                byId("external-albums").innerHTML = list.map(a => `<div class="feature-result"><div><strong>${esc(a.titulo)}</strong><p>${esc(a.ano || "Ano não informado")}</p></div>${button("Conferir faixas", "album-preview", a.idExterno)}</div>`).join("") || "<p>Nenhum álbum disponível.</p>";
                byId("external-status").textContent = `${list.length} álbuns encontrados.`;
            }
            if (action === "album-preview") {
                const form = document.querySelector('[data-feature-form="preview"]'); form.elements.tipo.value = "ALBUM"; form.elements.idExterno.value = id; form.requestSubmit();
            }
            if (action === "continue-import") { showImport(await post(`/api/importacoes/${importJob.id}/continuar`)); await app.reload({ quiet: true }); refreshCatalogOptions(); }
            if (action === "refresh-import") showImport(await request(`/api/importacoes/${importJob.id}`));
            if (action === "cancel-import") app.askConfirmation("Cancelar importação?", "Os álbuns já importados serão preservados.", async () => showImport(await request(`/api/importacoes/${importJob.id}`, { method: "DELETE" })));
            if (action === "apply-genre") { const r = await post(`/api/musicas/${Number(id)}/classificar-genero`, { aplicar: true }); byId("classify-status").textContent = `Gênero aplicado: ${r.sugestao.nome}.`; await app.reload({ quiet: true }); }
            if (action === "merge") {
                const [origemId, destinoId] = id.split(":").map(Number);
                app.askConfirmation("Mesclar artistas?", `O cadastro #${origemId} será excluído e seus álbuns transferidos para #${destinoId}.`, async () => {
                    await post("/api/artistas/mesclar", { origemId, destinoId });
                    byId("duplicates-results").innerHTML = ""; byId("duplicates-status").textContent = "Artistas mesclados. Consulte novamente para revisar outros pares."; await app.reload({ quiet: true });
                });
            }
            if (action === "usage") {
                const [availability, rows] = await Promise.all([request("/api/ia/status"), request("/api/admin/ia/uso")]);
                byId("usage-status").textContent = availability.habilitado ? "IA habilitada." : "IA desabilitada. Os recursos com regras locais continuam disponíveis.";
                byId("usage-results").innerHTML = rows.length ? `<div class="feature-table"><table><thead><tr><th>Dia</th><th>Recurso</th><th>Chamadas</th><th>Sucessos</th><th>Tokens entrada / saída</th></tr></thead><tbody>${rows.map(r => `<tr><td>${esc(r.dia)}</td><td>${esc(r.recurso)}</td><td>${r.chamadas}</td><td>${r.sucessos}</td><td>${r.tokensEntrada} / ${r.tokensSaida}</td></tr>`).join("")}</tbody></table></div>` : "<p>Nenhum consumo registrado.</p>";
            }
        } catch (e) { app.showToast(e.message); }
        finally { b.disabled = false; }
    });
    function sync() {
        document.querySelectorAll("[data-admin-only]").forEach(n => n.hidden = !admin());
        if (!initialized) initialize();
        refreshCatalogOptions();
    }
    window.addEventListener("splitfy:view", sync);
    window.addEventListener("splitfy:session", () => { generation++; draft = null; savedDraft = null; preview = null; importJob = null; initialize(); sync(); });
    document.querySelector("#active-user").addEventListener("change", () => { generation++; draft = null; savedDraft = null; initialize(); });
    sync();
})();
