package com.webapp.bankingportal.site.downstream;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Simulated client for the marketing CMS that decides which banner campaigns are live per segment. */
@Component
public class BannerCmsClient {

    private final long latencyMillis;

    public BannerCmsClient(@Value("${site.downstream.cms-latency-ms:180}") long latencyMillis) {
        this.latencyMillis = latencyMillis;
    }

    public List<String> getActiveCampaigns(String segment) {
        SimulatedLatency.await(latencyMillis);
        return switch (segment) {
            case "prime" -> List.of("CAMP-PRIME-INVEST", "CAMP-CARTAO-INFINITE", "CAMP-PIX-SEGURO", "CAMP-APP-NOVO");
            case "empresas" -> List.of("CAMP-EMP-CAPITAL", "CAMP-EMP-MAQUININHA", "CAMP-PIX-SEGURO");
            default -> List.of("CAMP-CREDITO-PESSOAL", "CAMP-CARTAO-SEM-ANUIDADE", "CAMP-PIX-SEGURO",
                    "CAMP-APP-NOVO", "CAMP-POUPANCA");
        };
    }
}
