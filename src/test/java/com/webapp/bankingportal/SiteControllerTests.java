package com.webapp.bankingportal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = {
        "site.downstream.rates-latency-ms=0",
        "site.downstream.cms-latency-ms=0",
        "site.downstream.offers-latency-ms=0"
})
public class SiteControllerTests extends BaseTest {

    @Test
    public void test_home_is_public_and_aggregates_sections() throws Exception {
        mockMvc.perform(get("/api/site/home").param("segmento", "varejo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.segmento").value("varejo"))
                .andExpect(jsonPath("$.taxasReferencia.cdiAnnual").value(10.65))
                .andExpect(jsonPath("$.banners.length()").value(5))
                .andExpect(jsonPath("$.banners[0].campanha").value("CAMP-CREDITO-PESSOAL"))
                .andExpect(jsonPath("$.atalhos.length()").value(8))
                .andExpect(jsonPath("$.ofertas[0].codigo").value("OF-VAREJO-01"))
                .andExpect(jsonPath("$.ofertas[0].tags.length()").value(4));
    }

    @Test
    public void test_home_ranks_offers_per_segment() throws Exception {
        mockMvc.perform(get("/api/site/home").param("segmento", "prime"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ofertas[0].codigo").value("OF-PRIME-40"))
                .andExpect(jsonPath("$.banners[0].campanha").value("CAMP-PIX-SEGURO"));
    }

    @Test
    public void test_simulator_price_table() throws Exception {
        mockMvc.perform(get("/api/site/simulador")
                .param("modalidade", "pessoal").param("valor", "10000").param("prazo", "24"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parcela").value(642.30))
                .andExpect(jsonPath("$.taxaMensal").value(3.7969))
                .andExpect(jsonPath("$.iofTotal").value(287.18))
                .andExpect(jsonPath("$.cronograma.length()").value(24))
                .andExpect(jsonPath("$.cronograma[23].saldoDevedor").value(0.0));
    }

    @Test
    public void test_simulator_rejects_term_out_of_range() throws Exception {
        mockMvc.perform(get("/api/site/simulador")
                .param("modalidade", "veiculo").param("valor", "10000").param("prazo", "72"))
                .andExpect(status().isBadRequest());
    }

    @Test
    public void test_simulator_rejects_unknown_modality() throws Exception {
        mockMvc.perform(get("/api/site/simulador")
                .param("modalidade", "cheque").param("valor", "10000").param("prazo", "12"))
                .andExpect(status().isBadRequest());
    }
}
