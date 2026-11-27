package fr.isima.web.dons.web.support;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.Set;

/**
 * Pages d'erreur ({@code /error}, cible des {@code sendError}) : la page HTML
 * {@code erreur/{statut}} pour un navigateur, un problème RFC 9457 sinon. Reçoit les
 * erreurs traduites par {@link GestionnaireErreurs} comme celles survenues hors de
 * Spring MVC (filtres, sécurité, conteneur). Jamais mises en cache.
 */
@Controller
public class GestionnaireErreursHtml implements ErrorController {

    /** Statuts disposant d'une page dédiée ; les autres utilisent {@code erreur/erreur}. */
    private static final Set<Integer> PAGES_DEDIEES = Set.of(403, 404, 409, 412, 500);

    @RequestMapping(value = "${server.error.path:/error}", produces = MediaType.TEXT_HTML_VALUE)
    public String pageHtml(HttpServletRequest requete, HttpServletResponse reponse, Model modele) {
        ProblemDetail probleme = probleme(requete);
        reponse.setStatus(probleme.getStatus());
        reponse.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        modele.addAttribute("probleme", probleme).addAttribute("statut", probleme.getStatus());
        return PAGES_DEDIEES.contains(probleme.getStatus()) ? "erreur/" + probleme.getStatus() : "erreur/erreur";
    }

    @RequestMapping("${server.error.path:/error}")
    public ResponseEntity<ProblemDetail> probleme(HttpServletRequest requete, HttpServletResponse reponse) {
        ProblemDetail probleme = probleme(requete);
        return ResponseEntity.status(probleme.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .cacheControl(CacheControl.noStore())
                .body(probleme);
    }

    private static ProblemDetail probleme(HttpServletRequest requete) {
        if (requete.getAttribute(GestionnaireErreurs.ATTRIBUT_PROBLEME) instanceof ProblemDetail probleme) {
            return probleme;
        }
        Object code = requete.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        HttpStatus statut = code instanceof Integer valeur
                ? HttpStatus.resolve(valeur) : HttpStatus.INTERNAL_SERVER_ERROR;
        if (statut == null) {
            statut = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        Object message = requete.getAttribute(RequestDispatcher.ERROR_MESSAGE);
        String detail = statut.is5xxServerError() || message == null || message.toString().isBlank()
                ? null : message.toString();
        ProblemDetail probleme = GestionnaireErreurs.problemeGenerique(requete, statut, detail);
        Object uri = requete.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        if (uri != null) {
            probleme.setInstance(java.net.URI.create(uri.toString()));
        }
        return probleme;
    }
}
