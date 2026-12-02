package com.webapp.bankingportal.site.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.webapp.bankingportal.site.entity.CreditModality;

public interface CreditModalityRepository extends JpaRepository<CreditModality, Long> {

    Optional<CreditModality> findByCode(String code);
}
