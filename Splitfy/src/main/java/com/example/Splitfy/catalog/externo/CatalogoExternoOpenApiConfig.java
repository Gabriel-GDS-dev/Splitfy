package com.example.Splitfy.catalog.externo;

import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Grupo "ia-e-importacao" do Swagger (seção 5.5 do plano). A importação do Gabriel pode acrescentar /api/importacoes/** aqui.
@Configuration
public class CatalogoExternoOpenApiConfig {

    @Bean
    GroupedOpenApi iaEImportacaoApi() {
        return GroupedOpenApi.builder().group("ia-e-importacao")
                .pathsToMatch("/api/auth/login", "/api/catalogo-externo/**",
                        "/api/artistas/duplicatas", "/api/artistas/mesclar")
                .addOpenApiCustomizer(api -> api.info(new Info()
                        .title("Splitfy - Catálogo externo e importação").version("v1")
                        .description("Busca no MusicBrainz, marcação do que já está cadastrado, duplicatas e mesclagem de artistas. "
                                + "Tudo exige ADMIN. Faça POST /api/auth/login, copie tokenAcesso e use Authorize.")))
                .build();
    }
}
