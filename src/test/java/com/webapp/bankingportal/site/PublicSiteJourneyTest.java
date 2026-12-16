package com.webapp.bankingportal.site;

import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import com.jayway.jsonpath.JsonPath;
import com.webapp.bankingportal.BaseTest;

// Covers README "Public site (BFF)": visitor journey home -> legal text -> simulator, X-Db-Queries/Server-Timing, error JSON.
@TestPropertySource(properties = {
        "site.downstream.rates-latency-ms=0",
        "site.downstream.cms-latency-ms=0",
        "site.downstream.offers-latency-ms=0"
})
class PublicSiteJourneyTest extends BaseTest {

    @Test
    void visitorOpensHomeReadsLegalTextAndSimulatesEveryOfferedModality() throws Exception {
        String home = mockMvc.perform(get("/api/site/home").param("segmento", "empresas"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string("X-Db-Queries", matchesPattern("\\d+")))
                .andExpect(header().string("Server-Timing", matchesPattern("app;dur=\\d+\\.\\d")))
                .andExpect(jsonPath("$.segmento").value("empresas"))
                .andExpect(jsonPath("$.ofertas[0].codigo").value("OF-EMPRESAS-01"))
                .andReturn().getResponse().getContentAsString();

        List<String> legalUrls = JsonPath.read(home, "$.banners[*].textoLegalUrl");
        List<String> campaigns = JsonPath.read(home, "$.banners[*].campanha");
        assertEquals(Set.of("CAMP-EMP-CAPITAL", "CAMP-EMP-MAQUININHA", "CAMP-PIX-SEGURO"), Set.copyOf(campaigns));
        assertEquals(campaigns.size(), legalUrls.size());
        for (String url : legalUrls) {
            mockMvc.perform(get(url))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", "text/plain;charset=UTF-8"))
                    .andExpect(header().string("Cache-Control", "max-age=3600, public"));
        }

        String defaultModality = JsonPath.read(home, "$.simulador.modalidade");
        mockMvc.perform(get("/api/site/simulador"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modalidade").value(defaultModality))
                .andExpect(jsonPath("$.valor").value(10000.0))
                .andExpect(jsonPath("$.prazo").value(24));

        List<String> modalities = JsonPath.read(home, "$.simulador.modalidades");
        assertEquals(List.of("pessoal", "consignado", "veiculo"), modalities);
        for (String modality : modalities) {
            String sim = mockMvc.perform(get("/api/site/simulador")
                    .param("modalidade", modality).param("valor", "20000").param("prazo", "36"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.cronograma.length()").value(36))
                    .andExpect(jsonPath("$.cronograma[35].saldoDevedor").value(0.0))
                    .andReturn().getResponse().getContentAsString();
            List<Number> amortizations = JsonPath.read(sim, "$.cronograma[*].amortizacao");
            double amortized = amortizations.stream().mapToDouble(Number::doubleValue).sum();
            assertEquals(20000.0, amortized, 0.001, modality);
        }
    }

    @Test
    void unknownBannerLegalTextIsNotFoundJson() throws Exception {
        mockMvc.perform(get("/api/site/banners/999999/texto-legal"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Banner não encontrado"));
    }

    @Test
    void nonNumericTermNamesTheParameter() throws Exception {
        mockMvc.perform(get("/api/site/simulador").param("prazo", "doze"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Parâmetro inválido: prazo"));
    }

    @Test
    void unknownSegmentIsBadRequestJson() throws Exception {
        mockMvc.perform(get("/api/site/home").param("segmento", "private"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Segmento inválido"));
    }
}
