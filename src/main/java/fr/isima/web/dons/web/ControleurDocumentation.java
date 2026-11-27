package fr.isima.web.dons.web;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.service.RessourceIntrouvableException;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Documentation lisible des relations ({@code /documentation/{rel}}, cible du CURIE
 * {@code dons}) et des types d'erreur ({@code /documentation/erreurs/{code}}).
 * Contenu statique : {@code public, max-age=86400, immutable}.
 */
@Controller
public class ControleurDocumentation {

    @GetMapping(value = "/documentation", produces = MediaType.TEXT_HTML_VALUE)
    public String index(Model modele, HttpServletResponse reponse) {
        cache(reponse);
        modele.addAttribute("relations", CatalogueDocumentation.RELATIONS.values())
                .addAttribute("erreurs", CatalogueDocumentation.ERREURS.values());
        return "documentation";
    }

    @GetMapping(value = "/documentation/{rel}", produces = MediaType.TEXT_HTML_VALUE)
    public String relation(@PathVariable String rel, Model modele, HttpServletResponse reponse) {
        return entree(CatalogueDocumentation.RELATIONS.get(rel), "relation", rel, modele, reponse);
    }

    @GetMapping(value = "/documentation/erreurs/{code}", produces = MediaType.TEXT_HTML_VALUE)
    public String erreur(@PathVariable String code, Model modele, HttpServletResponse reponse) {
        return entree(CatalogueDocumentation.ERREURS.get(code), "erreur", code, modele, reponse);
    }

    private static String entree(CatalogueDocumentation.Entree entree, String genre, String nom, Model modele,
                                 HttpServletResponse reponse) {
        if (entree == null) {
            throw RessourceIntrouvableException.de("Documentation", nom);
        }
        cache(reponse);
        modele.addAttribute("entree", entree).addAttribute("genre", genre);
        return "documentation";
    }

    private static void cache(HttpServletResponse reponse) {
        reponse.setHeader(HttpHeaders.CACHE_CONTROL, ConfigurationCache.PUBLIC_TRES_LONG.getHeaderValue());
    }
}
