package fr.isima.web.dons.securite;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Authentifie chaque requête à partir du jeton qu'elle porte — en-tête
 * {@code Authorization: Bearer} (clients programmatiques) ou cookie {@code jeton}
 * (navigateur). Le contexte de sécurité ne vit que le temps de la requête :
 * rien n'est conservé côté serveur entre deux requêtes.
 * <ul>
 *   <li>jeton d'en-tête invalide ⇒ {@code 401} immédiat ({@code error="invalid_token"}) ;</li>
 *   <li>cookie invalide ou expiré ⇒ requête anonyme et cookie purgé.</li>
 * </ul>
 */
public class FiltreJeton extends OncePerRequestFilter {

    private static final String PREFIXE_BEARER = "Bearer ";

    private final ServiceJeton serviceJeton;
    private final ServiceDetailsUtilisateur serviceDetails;
    private final CookieJeton cookieJeton;
    private final AuthenticationEntryPoint pointEntree;
    private final SecurityContextHolderStrategy strategie = SecurityContextHolder.getContextHolderStrategy();
    private final SecurityContextRepository depotContexte = new RequestAttributeSecurityContextRepository();
    private final WebAuthenticationDetailsSource sourceDetails = new WebAuthenticationDetailsSource();

    public FiltreJeton(ServiceJeton serviceJeton, ServiceDetailsUtilisateur serviceDetails,
                       CookieJeton cookieJeton, AuthenticationEntryPoint pointEntree) {
        this.serviceJeton = serviceJeton;
        this.serviceDetails = serviceDetails;
        this.cookieJeton = cookieJeton;
        this.pointEntree = pointEntree;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse, FilterChain chaine)
            throws ServletException, IOException {
        Optional<String> jetonEntete = jetonDeLEntete(requete);
        Optional<String> jeton = jetonEntete.or(() -> CookieJeton.lire(requete));
        if (jeton.isEmpty()) {
            chaine.doFilter(requete, reponse);
            return;
        }

        Optional<UtilisateurAuthentifie> utilisateur = authentifier(jeton.get());
        if (utilisateur.isEmpty()) {
            if (jetonEntete.isPresent()) {
                strategie.clearContext();
                pointEntree.commence(requete, reponse,
                        new JetonInvalideException("Jeton invalide, expiré ou révoqué"));
                return;
            }
            reponse.addHeader(HttpHeaders.SET_COOKIE, cookieJeton.expirer(requete));
            chaine.doFilter(requete, reponse);
            return;
        }

        UsernamePasswordAuthenticationToken authentification = UsernamePasswordAuthenticationToken
                .authenticated(utilisateur.get(), null, utilisateur.get().getAuthorities());
        authentification.setDetails(sourceDetails.buildDetails(requete));
        enregistrer(authentification, requete, reponse);
        chaine.doFilter(requete, reponse);
    }

    /** Signature, expiration, compte actif puis concordance de {@code versionCompte} avec le compte actuel. */
    private Optional<UtilisateurAuthentifie> authentifier(String jeton) {
        return serviceJeton.decoder(jeton).flatMap(charge -> {
            try {
                UtilisateurAuthentifie utilisateur = serviceDetails.loadUserByUsername(charge.pseudo());
                utilisateur.eraseCredentials();
                return utilisateur.isEnabled() && utilisateur.getVersionCompte() == charge.versionCompte()
                        ? Optional.of(utilisateur) : Optional.empty();
            } catch (UsernameNotFoundException e) {
                return Optional.empty();
            }
        });
    }

    private void enregistrer(Authentication authentification, HttpServletRequest requete,
                             HttpServletResponse reponse) {
        SecurityContext contexte = strategie.createEmptyContext();
        contexte.setAuthentication(authentification);
        strategie.setContext(contexte);
        depotContexte.saveContext(contexte, requete, reponse);
    }

    private static Optional<String> jetonDeLEntete(HttpServletRequest requete) {
        String entete = requete.getHeader(HttpHeaders.AUTHORIZATION);
        if (entete != null && entete.regionMatches(true, 0, PREFIXE_BEARER, 0, PREFIXE_BEARER.length())) {
            return Optional.of(entete.substring(PREFIXE_BEARER.length()).strip());
        }
        return Optional.empty();
    }
}
