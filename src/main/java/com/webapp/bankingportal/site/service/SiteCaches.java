package com.webapp.bankingportal.site.service;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import com.webapp.bankingportal.site.downstream.RatesClient;
import com.webapp.bankingportal.site.downstream.ReferenceRates;
import com.webapp.bankingportal.site.dto.HomeResponse;
import com.webapp.bankingportal.site.dto.SimulationResponse;
import com.webapp.bankingportal.site.entity.CreditModality;
import com.webapp.bankingportal.site.entity.IofRule;
import com.webapp.bankingportal.site.repository.CreditModalityRepository;
import com.webapp.bankingportal.site.repository.IofRuleRepository;

/**
 * In-memory caches for public, non-personalized site data. Reference rates are refreshed in the
 * background so requests never wait on the rates service after the first load.
 */
@Component
public class SiteCaches {

    private final LoadingCache<String, ReferenceRates> rates;
    private final LoadingCache<String, Map<String, CreditModality>> modalities;
    private final LoadingCache<String, List<IofRule>> iofRules;
    private final boolean responseCacheEnabled;
    private final Cache<String, HomeResponse> homes = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofSeconds(30)).maximumSize(16).build();
    private final Cache<String, SimulationResponse> simulations = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(5)).maximumSize(5_000).build();

    /**
     * {@code site.cache.responses.enabled=false} turns off the home and simulation response caches
     * (reference data stays cached), to measure the uncached path.
     */
    public SiteCaches(RatesClient ratesClient, CreditModalityRepository modalityRepository,
            IofRuleRepository iofRuleRepository,
            @Value("${site.cache.responses.enabled:true}") boolean responseCacheEnabled) {
        this.responseCacheEnabled = responseCacheEnabled;
        this.rates = Caffeine.newBuilder()
                .refreshAfterWrite(Duration.ofMinutes(5))
                .expireAfterWrite(Duration.ofMinutes(30))
                .build(key -> ratesClient.getReferenceRates());
        this.modalities = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofMinutes(10))
                .build(key -> modalityRepository.findAll().stream()
                        .collect(Collectors.toUnmodifiableMap(CreditModality::getCode, m -> m)));
        this.iofRules = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofHours(1))
                .build(key -> iofRuleRepository.findAllByOrderByFromDay());
    }

    public ReferenceRates referenceRates() {
        return rates.get("current");
    }

    public Optional<CreditModality> modality(String code) {
        return Optional.ofNullable(modalities.get("all").get(code));
    }

    public List<IofRule> iofRules() {
        return iofRules.get("all");
    }

    public HomeResponse home(String segment, Function<String, HomeResponse> loader) {
        return responseCacheEnabled ? homes.get(segment, loader) : loader.apply(segment);
    }

    public SimulationResponse simulation(String key, Function<String, SimulationResponse> loader) {
        return responseCacheEnabled ? simulations.get(key, loader) : loader.apply(key);
    }
}
