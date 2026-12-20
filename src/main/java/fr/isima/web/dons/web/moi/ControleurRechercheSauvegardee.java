package fr.isima.web.dons.web.moi;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.RechercheSauvegardee;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.DoublonException;
import fr.isima.web.dons.service.ServiceCategorie;
import fr.isima.web.dons.service.ServiceRecherche;
import fr.isima.web.dons.service.VersionAttendue;
import fr.isima.web.dons.web.categorie.ArbreCategories;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.LiensRecherche;
import fr.isima.web.dons.web.support.PageDto;
import fr.isima.web.dons.web.support.Pagination;
import fr.isima.web.dons.web.support.Redirections;
import fr.isima.web.dons.web.support.TypesMedias;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.PagedModel;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

import java.net.URI;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * Recherches sauvegardées de l'appelant ({@code /moi/recherches}). Le résultat
 * d'une recherche ({@code /resultats}) <b>est</b> la collection {@code /annonces}
 * filtrée par ses critères : {@code 303 See Other} vers cette URL.
 */
@Controller
@RequestMapping("/moi/recherches")
public class ControleurRechercheSauvegardee {

    static final String TYPE = "recherche";
    static final String MERGE_PATCH = "application/merge-patch+json";
    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};
    private static final Sort TRI = Sort.by(Sort.Order.asc("nom"));

    private final ServiceRecherche service;
    private final ServiceCategorie serviceCategorie;

    public ControleurRechercheSauvegardee(ServiceRecherche service, ServiceCategorie serviceCategorie) {
        this.service = service;
        this.serviceCategorie = serviceCategorie;
    }

    // ================================================================== HAL

    @GetMapping(produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<PagedModel<?>> listeHal(@PageableDefault(size = 20) Pageable pagination,
                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                  ServletWebRequest requete) {
        Page<RechercheSauvegardee> page = lister(pagination, moi);
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        if (Conditionnel.nonModifie(requete,
                Conditionnel.etagCollection(page, media, Conditionnel.requeteNormalisee(requete.getRequest())),
                Conditionnel.derniereModification(page, RechercheSauvegardee::getDateModification),
                ConfigurationCache.PRIVE)) {
            return null;
        }
        PagedModel<?> modele = Pagination.modele(page, page.map(ControleurRechercheSauvegardee::modele).getContent(),
                RechercheDto.class);
        modele.mapLink(IanaLinkRelations.SELF,
                lien -> lien.andAffordance(afford(methodOn(ControleurRechercheSauvegardee.class).creer(null, null))));
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE).body(modele);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<RechercheDto>> creer(@Valid @RequestBody FormulaireRecherche formulaire,
                                                           @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        RechercheSauvegardee recherche = service.creer(moi.getId(), formulaire.getNom(), formulaire.versCriteres(),
                formulaire.isNotificationsActivees());
        EntityModel<RechercheDto> modele = modele(recherche);
        return Conditionnel.validateurs(ResponseEntity.created(modele.getRequiredLink(IanaLinkRelations.SELF).toUri()),
                etag(recherche, PRODUITS_HAL[0]), recherche.getDateModification()).body(modele);
    }

    @GetMapping(value = "/{id}", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<RechercheDto>> detailHal(@PathVariable Long id,
                                                               @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                               ServletWebRequest requete) {
        RechercheSauvegardee recherche = service.consulter(id, moi.getId());
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        if (Conditionnel.nonModifie(requete, etag(recherche, media), recherche.getDateModification(),
                ConfigurationCache.PRIVE)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE).body(modele(recherche));
    }

    /** Remplacement complet. */
    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<RechercheDto>> remplacer(@PathVariable Long id,
                                                               @Valid @RequestBody FormulaireRecherche formulaire,
                                                               @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                               HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        RechercheSauvegardee recherche = service.remplacer(id, moi.getId(), attendue, formulaire.getNom(),
                formulaire.versCriteres(), formulaire.isNotificationsActivees());
        return representationEcrite(recherche, requete);
    }

    /** Modification partielle, par exemple {@code {"notificationsActivees": false}}. */
    @PatchMapping(value = "/{id}", consumes = {MERGE_PATCH, MediaType.APPLICATION_JSON_VALUE},
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<RechercheDto>> modifier(@PathVariable Long id,
                                                              @Valid @RequestBody ModificationRecherche modification,
                                                              @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                              HttpServletRequest requete) {
        return representationEcrite(appliquer(id, modification, moi, requete), requete);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable Long id, @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                          HttpServletRequest requete) {
        service.supprimer(id, moi.getId(), Conditionnel.versionAttendue(requete, TYPE, id));
        return ResponseEntity.noContent().build();
    }

    /**
     * Exécute la recherche : {@code 303} vers {@code /annonces?…} — la même
     * collection, la même {@code Specification} que la recherche interactive.
     */
    @GetMapping("/{id}/resultats")
    public ResponseEntity<Void> resultats(@PathVariable Long id, @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        RechercheSauvegardee recherche = service.consulter(id, moi.getId());
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
                .location(URI.create(LiensRecherche.annonces(recherche.getCriteres())))
                .cacheControl(ConfigurationCache.PRIVE)
                .build();
    }

    // ================================================================= HTML

    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public String listeHtml(@PageableDefault(size = 20) Pageable pagination,
                            @AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                            ServletWebRequest requete) {
        Page<RechercheSauvegardee> page = lister(pagination, moi);
        // Les résumés nomment la catégorie : les catégories entrent dans l'ETag.
        ArbreCategories categories = ArbreCategories.de(serviceCategorie.toutes());
        if (Conditionnel.nonModifie(requete,
                Conditionnel.etagCollection(page, MediaType.TEXT_HTML,
                        Conditionnel.requeteNormalisee(requete.getRequest()) + "|categories=" + categories.empreinte()),
                Conditionnel.derniereModification(page, RechercheSauvegardee::getDateModification),
                ConfigurationCache.PRIVE)) {
            return null;
        }
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("categories", categories)
                .addAttribute("recherches", page.map(RechercheDto::de).getContent())
                .addAttribute("etags", page.map(r -> etag(r, MediaType.TEXT_HTML)).getContent())
                .addAttribute("page", PageDto.de(page));
        return "moi/recherches";
    }

    /** Affordance HTML : formulaire prérempli avec les critères de la recherche en cours. */
    @GetMapping(value = "/nouvelle", produces = MediaType.TEXT_HTML_VALUE)
    public String nouvelleHtml(@ModelAttribute("criteres") CritereRecherche criteres, Model modele,
                               ServletWebRequest requete) {
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("formulaire", FormulaireRecherche.depuis(criteres));
        return vueFormulaire(modele, null, null);
    }

    @GetMapping(value = "/{id}", produces = MediaType.TEXT_HTML_VALUE)
    public String detailHtml(@PathVariable Long id, @AuthenticationPrincipal UtilisateurAuthentifie moi,
                             Model modele, ServletWebRequest requete) {
        RechercheSauvegardee recherche = service.consulter(id, moi.getId());
        ArbreCategories categories = ArbreCategories.de(serviceCategorie.toutes());
        // Le sélecteur de catégorie fait partie de la page ; l'ETag reste utilisable comme If-Match.
        String etag = Conditionnel.etagRessource(TYPE, recherche.getId(), recherche.getVersion(),
                "html-c" + categories.empreinte());
        if (Conditionnel.nonModifie(requete, etag, recherche.getDateModification(), ConfigurationCache.PRIVE)) {
            return null;
        }
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("formulaire", FormulaireRecherche.depuis(recherche)).addAttribute("categories", categories);
        return vueFormulaire(modele, id, etag);
    }

    @PostMapping(consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView creerDepuisFormulaire(@Valid @ModelAttribute("formulaire") FormulaireRecherche formulaire,
                                              BindingResult erreurs,
                                              @AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele) {
        if (erreurs.hasErrors()) {
            return formulaireInvalide(modele, null, null, HttpStatus.BAD_REQUEST);
        }
        try {
            service.creer(moi.getId(), formulaire.getNom(), formulaire.versCriteres(), formulaire.isNotificationsActivees());
        } catch (DoublonException e) {
            erreurs.rejectValue(e.getChamp(), "doublon", e.getMessage());
            return formulaireInvalide(modele, null, null, HttpStatus.CONFLICT);
        }
        return Redirections.voirAutre("/moi/recherches?message=recherche-enregistree");
    }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView remplacerDepuisFormulaire(@PathVariable Long id,
                                                  @Valid @ModelAttribute("formulaire") FormulaireRecherche formulaire,
                                                  BindingResult erreurs,
                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                  Model modele, HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        String etag = requete.getHeader(HttpHeaders.IF_MATCH);
        if (erreurs.hasErrors()) {
            return formulaireInvalide(modele, id, etag, HttpStatus.BAD_REQUEST);
        }
        try {
            service.remplacer(id, moi.getId(), attendue, formulaire.getNom(), formulaire.versCriteres(),
                    formulaire.isNotificationsActivees());
        } catch (DoublonException e) {
            erreurs.rejectValue(e.getChamp(), "doublon", e.getMessage());
            return formulaireInvalide(modele, id, etag, HttpStatus.CONFLICT);
        }
        return Redirections.voirAutre("/moi/recherches?message=recherche-modifiee");
    }

    /** Bascule des notifications depuis la liste ({@code notificationsActivees=true|false}). */
    @PatchMapping(value = "/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView modifierDepuisFormulaire(@PathVariable Long id,
                                                 @Valid @ModelAttribute ModificationRecherche modification,
                                                 BindingResult erreurs,
                                                 @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                 HttpServletRequest requete) {
        if (erreurs.hasErrors()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Modification invalide");
        }
        RechercheSauvegardee recherche = appliquer(id, modification, moi, requete);
        return Redirections.voirAutre("/moi/recherches?message={message}", recherche.isNotificationsActivees()
                ? "notifications-recherche-activees" : "notifications-recherche-desactivees");
    }

    @DeleteMapping(value = "/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView supprimerDepuisFormulaire(@PathVariable Long id,
                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                  HttpServletRequest requete) {
        service.supprimer(id, moi.getId(), Conditionnel.versionAttendue(requete, TYPE, id));
        return Redirections.voirAutre("/moi/recherches?message=recherche-supprimee");
    }

    // ---------------------------------------------------------------- interne

    private Page<RechercheSauvegardee> lister(Pageable pagination, UtilisateurAuthentifie moi) {
        return service.lister(moi.getId(), PageRequest.of(pagination.getPageNumber(), pagination.getPageSize(), TRI));
    }

    private RechercheSauvegardee appliquer(Long id, ModificationRecherche modification, UtilisateurAuthentifie moi,
                                           HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        CritereRecherche criteres = modification.modifieCriteres()
                ? modification.fusionnerAvec(service.consulter(id, moi.getId()).getCriteres())
                : null;
        return service.modifierPartiellement(id, moi.getId(), attendue, modification.getNom(), criteres,
                modification.getNotificationsActivees());
    }

    private static ResponseEntity<EntityModel<RechercheDto>> representationEcrite(RechercheSauvegardee recherche,
                                                                                  HttpServletRequest requete) {
        return Conditionnel.validateurs(ResponseEntity.ok(),
                        etag(recherche, TypesMedias.choisir(requete, PRODUITS_HAL)), recherche.getDateModification())
                .body(modele(recherche));
    }

    static String etag(RechercheSauvegardee recherche, MediaType media) {
        return Conditionnel.etagRessource(TYPE, recherche.getId(), recherche.getVersion(), media);
    }

    static EntityModel<RechercheDto> modele(RechercheSauvegardee recherche) {
        Long id = recherche.getId();
        Link self = linkTo(methodOn(ControleurRechercheSauvegardee.class).detailHal(id, null, null)).withSelfRel()
                .andAffordance(afford(methodOn(ControleurRechercheSauvegardee.class).remplacer(id, null, null, null)))
                .andAffordance(afford(methodOn(ControleurRechercheSauvegardee.class).modifier(id, null, null, null)))
                .andAffordance(afford(methodOn(ControleurRechercheSauvegardee.class).supprimer(id, null, null)));
        return EntityModel.of(RechercheDto.de(recherche), self,
                linkTo(methodOn(ControleurRechercheSauvegardee.class).resultats(id, null)).withRel("resultats"),
                Link.of(LiensRecherche.annonces(recherche.getCriteres()), "annonces"),
                linkTo(ControleurRechercheSauvegardee.class).withRel(IanaLinkRelations.COLLECTION));
    }

    private String vueFormulaire(Model modele, Long id, String etag) {
        if (!modele.containsAttribute("categories")) {
            modele.addAttribute("categories", ArbreCategories.de(serviceCategorie.toutes()));
        }
        modele.addAttribute("id", id).addAttribute("etag", etag)
                .addAttribute("mode", id == null ? "creation" : "edition")
                .addAttribute("etats", Etat.values()).addAttribute("modesRemise", ModeRemise.values());
        return "moi/recherche-formulaire";
    }

    private ModelAndView formulaireInvalide(Model modele, Long id, String etag, HttpStatus statut) {
        ModelAndView vue = new ModelAndView(vueFormulaire(modele, id, etag), modele.asMap());
        vue.setStatus(statut);
        return vue;
    }
}
