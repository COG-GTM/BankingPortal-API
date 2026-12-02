package com.webapp.bankingportal.site.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.webapp.bankingportal.site.entity.IofRule;

public interface IofRuleRepository extends JpaRepository<IofRule, Long> {

    List<IofRule> findAllByOrderByFromDay();
}
