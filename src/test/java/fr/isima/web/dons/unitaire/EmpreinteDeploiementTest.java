package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.web.support.EmpreinteDeploiement;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * L'empreinte de déploiement ne dépend que du contenu de l'application : identique
 * d'une instance à l'autre, elle change dès qu'un gabarit ou la feuille de style change.
 */
class EmpreinteDeploiementTest {

    /** Résolveur factice : un motif → des ressources en mémoire. */
    private static ResourcePatternResolver resolveur(Map<String, String> contenus) {
        return new PathMatchingResourcePatternResolver() {
            @Override
            public Resource[] getResources(String motif) {
                return contenus.entrySet().stream()
                        .map(e -> new ByteArrayResource(e.getValue().getBytes(StandardCharsets.UTF_8), e.getKey()))
                        .toArray(Resource[]::new);
            }
        };
    }

    @Test
    void memeContenu_memeEmpreinte_quelQueSoitLOrdre() {
        String a = EmpreinteDeploiement.calculer(resolveur(Map.of("style.css", ".entete{}", "base.html", "<html>")), "*");
        String b = EmpreinteDeploiement.calculer(resolveur(Map.of("base.html", "<html>", "style.css", ".entete{}")), "*");
        assertThat(a).isEqualTo(b).matches("[0-9a-f]{8}");
    }

    @Test
    void feuilleDeStyleModifiee_empreinteDifferente() {
        String avant = EmpreinteDeploiement.calculer(resolveur(Map.of("style.css", ".entete{}")), "*");
        String apres = EmpreinteDeploiement.calculer(resolveur(Map.of("style.css", ".entete{position:sticky}")), "*");
        assertThat(apres).isNotEqualTo(avant);
    }

    @Test
    void applicationCourante_empreinteStable() {
        assertThat(EmpreinteDeploiement.valeur()).matches("[0-9a-f]{8}").isEqualTo(EmpreinteDeploiement.valeur());
    }
}
