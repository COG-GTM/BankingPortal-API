package com.webapp.bankingportal.site.service;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.webapp.bankingportal.site.downstream.BannerCmsClient;
import com.webapp.bankingportal.site.downstream.OffersEngineClient;
import com.webapp.bankingportal.site.dto.HomeResponse;
import com.webapp.bankingportal.site.dto.HomeResponse.BannerDto;
import com.webapp.bankingportal.site.dto.HomeResponse.OfferDto;
import com.webapp.bankingportal.site.dto.HomeResponse.ShortcutDto;
import com.webapp.bankingportal.site.dto.HomeResponse.SimulatorDefaults;
import com.webapp.bankingportal.site.entity.SiteBanner;
import com.webapp.bankingportal.site.entity.SiteOfferTag;
import com.webapp.bankingportal.site.repository.SiteBannerRepository;
import com.webapp.bankingportal.site.repository.SiteOfferRepository;
import com.webapp.bankingportal.site.repository.SiteProductRepository;

import lombok.val;

/** Aggregates everything the public home page needs into one response. */
@Service
public class SiteHomeService {

    /** Offer cards rendered on the home page. */
    static final int HOME_OFFERS = 8;
    static final Set<String> SEGMENTS = Set.of("varejo", "prime", "empresas");
    private static final long DOWNSTREAM_TIMEOUT_MS = 2_000;

    private final BannerCmsClient bannerCmsClient;
    private final OffersEngineClient offersEngineClient;
    private final SiteBannerRepository bannerRepository;
    private final SiteProductRepository productRepository;
    private final SiteOfferRepository offerRepository;
    private final SiteCaches caches;
    private final Executor executor;

    public SiteHomeService(BannerCmsClient bannerCmsClient, OffersEngineClient offersEngineClient,
            SiteBannerRepository bannerRepository, SiteProductRepository productRepository,
            SiteOfferRepository offerRepository, SiteCaches caches,
            SiteDownstreamPool downstreamPool) {
        this.bannerCmsClient = bannerCmsClient;
        this.offersEngineClient = offersEngineClient;
        this.bannerRepository = bannerRepository;
        this.productRepository = productRepository;
        this.offerRepository = offerRepository;
        this.caches = caches;
        this.executor = downstreamPool.executor();
    }

    public HomeResponse getHome(String segment) {
        if (!SEGMENTS.contains(segment)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Segmento inválido");
        }
        return caches.home(segment, this::buildHome);
    }

    private HomeResponse buildHome(String segment) {
        val ratesFuture = async(caches::referenceRates);
        val campaignsFuture = async(() -> bannerCmsClient.getActiveCampaigns(segment));
        val rankingFuture = async(() -> offersEngineClient.rankOffers(segment));

        val shortcuts = productRepository.findByShortcutTrueOrderByPosition().stream()
                .map(p -> new ShortcutDto(p.getCode(), p.getName(), p.getIcon(), p.getUrl()))
                .toList();

        val banners = bannerRepository.findByActiveTrueAndCampaignCodeInOrderByPosition(campaignsFuture.join())
                .stream()
                .map(b -> new BannerDto(b.getId(), b.getCampaignCode(), b.getTitle(), b.getSubtitle(),
                        b.getCtaLabel(), b.getCtaUrl(), b.getImageUrl(),
                        "/api/site/banners/" + b.getId() + "/texto-legal"))
                .toList();

        val ranking = rankingFuture.join();
        val top = ranking.subList(0, Math.min(HOME_OFFERS, ranking.size()));
        val offers = offerRepository.findBySegmentAndCodeIn(segment, top).stream()
                .sorted(Comparator.comparingInt(o -> top.indexOf(o.getCode())))
                .map(o -> new OfferDto(o.getCode(), o.getTitle(), o.getDescription(),
                        o.getProduct().getName(), o.getProduct().getUrl(),
                        o.getTags().stream().map(SiteOfferTag::getLabel).toList(), o.getCtaUrl()))
                .toList();

        return new HomeResponse(segment, ratesFuture.join(), banners, shortcuts, offers,
                new SimulatorDefaults("pessoal", 10000, 24, List.of("pessoal", "consignado", "veiculo")));
    }

    public String getLegalText(Long bannerId) {
        return bannerRepository.findByIdAndActiveTrue(bannerId).map(SiteBanner::getLegalText).orElse(null);
    }

    private <T> CompletableFuture<T> async(Supplier<T> call) {
        return CompletableFuture.supplyAsync(call, executor).orTimeout(DOWNSTREAM_TIMEOUT_MS, TimeUnit.MILLISECONDS);
    }
}
