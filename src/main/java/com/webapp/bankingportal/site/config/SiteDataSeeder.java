package com.webapp.bankingportal.site.config;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.webapp.bankingportal.site.entity.CreditModality;
import com.webapp.bankingportal.site.entity.IofRule;
import com.webapp.bankingportal.site.entity.SiteBanner;
import com.webapp.bankingportal.site.entity.SiteOffer;
import com.webapp.bankingportal.site.entity.SiteOfferTag;
import com.webapp.bankingportal.site.entity.SiteProduct;
import com.webapp.bankingportal.site.repository.CreditModalityRepository;
import com.webapp.bankingportal.site.repository.IofRuleRepository;
import com.webapp.bankingportal.site.repository.SiteBannerRepository;
import com.webapp.bankingportal.site.repository.SiteOfferRepository;
import com.webapp.bankingportal.site.repository.SiteProductRepository;

import lombok.RequiredArgsConstructor;
import lombok.val;

/** Seeds fictional public-site content (banners, products, offers, credit rules) on an empty database. */
@Component
@RequiredArgsConstructor
public class SiteDataSeeder implements ApplicationRunner {

    private static final List<String> SEGMENTS = List.of("varejo", "prime", "empresas");
    private static final List<String> TAGS = List.of("Sem anuidade", "Contratação 100% digital", "Pix",
            "Cashback", "Seguro incluso", "Taxa reduzida", "Aprovação na hora", "Exclusivo app");

    private final SiteBannerRepository bannerRepository;
    private final SiteProductRepository productRepository;
    private final SiteOfferRepository offerRepository;
    private final CreditModalityRepository modalityRepository;
    private final IofRuleRepository iofRuleRepository;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (productRepository.count() > 0) {
            return;
        }
        seedBanners();
        val products = seedProducts();
        seedOffers(products);
        seedCredit();
    }

    private void seedBanners() {
        String[][] banners = {
                { "CAMP-CREDITO-PESSOAL", "Crédito pessoal com parcelas que cabem no bolso", "Simule em segundos e receba na conta no mesmo dia", "Simular agora", "/simulador" },
                { "CAMP-CARTAO-SEM-ANUIDADE", "Cartão sem anuidade para sempre", "Peça pelo app e use na hora com o cartão virtual", "Pedir cartão", "/cartoes" },
                { "CAMP-PIX-SEGURO", "Pix com proteção contra golpes", "Limites noturnos e alertas em tempo real", "Saiba mais", "/pix" },
                { "CAMP-APP-NOVO", "O novo app chegou", "Mais rápido, mais simples, com a sua cara", "Baixar app", "/app" },
                { "CAMP-POUPANCA", "Poupança programada", "Guarde todo mês sem pensar nisso", "Começar", "/poupanca" },
                { "CAMP-PRIME-INVEST", "Investimentos com especialista dedicado", "Carteira recomendada para o seu perfil", "Falar com especialista", "/prime/investimentos" },
                { "CAMP-CARTAO-INFINITE", "Cartão Infinite com salas VIP", "Pontos que não expiram e seguro viagem", "Conhecer", "/prime/cartoes" },
                { "CAMP-EMP-CAPITAL", "Capital de giro para a sua empresa", "Taxas a partir de 1,49% a.m.", "Simular", "/empresas/capital-de-giro" },
                { "CAMP-EMP-MAQUININHA", "Maquininha com taxa zero no primeiro mês", "Receba as vendas no mesmo dia", "Pedir maquininha", "/empresas/maquininha" },
        };
        for (int i = 0; i < banners.length; i++) {
            val b = new SiteBanner();
            b.setCampaignCode(banners[i][0]);
            b.setTitle(banners[i][1]);
            b.setSubtitle(banners[i][2]);
            b.setCtaLabel(banners[i][3]);
            b.setCtaUrl(banners[i][4]);
            b.setImageUrl("/static/site/banners/" + banners[i][0].toLowerCase() + ".jpg");
            b.setPosition(i);
            b.setActive(true);
            b.setLegalText(legalText(banners[i][1]));
            bannerRepository.save(b);
        }
    }

    private List<SiteProduct> seedProducts() {
        String[][] products = {
                { "conta", "Conta Corrente", "wallet", "/conta" },
                { "cartoes", "Cartões", "credit-card", "/cartoes" },
                { "emprestimos", "Empréstimos", "hand-coins", "/emprestimos" },
                { "investimentos", "Investimentos", "trending-up", "/investimentos" },
                { "seguros", "Seguros", "shield", "/seguros" },
                { "consorcio", "Consórcio", "car", "/consorcio" },
                { "financiamento", "Financiamento Imobiliário", "home", "/financiamento" },
                { "previdencia", "Previdência", "piggy-bank", "/previdencia" },
                { "pix", "Pix", "zap", "/pix" },
                { "cambio", "Câmbio", "globe", "/cambio" },
                { "capitalizacao", "Capitalização", "ticket", "/capitalizacao" },
                { "maquininha", "Maquininha", "smartphone", "/maquininha" },
        };
        for (int i = 0; i < products.length; i++) {
            val p = new SiteProduct();
            p.setCode(products[i][0]);
            p.setName(products[i][1]);
            p.setIcon(products[i][2]);
            p.setUrl(products[i][3]);
            p.setPosition(i);
            p.setShortcut(i < 8);
            productRepository.save(p);
        }
        return productRepository.findAll();
    }

    private void seedOffers(List<SiteProduct> products) {
        for (String segment : SEGMENTS) {
            for (int i = 1; i <= 40; i++) {
                val product = products.get(i % products.size());
                val o = new SiteOffer();
                o.setCode(String.format("OF-%s-%02d", segment.toUpperCase(), i));
                o.setSegment(segment);
                o.setTitle(product.getName() + " — oferta " + i);
                o.setDescription("Condição especial de " + product.getName().toLowerCase()
                        + " para clientes " + segment + ". Sujeito a análise de crédito.");
                o.setCtaUrl(product.getUrl() + "?oferta=" + o.getCode());
                o.setProduct(product);
                for (int t = 0; t < 4; t++) {
                    o.getTags().add(new SiteOfferTag(TAGS.get((i + t) % TAGS.size()), o));
                }
                offerRepository.save(o);
            }
        }
    }

    private void seedCredit() {
        modalityRepository.save(modality("pessoal", "Crédito Pessoal", 6, 72, "500", "100000", "2.95"));
        modalityRepository.save(modality("consignado", "Crédito Consignado", 12, 96, "1000", "250000", "0.95"));
        modalityRepository.save(modality("veiculo", "Financiamento de Veículo", 12, 60, "5000", "300000", "0.85"));
        int[][] ranges = { { 1, 180 }, { 181, 365 }, { 366, 3650 } };
        for (int[] range : ranges) {
            val r = new IofRule();
            r.setFromDay(range[0]);
            r.setToDay(range[1]);
            r.setDailyRate(new BigDecimal("0.000082"));
            iofRuleRepository.save(r);
        }
    }

    private static CreditModality modality(String code, String name, int minTerm, int maxTerm, String minAmount,
            String maxAmount, String spread) {
        val m = new CreditModality();
        m.setCode(code);
        m.setName(name);
        m.setMinTerm(minTerm);
        m.setMaxTerm(maxTerm);
        m.setMinAmount(new BigDecimal(minAmount));
        m.setMaxAmount(new BigDecimal(maxAmount));
        m.setMonthlySpread(new BigDecimal(spread));
        return m;
    }

    private static String legalText(String title) {
        val sb = new StringBuilder("Condições da campanha \"").append(title).append("\". ");
        for (int i = 1; i <= 12; i++) {
            sb.append("Item ").append(i).append(": oferta sujeita a análise e aprovação de crédito, ")
                    .append("disponível para clientes pessoa física com conta ativa; taxas, tarifas e prazos podem ")
                    .append("variar conforme o perfil e o relacionamento. Consulte o CET antes da contratação. ");
        }
        return sb.toString();
    }
}
