package fr.isima.web.dons.web.support;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.web.filter.ForwardedHeaderFilter;

import java.io.IOException;
import java.util.List;

/**
 * En-têtes posés par le mandataire inverse ({@code X-Forwarded-Host}, {@code -Proto},
 * {@code -Port}, {@code -Prefix}, {@code -For}, {@code Forwarded}) : appliqués par
 * {@link ForwardedHeaderFilter} si la connexion vient d'un mandataire de confiance
 * ({@code app.proxy.adresses-de-confiance}), <b>supprimés</b> sinon. Les croire de n'importe
 * quel client lui permettrait de choisir l'hôte des liens produits (et de les faire mettre
 * en cache pour tous), ou son adresse, qui sert de clé à la limitation des connexions.
 * <p>
 * {@code ForwardedHeaderFilter} retient la première adresse de {@code X-Forwarded-For} : le
 * mandataire doit donc la <b>remplacer</b> ({@code X-Forwarded-For $remote_addr} avec nginx,
 * cf. {@code deploiement/nginx.conf}) plutôt que compléter celle que le client a envoyée.
 */
public class FiltreMandataire implements Filter {

    private final List<IpAddressMatcher> mandataires;
    private final ForwardedHeaderFilter appliquer = new ForwardedHeaderFilter();
    private final ForwardedHeaderFilter supprimer = new ForwardedHeaderFilter();

    /** @throws IllegalArgumentException au démarrage, si une adresse ou une plage est mal écrite */
    public FiltreMandataire(List<String> adressesDeConfiance) {
        this.mandataires = adressesDeConfiance.stream().map(String::strip).filter(a -> !a.isEmpty())
                .map(IpAddressMatcher::new).toList();
        supprimer.setRemoveOnly(true);
    }

    @Override
    public void doFilter(ServletRequest requete, ServletResponse reponse, FilterChain chaine)
            throws IOException, ServletException {
        (deConfiance(requete.getRemoteAddr()) ? appliquer : supprimer).doFilter(requete, reponse, chaine);
    }

    /** Vrai si l'adresse directe de la connexion est celle d'un mandataire de confiance. */
    public boolean deConfiance(String adresse) {
        if (adresse == null || adresse.isBlank()) {
            return false;
        }
        try {
            return mandataires.stream().anyMatch(m -> m.matches(adresse));
        } catch (IllegalArgumentException adresseIllisible) {
            return false;
        }
    }
}
