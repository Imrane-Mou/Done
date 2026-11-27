package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.config.ProprietesApplication;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.securite.ServiceJeton;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServiceJetonTest {

    private static final String CLE = "une-cle-de-test-suffisamment-longue-pour-hmac";
    private static final Instant T0 = Instant.parse("2026-11-27T10:00:00Z");

    private static ServiceJeton service(String cle, Instant maintenant) {
        ProprietesApplication proprietes = new ProprietesApplication();
        proprietes.getSecurite().setCleSecrete(cle);
        proprietes.getSecurite().setDureeJeton(Duration.ofHours(1));
        return new ServiceJeton(proprietes, Clock.fixed(maintenant, ZoneOffset.UTC));
    }

    private static Utilisateur marie() {
        return new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie");
    }

    @Test
    void emettreVerifier_jetonIntegre_pseudoEtVersionRestitues() {
        ServiceJeton service = service(CLE, T0);
        String jeton = service.emettre(marie());

        assertThat(service.verifier(jeton)).contains("marie");
        assertThat(service.decoder(jeton)).hasValueSatisfying(charge -> {
            assertThat(charge.versionCompte()).isZero();
            assertThat(charge.expiration()).isEqualTo(T0.plus(Duration.ofHours(1)));
        });
    }

    @Test
    void verifier_autreInstanceMemeCle_accepte() {
        String jeton = service(CLE, T0).emettre(marie());
        // Aucun état partagé hormis la clé : n'importe quelle instance valide le jeton.
        assertThat(service(CLE, T0.plusSeconds(60)).verifier(jeton)).contains("marie");
    }

    @Test
    void verifier_jetonExpire_refuse() {
        String jeton = service(CLE, T0).emettre(marie());
        assertThat(service(CLE, T0.plus(Duration.ofHours(1))).verifier(jeton)).isEmpty();
        assertThat(service(CLE, T0.plus(Duration.ofMinutes(59))).verifier(jeton)).isPresent();
    }

    @Test
    void verifier_signatureFalsifiee_refuse() {
        ServiceJeton service = service(CLE, T0);
        String jeton = service.emettre(marie());
        String signatureAlteree = jeton.substring(0, jeton.length() - 2)
                + (jeton.endsWith("AA") ? "BB" : "AA");
        assertThat(service.verifier(signatureAlteree)).isEmpty();
    }

    @Test
    void verifier_autreCle_refuse() {
        String jeton = service(CLE, T0).emettre(marie());
        assertThat(service("une-autre-cle-de-test-tout-aussi-longue!!", T0).verifier(jeton)).isEmpty();
    }

    @Test
    void verifier_chargeAlteree_refuse() {
        ServiceJeton service = service(CLE, T0);
        String jeton = service.emettre(marie());
        String signature = jeton.substring(jeton.indexOf('.') + 1);
        long dansUnAn = T0.plus(Duration.ofDays(365)).getEpochSecond();
        String chargeForgee = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(("admin|" + dansUnAn + "|0").getBytes(StandardCharsets.UTF_8));

        assertThat(service.verifier(chargeForgee + "." + signature)).isEmpty();
    }

    @Test
    void decoder_changementDeVersionCompte_detectable() {
        ServiceJeton service = service(CLE, T0);
        Utilisateur marie = marie();
        String ancien = service.emettre(marie);

        marie.changerMotDePasse("nouveau-hash");

        assertThat(marie.getVersionCompte()).isEqualTo(1);
        assertThat(service.decoder(ancien)).hasValueSatisfying(c -> assertThat(c.versionCompte()).isZero());
        assertThat(service.decoder(service.emettre(marie)))
                .hasValueSatisfying(c -> assertThat(c.versionCompte()).isEqualTo(1));
    }

    @Test
    void verifier_jetonsMalFormes_refuses() {
        ServiceJeton service = service(CLE, T0);
        assertThat(service.verifier(null)).isEmpty();
        assertThat(service.verifier("")).isEmpty();
        assertThat(service.verifier("sans-point")).isEmpty();
        assertThat(service.verifier("a.b.c")).isEmpty();
        assertThat(service.verifier("!!!.???")).isEmpty();
        assertThat(service.verifier("x".repeat(600) + ".y")).isEmpty();
    }

    @Test
    void constructeur_cleTropCourte_refusAuDemarrage() {
        assertThatThrownBy(() -> service("trop-courte", T0))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 octets");
    }
}
