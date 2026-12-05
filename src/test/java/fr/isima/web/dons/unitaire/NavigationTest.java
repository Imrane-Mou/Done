package fr.isima.web.dons.unitaire;

import static org.assertj.core.api.Assertions.assertThat;

import fr.isima.web.dons.web.support.Navigation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Repérage de la page courante dans le menu. */
class NavigationTest {

    private final Navigation navigation = new Navigation();

    private static void surLaPage(String chemin) {
        MockHttpServletRequest requete = new MockHttpServletRequest("GET", chemin);
        requete.setServletPath(chemin);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(requete));
    }

    @AfterEach
    void nettoyer() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void dans_laRubriqueEtSesSousPages() {
        surLaPage("/lots/3");

        assertThat(navigation.dans("/lots")).isTrue();
        assertThat(navigation.dans("/annonces")).isFalse();
    }

    @Test
    void dans_laRubriqueElleMeme() {
        surLaPage("/lots");

        assertThat(navigation.dans("/lots")).isTrue();
    }

    @Test
    void dans_neConfondPasLesPrefixesDeNoms() {
        surLaPage("/lotsdemo");

        assertThat(navigation.dans("/lots")).isFalse();
    }

    @Test
    void sur_exigeLeCheminExact() {
        surLaPage("/moi/favoris");

        assertThat(navigation.sur("/moi")).isFalse();
        assertThat(navigation.sur("/moi/favoris")).isTrue();
    }

    @Test
    void horsRequete_aucunePageCourante() {
        assertThat(navigation.dans("/lots")).isFalse();
        assertThat(navigation.sur("/")).isFalse();
    }
}
