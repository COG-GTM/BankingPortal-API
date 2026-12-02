package com.webapp.bankingportal.site.service;

import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.webapp.bankingportal.site.downstream.BannerCmsClient;
import com.webapp.bankingportal.site.downstream.OffersEngineClient;
import com.webapp.bankingportal.site.downstream.RatesClient;
import com.webapp.bankingportal.site.dto.HomeResponse;
import com.webapp.bankingportal.site.dto.HomeResponse.BannerDto;
import com.webapp.bankingportal.site.dto.HomeResponse.OfferDto;
import com.webapp.bankingportal.site.dto.HomeResponse.ShortcutDto;
import com.webapp.bankingportal.site.dto.HomeResponse.SimulatorDefaults;
import com.webapp.bankingportal.site.entity.SiteBanner;
import com.webapp.bankingportal.site.entity.SiteOfferTag;
import com.webapp.bankingportal.site.entity.SiteProduct;
import com.webapp.bankingportal.site.repository.SiteBannerRepository;
import com.webapp.bankingportal.site.repository.SiteOfferRepository;
import com.webapp.bankingportal.site.repository.SiteProductRepository;

import lombok.RequiredArgsConstructor;
import lombok.val;

/** Aggregates everything the public home page needs into one response. */
@Service
@RequiredArgsConstructor
public class SiteHomeService {

    private final RatesClient ratesClient;
    private final BannerCmsClient bannerCmsClient;
    private final OffersEngineClient offersEngineClient;
    private final SiteBannerRepository bannerRepository;
    private final SiteProductRepository productRepository;
    private final SiteOfferRepository offerRepository;

    @Transactional(readOnly = true)
    public HomeResponse getHome(String segment) {
        val rates = ratesClient.getReferenceRates();
        val campaigns = bannerCmsClient.getActiveCampaigns(segment);
        val ranking = offersEngineClient.rankOffers(segment);

        val banners = bannerRepository.findAll().stream()
                .filter(b -> b.isActive() && campaigns.contains(b.getCampaignCode()))
                .sorted(Comparator.comparingInt(SiteBanner::getPosition))
                .map(b -> new BannerDto(b.getId(), b.getCampaignCode(), b.getTitle(), b.getSubtitle(),
                        b.getCtaLabel(), b.getCtaUrl(), b.getImageUrl(), b.getLegalText()))
                .toList();

        val shortcuts = productRepository.findAll().stream()
                .filter(SiteProduct::isShortcut)
                .sorted(Comparator.comparingInt(SiteProduct::getPosition))
                .map(p -> new ShortcutDto(p.getCode(), p.getName(), p.getIcon(), p.getUrl()))
                .toList();

        val offers = offerRepository.findAll().stream()
                .filter(o -> segment.equals(o.getSegment()) && ranking.contains(o.getCode()))
                .sorted(Comparator.comparingInt(o -> ranking.indexOf(o.getCode())))
                .map(o -> new OfferDto(o.getCode(), o.getTitle(), o.getDescription(),
                        o.getProduct().getName(), o.getProduct().getUrl(),
                        o.getTags().stream().map(SiteOfferTag::getLabel).toList(), o.getCtaUrl()))
                .toList();

        return new HomeResponse(segment, rates, banners, shortcuts, offers,
                new SimulatorDefaults("pessoal", 10000, 24, List.of("pessoal", "consignado", "veiculo")));
    }
}
