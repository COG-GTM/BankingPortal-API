package com.webapp.bankingportal.site.dto;

import java.util.List;

import com.webapp.bankingportal.site.downstream.ReferenceRates;

public record HomeResponse(
        String segmento,
        ReferenceRates taxasReferencia,
        List<BannerDto> banners,
        List<ShortcutDto> atalhos,
        List<OfferDto> ofertas,
        SimulatorDefaults simulador) {

    public record BannerDto(Long id, String campanha, String titulo, String subtitulo, String ctaLabel,
            String ctaUrl, String imagemUrl, String textoLegalUrl) {
    }

    public record ShortcutDto(String codigo, String nome, String icone, String url) {
    }

    public record OfferDto(String codigo, String titulo, String descricao, String produto, String produtoUrl,
            List<String> tags, String ctaUrl) {
    }

    public record SimulatorDefaults(String modalidade, double valor, int prazo, List<String> modalidades) {
    }
}
