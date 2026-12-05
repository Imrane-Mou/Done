package fr.isima.web.dons.web.support;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Aide des gabarits pour repérer la page courante dans le menu ({@code aria-current="page"}) :
 * {@code ${@navigation.dans('/lots')}}. Le chemin est celui de la requête, sans préfixe de
 * contexte ni de reverse proxy.
 */
@Component("navigation")
public class Navigation {

    /** Vrai si la page courante est {@code chemin} ou se trouve dessous ({@code /lots}, {@code /lots/3}). */
    public boolean dans(String chemin) {
        String courant = courant();
        return courant.equals(chemin) || courant.startsWith(chemin + "/");
    }

    /** Vrai si la page courante est exactement {@code chemin}. */
    public boolean sur(String chemin) {
        return courant().equals(chemin);
    }

    private static String courant() {
        RequestAttributes attributs = RequestContextHolder.getRequestAttributes();
        if (attributs instanceof ServletRequestAttributes servlet) {
            HttpServletRequest requete = servlet.getRequest();
            String chemin = requete.getServletPath();
            return chemin == null || chemin.isEmpty() ? "/" : chemin;
        }
        return "";
    }
}
