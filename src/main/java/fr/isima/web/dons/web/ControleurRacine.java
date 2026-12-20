package fr.isima.web.dons.web;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.ServiceAnnonce;
import fr.isima.web.dons.web.annonce.AnnonceDto;
import fr.isima.web.dons.web.annonce.ControleurAnnonce;
import fr.isima.web.dons.web.categorie.ControleurCategorie;
import fr.isima.web.dons.web.annonce.TriAnnonce;
import fr.isima.web.dons.web.jeton.ControleurJeton;
import fr.isima.web.dons.web.lot.ControleurLot;
import fr.isima.web.dons.web.messagerie.ControleurConversation;
import fr.isima.web.dons.web.moi.ControleurBlocage;
import fr.isima.web.dons.web.moi.ControleurFavori;
import fr.isima.web.dons.web.moi.ControleurMoi;
import fr.isima.web.dons.web.moi.ControleurNotification;
import fr.isima.web.dons.web.moi.ControleurRechercheSauvegardee;
import fr.isima.web.dons.web.reference.ControleurMotCle;
import fr.isima.web.dons.web.reference.ControleurZone;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.EmpreinteDeploiement;
import fr.isima.web.dons.web.support.TypesMedias;
import fr.isima.web.dons.web.utilisateur.ControleurUtilisateur;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.UriTemplate;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * Racine {@code /} : en HTML la page d'accueil (dernières annonces) ; en HAL le
 * point d'entrée hypermédia unique de l'API. Même politique de cache que toute
 * lecture publique ({@link ConfigurationCache#pourLecturePublique}).
 */
@Controller
public class ControleurRacine {

    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};
    private static final int DERNIERES_ANNONCES = 8;

    private final ServiceAnnonce serviceAnnonce;

    public ControleurRacine(ServiceAnnonce serviceAnnonce) {
        this.serviceAnnonce = serviceAnnonce;
    }

    /**
     * Point d'entrée de l'API : liens vers toutes les ressources, gabarit de recherche,
     * affordances d'inscription et d'authentification ; espace personnel si authentifié.
     */
    @GetMapping(value = "/", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<RepresentationRacine> racineHal(@AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                          ServletWebRequest requete) {
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        // Liens et affordances sont produits par le code : un déploiement peut les changer.
        // Le rôle compte aussi : la file de modération n'est proposée qu'aux administrateurs.
        String etag = "\"racine-" + Conditionnel.variante(TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL))
                + (moi == null ? "" : "-u" + moi.getId() + (moi.estAdministrateur() ? "-a" : ""))
                + "-" + EmpreinteDeploiement.valeur() + "\"";
        if (Conditionnel.nonModifie(requete, etag, null, cache)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(cache).body(racine(moi));
    }

    static RepresentationRacine racine(UtilisateurAuthentifie moi) {
        RepresentationRacine racine = new RepresentationRacine(moi == null ? null : moi.getPseudo());
        String base = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
        Link annonces = linkTo(ControleurAnnonce.class).withRel("annonces");
        racine.add(linkTo(methodOn(ControleurRacine.class).racineHal(null, null)).withSelfRel());
        racine.add(moi == null ? annonces
                : annonces.andAffordance(afford(methodOn(ControleurAnnonce.class).creer(null, null))));
        racine.add(Link.of(UriTemplate.of(base
                + "/annonces{?texte,categorie,departement,codePostal,etats,motsCles,modeRemise,uniquementEnLot,page,size,tri}"),
                "recherche"));
        racine.add(linkTo(ControleurCategorie.class).withRel("categories"));
        racine.add(linkTo(ControleurLot.class).withRel("lots"));
        racine.add(linkTo(ControleurMotCle.class).withRel("mots-cles"));
        racine.add(linkTo(ControleurZone.class).withRel("zones"));
        if (moi == null) {
            racine.add(Link.of(base + "/utilisateurs", "inscription")
                    .andAffordance(afford(methodOn(ControleurUtilisateur.class).inscrire(null))));
            racine.add(Link.of(base + "/jetons", "jetons")
                    .andAffordance(afford(methodOn(ControleurJeton.class).creer(null, null))));
        } else {
            racine.add(linkTo(ControleurMoi.class).withRel("moi"));
            racine.add(linkTo(ControleurFavori.class).withRel("mes-favoris"));
            racine.add(linkTo(ControleurRechercheSauvegardee.class).withRel("mes-recherches"));
            racine.add(linkTo(ControleurNotification.class).withRel("mes-notifications"));
            racine.add(linkTo(ControleurConversation.class).withRel("mes-conversations"));
            racine.add(linkTo(ControleurBlocage.class).withRel("mes-blocages"));
            racine.add(Link.of(UriTemplate.of(base + "/moi/blocages/{pseudo}"), "blocage"));
            racine.add(Link.of(UriTemplate.of(base + "/utilisateurs/{pseudo}/signalements"), "signalement-membre"));
            if (moi.estAdministrateur()) {
                racine.add(Link.of(base + "/signalements", "signalements"));
            }
            racine.add(Link.of(base + "/jetons", "jetons")
                    .andAffordance(afford(methodOn(ControleurJeton.class).supprimer(null))));
        }
        return racine;
    }

    @GetMapping(value = "/", produces = MediaType.TEXT_HTML_VALUE)
    public String accueilHtml(@AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                              ServletWebRequest requete) {
        Page<Annonce> dernieres = serviceAnnonce.rechercher(new CritereRecherche(),
                PageRequest.of(0, DERNIERES_ANNONCES, TriAnnonce.RECENT.tri()));
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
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
