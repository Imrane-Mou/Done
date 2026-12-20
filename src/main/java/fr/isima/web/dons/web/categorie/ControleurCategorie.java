package fr.isima.web.dons.web.categorie;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.ServiceCategorie;
import fr.isima.web.dons.service.VersionAttendue;
import fr.isima.web.dons.web.annonce.ControleurAnnonce;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.Pagination;
import fr.isima.web.dons.web.support.Redirections;
import fr.isima.web.dons.web.support.TypesMedias;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.ModelAndView;

import java.util.List;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * Ressource catégorie : lecture publique (HAL et HTML), création et remplacement réservés
 * aux administrateurs (JSON, {@code If-Match} obligatoire pour remplacer). Pas de
 * suppression : une catégorie qui ne doit plus servir est fermée ({@code active: false}),
 * ses annonces la conservent.
 * <p>
 * En HTML, une catégorie, ce sont ses annonces : {@code GET /categories/{id}} redirige vers
 * {@code /annonces?categorie={id}}, qui inclut les annonces de ses sous-catégories.
 */
@Controller
@RequestMapping("/categories")
public class ControleurCategorie {

    static final String TYPE = "categorie";
    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};

    private final ServiceCategorie service;

    public ControleurCategorie(ServiceCategorie service) {
        this.service = service;
    }

    // ------------------------------------------------------------ collection

    /** Toute la hiérarchie : chaque catégorie principale suivie de ses sous-catégories. */
    @GetMapping(produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<CollectionModel<?>> listeHal(@AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                       ServletWebRequest requete) {
        ArbreCategories arbre = ArbreCategories.de(service.toutes());
        boolean administrateur = moi != null && moi.estAdministrateur();
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        if (Conditionnel.nonModifie(requete, etagCollection(arbre, Conditionnel.variante(media), administrateur),
                null, cache)) {
            return null;
        }
        List<EntityModel<CategorieDto>> contenu = arbre.aplatie().stream()
                .map(categorie -> modele(categorie, administrateur)).toList();
        Link self = linkTo(ControleurCategorie.class).withSelfRel();
        if (administrateur) {
            self = self.andAffordance(afford(methodOn(ControleurCategorie.class).creer(null, null)));
        }
        return ResponseEntity.ok().cacheControl(cache)
                .body(Pagination.collection(contenu, CategorieDto.class, List.of(self)));
    }

    /** Administrateurs : {@code 201}, {@code 409} si le nom est pris, {@code 422} si la hiérarchie l'interdit. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<CategorieDto>> creer(@Valid @RequestBody FormulaireCategorie formulaire,
                                                           @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        Categorie categorie = service.creer(moi.getId(), formulaire.versDonnees());
        EntityModel<CategorieDto> modele = modele(CategorieDto.de(categorie), true);
        return Conditionnel.validateurs(ResponseEntity.created(modele.getRequiredLink(IanaLinkRelations.SELF).toUri()),
                etag(categorie, Conditionnel.variante(PRODUITS_HAL[0]), true), null).body(modele);
    }

    // ------------------------------------------------------- ressource unique

    @GetMapping(value = "/{id}", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<CategorieDto>> detailHal(@PathVariable Long id,
                                                               @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                               ServletWebRequest requete) {
        Categorie categorie = service.consulter(id);
        boolean administrateur = moi != null && moi.estAdministrateur();
        String variante = Conditionnel.variante(TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL));
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        if (Conditionnel.nonModifie(requete, etag(categorie, variante, administrateur), null, cache)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(cache).body(modele(CategorieDto.de(categorie), administrateur));
    }

    /**
     * Remplacement complet (nom, description, parente, activation) : administrateurs,
     * {@code If-Match} obligatoire ({@code 428}, {@code 412}).
     */
    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<CategorieDto>> remplacer(@PathVariable Long id,
                                                               @Valid @RequestBody FormulaireCategorie formulaire,
                                                               @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                               HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        Categorie categorie = service.remplacer(id, moi.getId(), attendue, formulaire.versDonnees());
        String variante = Conditionnel.variante(TypesMedias.choisir(requete, PRODUITS_HAL));
        return Conditionnel.validateurs(ResponseEntity.ok(), etag(categorie, variante, true), null)
                .body(modele(CategorieDto.de(categorie), true));
    }

    // ===================================================== représentation HTML

    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public String listeHtml(@AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                            ServletWebRequest requete) {
        ArbreCategories arbre = ArbreCategories.de(service.toutes());
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        if (Conditionnel.nonModifie(requete, etagCollection(arbre, "html", false), null, cache)) {
            return null;
        }
        Conditionnel.cache(requete, cache);
        modele.addAttribute("categories", arbre);
        return "categorie/liste";
    }

    /** {@code 303} vers les annonces de la catégorie ({@code 404} si elle n'existe pas). */
    @GetMapping(value = "/{id}", produces = MediaType.TEXT_HTML_VALUE)
    public ModelAndView detailHtml(@PathVariable Long id) {
        service.consulter(id);
        return Redirections.voirAutre("/annonces?categorie={id}", id);
    }

    // ---------------------------------------------------------------- interne

    /** Annonces de la catégorie et de ses sous-catégories : {@code /annonces?categorie={id}}. */
    public static Link lienAnnonces(Long id) {
        return Link.of(linkTo(ControleurAnnonce.class).toUriComponentsBuilder().queryParam("categorie", id)
                .build().toUriString(), "annonces");
    }

    private static EntityModel<CategorieDto> modele(CategorieDto categorie, boolean administrateur) {
        Link self = linkTo(methodOn(ControleurCategorie.class).detailHal(categorie.id(), null, null)).withSelfRel();
        if (administrateur) {
            self = self.andAffordance(afford(methodOn(ControleurCategorie.class)
                    .remplacer(categorie.id(), null, null, null)));
        }
        EntityModel<CategorieDto> modele = EntityModel.of(categorie, self, lienAnnonces(categorie.id()));
        if (categorie.parentId() != null) {
            modele.add(linkTo(methodOn(ControleurCategorie.class).detailHal(categorie.parentId(), null, null))
                    .withRel("parent"));
        }
        return modele.add(linkTo(ControleurCategorie.class).withRel(IanaLinkRelations.COLLECTION));
    }

    /** La représentation d'un administrateur porte des affordances : son ETag diffère. */
    static String etag(Categorie categorie, String variante, boolean administrateur) {
        return Conditionnel.etagRessource(TYPE, categorie.getId(), categorie.getVersion(),
                variante + (administrateur ? "-a" : ""));
    }

    private static String etagCollection(ArbreCategories arbre, String variante, boolean administrateur) {
        return Conditionnel.etagFaible("categories|" + arbre.empreinte() + "|" + variante
                + (administrateur ? "|a" : ""));
    }
}
