package com.webapp.bankingportal;

import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;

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
                .andExpect(jsonPath("$.ofertas.length()").value(8))
                .andExpect(jsonPath("$.ofertas[0].tags.length()").value(4))
                .andExpect(jsonPath("$.banners[0].textoLegal").doesNotExist())
                .andExpect(header().string("Cache-Control", "max-age=30, public"))
                .andExpect(header().exists("ETag"));
    }

    @Test
    public void test_home_revalidates_with_etag() throws Exception {
        String etag = mockMvc.perform(get("/api/site/home"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getHeader("ETag");
        mockMvc.perform(get("/api/site/home").header("If-None-Match", etag))
                .andExpect(status().isNotModified());
    }

    @Test
    public void test_banner_legal_text_is_served_separately() throws Exception {
        String url = JsonPath.read(mockMvc.perform(get("/api/site/home"))
                .andReturn().getResponse().getContentAsString(), "$.banners[0].textoLegalUrl");
        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(content().string(startsWith("Condições da campanha")));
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
                .andExpect(jsonPath("$.cronograma[23].saldoDevedor").value(0.0))
                .andExpect(header().string("Cache-Control", "max-age=300, public"));
    }

    @Test
    public void test_simulator_repeat_issues_no_queries() throws Exception {
        mockMvc.perform(get("/api/site/simulador")
                .param("modalidade", "consignado").param("valor", "20000").param("prazo", "48"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/site/simulador")
                .param("modalidade", "consignado").param("valor", "20000.00").param("prazo", "48"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Db-Queries", "0"));
    }

    @Test
    public void test_simulator_schedule_adds_up_to_total() throws Exception {
        String body = mockMvc.perform(get("/api/site/simulador")
                .param("modalidade", "pessoal").param("valor", "10000").param("prazo", "24"))
                .andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> rows = JsonPath.read(body, "$.cronograma");
        BigDecimal sum = BigDecimal.ZERO;
        for (Map<String, Object> row : rows) {
            BigDecimal parcela = new BigDecimal(row.get("parcela").toString());
            assertEquals(0, parcela.compareTo(new BigDecimal(row.get("juros").toString())
                    .add(new BigDecimal(row.get("amortizacao").toString()))));
            sum = sum.add(parcela);
        }
        sum = sum.add(new BigDecimal(JsonPath.read(body, "$.iofTotal").toString()));
        assertEquals(0, sum.compareTo(new BigDecimal(JsonPath.read(body, "$.totalPago").toString())));
    }

    @Test
    public void test_site_rejects_bad_input_with_400() throws Exception {
        mockMvc.perform(get("/api/site/home").param("segmento", "x1"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/site/simulador").param("prazo", "<script>alert(1)</script>"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("<script>"))));
        mockMvc.perform(get("/api/site/banners/abc/texto-legal"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/site/simulador").param("modalidade", "PESSOAL"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/site/banners/1/texto-legal").accept("application/json"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/plain"));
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
