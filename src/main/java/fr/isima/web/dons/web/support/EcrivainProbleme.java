package fr.isima.web.dons.web.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * Construction des réponses d'erreur RFC 9457 ({@code application/problem+json}),
 * y compris hors de Spring MVC (filtres de sécurité).
 */
@Component
public class EcrivainProbleme {

    private final ObjectMapper json;

    public EcrivainProbleme(ObjectMapper json) {
        this.json = json;
    }

    /**
     * @param code identifiant du type d'erreur, documenté sous {@code /documentation/erreurs/{code}}
     */
    public static ProblemDetail creer(HttpServletRequest requete, HttpStatus statut, String code,
                                      String titre, String detail) {
        ProblemDetail probleme = ProblemDetail.forStatusAndDetail(statut, detail);
        probleme.setTitle(titre);
        probleme.setType(URI.create(ServletUriComponentsBuilder.fromContextPath(requete)
                .path("/documentation/erreurs/{code}").buildAndExpand(code).toUriString()));
        probleme.setInstance(URI.create(requete.getRequestURI()));
        return probleme;
    }

    /** Écrit directement la réponse (non mise en cache : {@code no-store}). */
    public void ecrire(HttpServletRequest requete, HttpServletResponse reponse, HttpStatus statut,
                       String code, String titre, String detail) throws IOException {
        reponse.setStatus(statut.value());
        reponse.setContentType(TypesMedias.PROBLEM);
        reponse.setCharacterEncoding(StandardCharsets.UTF_8.name());
        reponse.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        json.writeValue(reponse.getOutputStream(), creer(requete, statut, code, titre, detail));
    }
}
