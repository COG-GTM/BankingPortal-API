package com.webapp.bankingportal.site.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.webapp.bankingportal.site.entity.SiteBanner;

public interface SiteBannerRepository extends JpaRepository<SiteBanner, Long> {

    List<SiteBanner> findByActiveTrueAndCampaignCodeInOrderByPosition(List<String> campaignCodes);
}
