package fr.isima.web.dons;

import jakarta.servlet.http.Cookie;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Jeton CSRF transmis comme le fait un navigateur avec {@code CookieCsrfTokenRepository} :
 * cookie {@code XSRF-TOKEN} et même valeur dans le champ {@code _csrf}.
 * <p>
 * Remplace {@code SecurityMockMvcRequestPostProcessors.csrf()}, qui substitue au dépôt
 * de la chaîne de sécurité (singleton partagé par le contexte de test) un dépôt en
 * <b>session</b> : les tests suivants verraient alors des sessions que l'application
 * réelle ne crée jamais, ce qui fausserait la preuve d'absence d'état.
 */
public final class Csrf {

    public static final String COOKIE = "XSRF-TOKEN";
    public static final String PARAMETRE = "_csrf";

    private Csrf() {
    }

    public static RequestPostProcessor jeton() {
        return requete -> {
            String valeur = UUID.randomUUID().toString();
            List<Cookie> cookies = new ArrayList<>(requete.getCookies() == null ? List.of() : Arrays.asList(requete.getCookies()));
            cookies.add(new Cookie(COOKIE, valeur));
            requete.setCookies(cookies.toArray(Cookie[]::new));
            requete.addParameter(PARAMETRE, valeur);
            return requete;
        };
    }
}
