package fr.isima.web.dons.web.support;

import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.view.RedirectView;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Après une écriture depuis un formulaire HTML : {@code 303 See Other} vers la
 * ressource (POST-redirect-GET), jamais un {@code 200} avec la page rendue.
 * <p>
 * Le message de confirmation voyage dans l'URL ({@code ?message=annonce-creee},
 * traduit par la vue) et <b>jamais</b> dans des attributs flash, qui reposent sur
 * la session HTTP.
 */
public final class Redirections {

    private Redirections() {
    }

    /**
     * @param gabarit chemin relatif au contexte de l'application, éventuellement avec
     *                variables ({@code /annonces/{id}?message=annonce-creee})
     */
    public static ModelAndView voirAutre(String gabarit, Object... variables) {
        String chemin = UriComponentsBuilder.fromUriString(gabarit).encode().buildAndExpand(variables).toUriString();
        RedirectView vue = new RedirectView(chemin, true);
        vue.setStatusCode(HttpStatus.SEE_OTHER);
        vue.setExposeModelAttributes(false);
        return new ModelAndView(vue);
    }
}
