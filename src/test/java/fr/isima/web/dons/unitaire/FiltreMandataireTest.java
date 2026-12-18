package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.config.ProprietesApplication;
import fr.isima.web.dons.web.support.FiltreMandataire;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/** Adresses de confiance du mandataire inverse (IPv4, IPv6, plages CIDR) et effet sur la requête. */
class FiltreMandataireTest {

    private final FiltreMandataire parDefaut =
            new FiltreMandataire(new ProprietesApplication.Proxy().getAdressesDeConfiance());

    @Test
    void parDefaut_boucleLocaleEtReseauxPrives() {
        assertThat(List.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1", "10.1.2.3", "172.20.0.3", "192.168.1.10", "fd00::1"))
                .allSatisfy(adresse -> assertThat(parDefaut.deConfiance(adresse)).as(adresse).isTrue());
    }

    @Test
    void parDefaut_adressesPubliquesRefusees() {
        assertThat(List.of("203.0.113.7", "172.32.0.1", "8.8.8.8", "2001:db8::1"))
                .allSatisfy(adresse -> assertThat(parDefaut.deConfiance(adresse)).as(adresse).isFalse());
    }

    @Test
    void adresseAbsenteOuIllisible_refusee() {
        assertThat(parDefaut.deConfiance(null)).isFalse();
        assertThat(parDefaut.deConfiance("")).isFalse();
        assertThat(parDefaut.deConfiance("   ")).isFalse();
        assertThat(parDefaut.deConfiance("pas-une-adresse")).isFalse();
    }

    @Test
    void listeConfiguree_remplaceLesValeursParDefaut_entreesVidesIgnorees() {
        FiltreMandataire filtre = new FiltreMandataire(List.of(" 198.51.100.0/24 ", ""));
        assertThat(filtre.deConfiance("198.51.100.9")).isTrue();
        assertThat(filtre.deConfiance("127.0.0.1")).isFalse();
    }

    /** Un nom d'hôte ne désigne pas une adresse : refusé dès le démarrage plutôt qu'ignoré. */
    @Test
    void nomDHote_refuseAuDemarrage() {
        assertThatIllegalArgumentException().isThrownBy(() -> new FiltreMandataire(List.of("proxy.interne")));
    }

    @Test
    void mandataireDeConfiance_adresseDuClientAppliquee() throws Exception {
        HttpServletRequest vue = filtrer(parDefaut, "10.0.0.20", "198.51.100.20");
        assertThat(vue.getRemoteAddr()).isEqualTo("198.51.100.20");
    }

    @Test
    void clientDirect_enTetesSupprimes() throws Exception {
        HttpServletRequest vue = filtrer(parDefaut, "203.0.113.7", "198.51.100.20");
        assertThat(vue.getRemoteAddr()).isEqualTo("203.0.113.7");
        assertThat(vue.getHeader("X-Forwarded-For")).isNull();
        assertThat(vue.getHeader("X-Forwarded-Host")).isNull();
        assertThat(vue.getServerName()).isEqualTo("localhost");
    }

    /** Requête vue par la suite de la chaîne. */
    private static HttpServletRequest filtrer(FiltreMandataire filtre, String adresseDirecte, String clientAnnonce)
            throws Exception {
        MockHttpServletRequest requete = new MockHttpServletRequest("GET", "/annonces");
        requete.setRemoteAddr(adresseDirecte);
        requete.addHeader("X-Forwarded-For", clientAnnonce);
        requete.addHeader("X-Forwarded-Host", "attaquant.example");
        MockFilterChain chaine = new MockFilterChain();
        filtre.doFilter(requete, new MockHttpServletResponse(), chaine);
        return (HttpServletRequest) chaine.getRequest();
    }
}
