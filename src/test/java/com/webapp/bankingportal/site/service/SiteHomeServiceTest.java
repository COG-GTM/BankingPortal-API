package com.webapp.bankingportal.site.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.webapp.bankingportal.site.downstream.BannerCmsClient;
import com.webapp.bankingportal.site.downstream.OffersEngineClient;
import com.webapp.bankingportal.site.downstream.RatesClient;
import com.webapp.bankingportal.site.dto.HomeResponse;
import com.webapp.bankingportal.site.entity.SiteBanner;
import com.webapp.bankingportal.site.entity.SiteOffer;
import com.webapp.bankingportal.site.entity.SiteOfferTag;
import com.webapp.bankingportal.site.entity.SiteProduct;
import com.webapp.bankingportal.site.repository.CreditModalityRepository;
import com.webapp.bankingportal.site.repository.IofRuleRepository;
import com.webapp.bankingportal.site.repository.SiteBannerRepository;
import com.webapp.bankingportal.site.repository.SiteOfferRepository;
import com.webapp.bankingportal.site.repository.SiteProductRepository;

// Covers SiteHomeService: segment validation, top-8 offers in ranking order, banner legal-text links, 2s downstream timeout.
class SiteHomeServiceTest {

    private final SiteBannerRepository banners = mock(SiteBannerRepository.class);
    private final SiteProductRepository products = mock(SiteProductRepository.class);
    private final SiteOfferRepository offers = mock(SiteOfferRepository.class);
    private final SiteDownstreamPool pool = new SiteDownstreamPool();
    private final SiteCaches caches = new SiteCaches(new RatesClient(0), mock(CreditModalityRepository.class),
            mock(IofRuleRepository.class), false);

    @AfterEach
    void shutdownPool() {
        pool.destroy();
    }

    private SiteHomeService service(BannerCmsClient cms, OffersEngineClient engine) {
        return new SiteHomeService(cms, engine, banners, products, offers, caches, pool);
    }

    private static SiteProduct product(String code) {
        SiteProduct p = new SiteProduct();
        p.setCode(code);
        p.setName("Produto " + code);
        p.setIcon("icon-" + code);
        p.setUrl("/" + code);
        return p;
    }

    private static SiteOffer offer(String code) {
        SiteOffer o = new SiteOffer();
        o.setCode(code);
        o.setTitle("Título " + code);
        o.setDescription("Descrição " + code);
        o.setCtaUrl("/oferta/" + code);
        o.setProduct(product("conta"));
        o.getTags().add(new SiteOfferTag("Pix", o));
        return o;
    }

    private static SiteBanner banner(long id, String campaign) {
        SiteBanner b = new SiteBanner();
        b.setId(id);
        b.setCampaignCode(campaign);
        b.setTitle("Banner " + campaign);
        b.setActive(true);
        b.setLegalText("Texto legal " + campaign);
        return b;
    }

    @Test
    void unknownSegmentIsBadRequest() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service(new BannerCmsClient(0), new OffersEngineClient(0)).getHome("VAREJO"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertEquals("Segmento inválido", ex.getReason());
    }

    @Test
    void homeShowsTopEightOffersInRankingOrderWhateverTheRepositoryOrder() {
        when(products.findByShortcutTrueOrderByPosition()).thenReturn(List.of(product("conta"), product("pix")));
        when(banners.findByActiveTrueAndCampaignCodeInOrderByPosition(
                new BannerCmsClient(0).getActiveCampaigns("prime")))
                .thenReturn(List.of(banner(7, "CAMP-PRIME-INVEST")));
        List<String> top = new OffersEngineClient(0).rankOffers("prime").subList(0, SiteHomeService.HOME_OFFERS);
        List<SiteOffer> shuffled = new ArrayList<>(top.stream().map(SiteHomeServiceTest::offer).toList());
        Collections.reverse(shuffled);
        when(offers.findBySegmentAndCodeIn("prime", top)).thenReturn(shuffled);

        HomeResponse home = service(new BannerCmsClient(0), new OffersEngineClient(0)).getHome("prime");

        assertEquals("prime", home.segmento());
        assertEquals(top, home.ofertas().stream().map(HomeResponse.OfferDto::codigo).toList());
        assertEquals("OF-PRIME-40", home.ofertas().get(0).codigo());
        assertEquals(List.of("Pix"), home.ofertas().get(0).tags());
        assertEquals("Produto conta", home.ofertas().get(0).produto());
        assertEquals(List.of("conta", "pix"), home.atalhos().stream().map(HomeResponse.ShortcutDto::codigo).toList());
        assertEquals("/api/site/banners/7/texto-legal", home.banners().get(0).textoLegalUrl());
        assertEquals(10.65, home.taxasReferencia().cdiAnnual());
        assertEquals(new HomeResponse.SimulatorDefaults("pessoal", 10000, 24, List.of("pessoal", "consignado", "veiculo")),
                home.simulador());
    }

    @Test
    void fewerRankedOffersThanSlotsShowsAllOfThem() {
        OffersEngineClient shortRanking = new OffersEngineClient(0) {
            @Override
            public List<String> rankOffers(String segment) {
                return List.of("OF-EMPRESAS-03", "OF-EMPRESAS-01");
            }
        };
        when(offers.findBySegmentAndCodeIn(eq("empresas"), anyList()))
                .thenReturn(List.of(offer("OF-EMPRESAS-01"), offer("OF-EMPRESAS-03")));

        HomeResponse home = service(new BannerCmsClient(0), shortRanking).getHome("empresas");

        assertEquals(List.of("OF-EMPRESAS-03", "OF-EMPRESAS-01"),
                home.ofertas().stream().map(HomeResponse.OfferDto::codigo).toList());
    }

    @Test
    void slowDownstreamTimesOutAfterTwoSeconds() {
        BannerCmsClient hangingCms = new BannerCmsClient(0) {
            @Override
            public List<String> getActiveCampaigns(String segment) {
                try {
                    Thread.sleep(10_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return List.of();
            }
        };
        long start = System.nanoTime();
        CompletionException ex = assertThrows(CompletionException.class,
                () -> service(hangingCms, new OffersEngineClient(0)).getHome("varejo"));
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertInstanceOf(TimeoutException.class, ex.getCause());
        assertEquals(true, elapsedMs >= 2_000 && elapsedMs < 9_000, "elapsed " + elapsedMs + " ms");
    }

    @Test
    void legalTextOnlyForActiveBanners() {
        when(banners.findByIdAndActiveTrue(1L)).thenReturn(Optional.of(banner(1, "CAMP-POUPANCA")));
        when(banners.findByIdAndActiveTrue(2L)).thenReturn(Optional.empty());
        SiteHomeService service = service(new BannerCmsClient(0), new OffersEngineClient(0));
        assertEquals("Texto legal CAMP-POUPANCA", service.getLegalText(1L));
        assertNull(service.getLegalText(2L));
    }
}
