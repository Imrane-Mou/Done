package fr.isima.web.dons.web.support;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

/**
 * Un formulaire HTML ne peut pas poser d'en-tête : il embarque l'ETag de la
 * version affichée dans un champ caché {@code _etag}, recopié ici dans
 * {@code If-Match}. Le navigateur bénéficie ainsi de la même protection contre
 * les mises à jour perdues que l'API, <b>sans état serveur</b>.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class FiltreIfMatchFormulaire extends OncePerRequestFilter {

    public static final String PARAMETRE = "_etag";

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse, FilterChain chaine)
            throws ServletException, IOException {
        HttpServletRequest suite = requete;
        if (estFormulaire(requete) && requete.getHeader(HttpHeaders.IF_MATCH) == null) {
            String etag = requete.getParameter(PARAMETRE);
            if (etag != null && !etag.isBlank()) {
                suite = new RequeteAvecIfMatch(requete, etag.strip());
            }
        }
        chaine.doFilter(suite, reponse);
    }

    private static boolean estFormulaire(HttpServletRequest requete) {
        String type = requete.getContentType();
        if (type == null) {
            return false;
        }
        try {
            return MediaType.APPLICATION_FORM_URLENCODED.includes(MediaType.parseMediaType(type));
        } catch (InvalidMediaTypeException e) {
            return false;
        }
    }

    /** Requête dont l'en-tête {@code If-Match} est fourni par le champ {@code _etag}. */
    static final class RequeteAvecIfMatch extends HttpServletRequestWrapper {

        private final String etag;

        RequeteAvecIfMatch(HttpServletRequest requete, String etag) {
            super(requete);
            this.etag = etag;
        }

        @Override
        public String getHeader(String nom) {
            return HttpHeaders.IF_MATCH.equalsIgnoreCase(nom) ? etag : super.getHeader(nom);
        }

        @Override
        public Enumeration<String> getHeaders(String nom) {
            return HttpHeaders.IF_MATCH.equalsIgnoreCase(nom)
                    ? Collections.enumeration(List.of(etag)) : super.getHeaders(nom);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            List<String> noms = new ArrayList<>(Collections.list(super.getHeaderNames()));
            noms.add(HttpHeaders.IF_MATCH);
            return Collections.enumeration(noms);
        }
    }
}
