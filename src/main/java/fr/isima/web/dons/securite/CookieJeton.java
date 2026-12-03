package fr.isima.web.dons.securite;

import fr.isima.web.dons.config.ProprietesApplication;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;

/**
 * Transport du jeton pour le navigateur : cookie {@code HttpOnly},
 * {@code SameSite=Strict}, {@code Secure} en production, {@code Max-Age} aligné
 * sur l'expiration du jeton. Le chemin suit le contexte de l'application
 * (y compris un préfixe transmis par le reverse proxy).
 */
@Component
public class CookieJeton {

    public static final String NOM = "jeton";

    private final boolean securise;

    public CookieJeton(ProprietesApplication proprietes) {
        this.securise = proprietes.getSecurite().isCookieSecurise();
    }

    public String creer(String jeton, Duration duree, HttpServletRequest requete) {
        return construire(jeton, duree, requete);
    }

    /** Cookie vidé et expiré : la « déconnexion » ne nécessite aucun état serveur. */
    public String expirer(HttpServletRequest requete) {
        return construire("", Duration.ZERO, requete);
    }

    public static Optional<String> lire(HttpServletRequest requete) {
        Cookie[] cookies = requete.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        return Arrays.stream(cookies)
                .filter(c -> NOM.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank())
                .map(Cookie::getValue)
                .findFirst();
    }

    private String construire(String valeur, Duration duree, HttpServletRequest requete) {
        String contexte = requete.getContextPath();
        return ResponseCookie.from(NOM, valeur)
                .httpOnly(true)
                .secure(securise)
                .sameSite("Strict")
                .path(contexte == null || contexte.isEmpty() ? "/" : contexte + "/")
                .maxAge(duree)
                .build()
                .toString();
    }
}
