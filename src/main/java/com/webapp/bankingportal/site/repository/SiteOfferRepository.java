package com.webapp.bankingportal.site.repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.webapp.bankingportal.site.entity.SiteOffer;

public interface SiteOfferRepository extends JpaRepository<SiteOffer, Long> {

    @EntityGraph(attributePaths = { "product", "tags" })
    List<SiteOffer> findBySegmentAndCodeIn(String segment, List<String> codes);
}
