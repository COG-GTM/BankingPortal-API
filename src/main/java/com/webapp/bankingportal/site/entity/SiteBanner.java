package com.webapp.bankingportal.site.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "site_banner")
@Getter
@Setter
@NoArgsConstructor
public class SiteBanner {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String campaignCode;
    private String title;
    private String subtitle;
    private String ctaLabel;
    private String ctaUrl;
    private String imageUrl;
    private int position;
    private boolean active;

    @Column(columnDefinition = "TEXT")
    private String legalText;
}
