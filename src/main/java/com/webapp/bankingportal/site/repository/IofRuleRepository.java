package com.webapp.bankingportal.site.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.webapp.bankingportal.site.entity.IofRule;

public interface IofRuleRepository extends JpaRepository<IofRule, Long> {

    @Query("select r from IofRule r where :day between r.fromDay and r.toDay")
    Optional<IofRule> findApplicable(int day);
}
