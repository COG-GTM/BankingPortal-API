package com.webapp.bankingportal.site.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.webapp.bankingportal.site.downstream.RatesClient;
import com.webapp.bankingportal.site.downstream.ReferenceRates;
import com.webapp.bankingportal.site.dto.HomeResponse;
import com.webapp.bankingportal.site.entity.CreditModality;
import com.webapp.bankingportal.site.entity.IofRule;
import com.webapp.bankingportal.site.repository.CreditModalityRepository;
import com.webapp.bankingportal.site.repository.IofRuleRepository;

// Covers SiteCaches javadoc: reference data is cached; site.cache.responses.enabled=false turns off only the response caches.
class SiteCachesTest {

    private final AtomicInteger rateCalls = new AtomicInteger();
    private final RatesClient countingRates = new RatesClient(0) {
        @Override
        public ReferenceRates getReferenceRates() {
            rateCalls.incrementAndGet();
            return super.getReferenceRates();
        }
    };

    private SiteCaches caches(boolean responseCache) {
        CreditModality pessoal = new CreditModality();
        pessoal.setCode("pessoal");
        pessoal.setMonthlySpread(BigDecimal.ONE);
        CreditModalityRepository modalities = mock(CreditModalityRepository.class);
        when(modalities.findAll()).thenReturn(List.of(pessoal));
        IofRule rule = new IofRule();
        rule.setFromDay(1);
        rule.setToDay(3650);
        IofRuleRepository iof = mock(IofRuleRepository.class);
        when(iof.findAllByOrderByFromDay()).thenReturn(List.of(rule));
        return new SiteCaches(countingRates, modalities, iof, responseCache);
    }

    @Test
    void referenceRatesAreLoadedOnceAndReused() {
        SiteCaches caches = caches(true);
        ReferenceRates first = caches.referenceRates();
        assertSame(first, caches.referenceRates());
        assertEquals(1, rateCalls.get());
        assertEquals(10.65, first.cdiAnnual());
    }

    @Test
    void modalityLookupByCode() {
        SiteCaches caches = caches(true);
        assertEquals("pessoal", caches.modality("pessoal").orElseThrow().getCode());
        assertTrue(caches.modality("cheque").isEmpty());
        assertEquals(1, caches.iofRules().size());
    }

    @Test
    void homeResponseIsCachedPerSegmentWhenEnabled() {
        SiteCaches caches = caches(true);
        AtomicInteger builds = new AtomicInteger();
        HomeResponse varejo = caches.home("varejo", s -> home(s, builds));
        assertSame(varejo, caches.home("varejo", s -> home(s, builds)));
        assertEquals("prime", caches.home("prime", s -> home(s, builds)).segmento());
        assertEquals(2, builds.get());
    }

    @Test
    void responseCachesAreBypassedWhenDisabledButReferenceDataStaysCached() {
        SiteCaches caches = caches(false);
        AtomicInteger builds = new AtomicInteger();
        caches.home("varejo", s -> home(s, builds));
        caches.home("varejo", s -> home(s, builds));
        assertEquals(2, builds.get());
        caches.referenceRates();
        caches.referenceRates();
        assertEquals(1, rateCalls.get());
    }

    private static HomeResponse home(String segment, AtomicInteger builds) {
        builds.incrementAndGet();
        return new HomeResponse(segment, null, List.of(), List.of(), List.of(), null);
    }
}
