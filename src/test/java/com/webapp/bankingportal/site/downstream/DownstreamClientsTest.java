package com.webapp.bankingportal.site.downstream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

// Covers the simulated downstream clients (BannerCmsClient, OffersEngineClient, RatesClient) and SimulatedLatency javadoc.
class DownstreamClientsTest {

    @Test
    void cmsReturnsLiveCampaignsPerSegment() {
        BannerCmsClient cms = new BannerCmsClient(0);
        assertEquals(List.of("CAMP-CREDITO-PESSOAL", "CAMP-CARTAO-SEM-ANUIDADE", "CAMP-PIX-SEGURO", "CAMP-APP-NOVO",
                "CAMP-POUPANCA"), cms.getActiveCampaigns("varejo"));
        assertEquals(List.of("CAMP-PRIME-INVEST", "CAMP-CARTAO-INFINITE", "CAMP-PIX-SEGURO", "CAMP-APP-NOVO"),
                cms.getActiveCampaigns("prime"));
        assertEquals(List.of("CAMP-EMP-CAPITAL", "CAMP-EMP-MAQUININHA", "CAMP-PIX-SEGURO"),
                cms.getActiveCampaigns("empresas"));
    }

    @Test
    void cmsFallsBackToRetailCampaignsForOtherSegments() {
        BannerCmsClient cms = new BannerCmsClient(0);
        assertEquals(cms.getActiveCampaigns("varejo"), cms.getActiveCampaigns("desconhecido"));
    }

    @Test
    void offersEngineRanksFortyOffersForTheSegment() {
        List<String> varejo = new OffersEngineClient(0).rankOffers("varejo");
        assertEquals(40, varejo.size());
        assertEquals("OF-VAREJO-01", varejo.get(0));
        assertEquals("OF-VAREJO-40", varejo.get(39));
        assertEquals("OF-EMPRESAS-01", new OffersEngineClient(0).rankOffers("empresas").get(0));
    }

    @Test
    void offersEngineReversesRankingForPrime() {
        List<String> prime = new OffersEngineClient(0).rankOffers("prime");
        assertEquals("OF-PRIME-40", prime.get(0));
        assertEquals("OF-PRIME-01", prime.get(39));
    }

    @Test
    void ratesClientPublishesAnnualReferenceRates() {
        ReferenceRates rates = new RatesClient(0).getReferenceRates();
        assertEquals(new ReferenceRates(10.75, 10.65, 4.42, Instant.parse("2026-12-01T09:00:00Z")), rates);
    }

    @Test
    void simulatedLatencyWaitsAtLeastEightyPercentOfBase() {
        long start = System.nanoTime();
        new RatesClient(100).getReferenceRates();
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertTrue(elapsedMs >= 79, "elapsed " + elapsedMs + " ms");
    }

    @Test
    void simulatedLatencyKeepsTheInterruptFlag() {
        Thread.currentThread().interrupt();
        try {
            SimulatedLatency.await(1_000);
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
}
