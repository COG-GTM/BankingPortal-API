package com.webapp.bankingportal.site.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.webapp.bankingportal.site.entity.SiteProduct;

public interface SiteProductRepository extends JpaRepository<SiteProduct, Long> {
}
