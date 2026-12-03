package fr.isima.web.dons.web.support;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * {@code Vary: Accept, Authorization, Cookie} sur <b>toute</b> réponse négociée,
 * posé globalement pour ne jamais être oublié : sans lui, un cache partagé
 * servirait du HTML à un client JSON, ou la page d'un utilisateur à un autre.
 * Placé en tête de chaîne : les réponses 401/403 de la sécurité le portent aussi.
 * Les ressources statiques, identiques pour tous, en sont exemptées.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class FiltreVary extends OncePerRequestFilter {

    public static final String VALEUR = "Accept, Authorization, Cookie";

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse, FilterChain chaine)
            throws ServletException, IOException {
        reponse.addHeader(HttpHeaders.VARY, VALEUR);
        chaine.doFilter(requete, reponse);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest requete) {
        String chemin = requete.getRequestURI().substring(requete.getContextPath().length());
        return chemin.startsWith("/css/") || chemin.startsWith("/js/") || chemin.startsWith("/images/")
                || chemin.equals("/favicon.ico");
    }
}
