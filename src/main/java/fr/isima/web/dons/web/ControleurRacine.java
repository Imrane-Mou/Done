package fr.isima.web.dons.web;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.ServiceAnnonce;
import fr.isima.web.dons.web.annonce.AnnonceDto;
import fr.isima.web.dons.web.annonce.TriAnnonce;
import fr.isima.web.dons.web.support.Conditionnel;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.context.request.ServletWebRequest;

import java.time.Duration;

/**
 * Racine {@code /} : en HTML la page d'accueil (dernières annonces) ; en HAL le
 * point d'entrée hypermédia unique de l'API.
 */
@Controller
public class ControleurRacine {

    /** {@code public, max-age=60} pour un visiteur anonyme. */
    static final CacheControl CACHE_ACCUEIL = CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic();
    private static final int DERNIERES_ANNONCES = 8;

    private final ServiceAnnonce serviceAnnonce;

    public ControleurRacine(ServiceAnnonce serviceAnnonce) {
        this.serviceAnnonce = serviceAnnonce;
    }

    @GetMapping(value = "/", produces = MediaType.TEXT_HTML_VALUE)
    public String accueilHtml(@AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                              ServletWebRequest requete) {
        Page<Annonce> dernieres = serviceAnnonce.rechercher(new CritereRecherche(),
                PageRequest.of(0, DERNIERES_ANNONCES, TriAnnonce.RECENT.tri()));
        CacheControl cache = moi == null ? CACHE_ACCUEIL : ConfigurationCache.PRIVE;
        String etag = Conditionnel.etagCollection(dernieres, MediaType.TEXT_HTML,
                "accueil|" + Conditionnel.requeteNormalisee(requete.getRequest())
                + "|appelant=" + (moi == null ? null : moi.getId()));
        if (Conditionnel.nonModifie(requete, etag,
                Conditionnel.derniereModification(dernieres, Annonce::getDateModification), cache)) {
            return null;
        }
        Conditionnel.cache(requete, cache);
        modele.addAttribute("annonces", dernieres.map(a -> AnnonceDto.de(a, null)).getContent())
                .addAttribute("totalAnnonces", dernieres.getTotalElements());
        return "accueil";
    }
}
