package fr.isima.web.dons.web.annonce;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.depot.VersionAnnonce;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Avis;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Zone;
import fr.isima.web.dons.securite.Appelant;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.ServiceAnnonce;
import fr.isima.web.dons.service.ServiceAvis;
import fr.isima.web.dons.service.ServiceCategorie;
import fr.isima.web.dons.service.ServiceFavori;
import fr.isima.web.dons.service.ServiceUtilisateur;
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
import org.springframework.data.web.PageableDefault;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.PagedModel;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * Ressource annonce. <b>Un seul contrôleur par ressource</b> : les représentations
 * HAL / HAL-FORMS / JSON (ici) et HTML partagent les mêmes URL, le même service et
 * la même logique conditionnelle ; seule la sérialisation diffère (négociation sur
 * {@code Accept}).
 * <p>
 * Lectures : ETag + Last-Modified + Cache-Control, {@code 304} si le client est à
 * jour. Écritures : {@code If-Match} obligatoire ({@code 428}), version vérifiée
 * dans la transaction ({@code 412}).
 */
@Controller
@RequestMapping("/annonces")
public class ControleurAnnonce {

    /** Valeur de {@code donneur} désignant l'appelant : ses annonces, brouillons compris. */
    static final String MOI = "moi";
    static final String MERGE_PATCH = "application/merge-patch+json";
    static final String TYPE = "annonce";

    /** Représentations programmatiques, dans l'ordre de préférence du serveur. */
    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};

    private final ServiceAnnonce service;
    private final ServiceUtilisateur serviceUtilisateur;
    private final ServiceFavori serviceFavori;
    private final ServiceCategorie serviceCategorie;
    private final ServiceAvis serviceAvis;
    private final AssembleurAnnonce assembleur;

    public ControleurAnnonce(ServiceAnnonce service, ServiceUtilisateur serviceUtilisateur,
                             ServiceFavori serviceFavori, ServiceCategorie serviceCategorie,
                             ServiceAvis serviceAvis, AssembleurAnnonce assembleur) {
        this.service = service;
        this.serviceUtilisateur = serviceUtilisateur;
        this.serviceFavori = serviceFavori;
        this.serviceCategorie = serviceCategorie;
        this.serviceAvis = serviceAvis;
        this.assembleur = assembleur;
    }

    // ------------------------------------------------------------ collection

    @GetMapping(produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<PagedModel<?>> rechercherHal(
            @Valid CritereRecherche criteres,
            @RequestParam(required = false) String donneur,
            @RequestParam(defaultValue = "recent") String tri,
            @PageableDefault(size = 20) Pageable pagination,
            @AuthenticationPrincipal UtilisateurAuthentifie moi,
            ServletWebRequest requete) {
        Page<Annonce> page = rechercher(criteres, donneur, tri, pagination, moi);
        Long appelant = Appelant.id(moi);
        Set<Long> favoris = favoris(page, appelant);
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        if (Conditionnel.nonModifie(requete, etagCollection(page, media, moi, favoris, requete.getRequest(), null),
                Conditionnel.derniereModification(page, Annonce::getDateModification), cache)) {
            return null;
        }
        List<EntityModel<AnnonceDto>> contenu = page.getContent().stream()
                .map(annonce -> assembleur.toModel(annonce, appelant, enFavori(favoris, annonce, appelant))).toList();
        PagedModel<?> modele = Pagination.modele(page, contenu, AnnonceDto.class);
        if (moi != null) {
            modele.mapLink(IanaLinkRelations.SELF,
                    lien -> lien.andAffordance(afford(methodOn(ControleurAnnonce.class).creer(null, null))));
        }
        return ResponseEntity.ok().cacheControl(cache).body(modele);
    }

    /** {@code If-None-Match: *} est accepté : un POST crée toujours une nouvelle ressource, sans écrasement. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<AnnonceDto>> creer(@Valid @RequestBody FormulaireAnnonce formulaire,
                                                         @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        Annonce annonce = service.creer(moi.getId(), formulaire.versDonnees());
        EntityModel<AnnonceDto> modele = assembleur.toModel(annonce, moi.getId(), false);
        return Conditionnel.validateurs(ResponseEntity.created(modele.getRequiredLink(IanaLinkRelations.SELF).toUri()),
                        etag(annonce, PRODUITS_HAL[0], moi.getId(), false), annonce.getDateModification())
                .body(modele);
    }

    // ------------------------------------------------------- ressource unique

    @GetMapping(value = "/{id}", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<AnnonceDto>> detailHal(@PathVariable Long id,
                                                             @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                             ServletWebRequest requete) {
        Long appelant = Appelant.id(moi);
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        // 1. Validateurs seuls (projection par clé primaire) : 304 sans charger ni sérialiser l'annonce.
        VersionAnnonce version = service.versionConsultable(id, appelant);
        boolean enFavori = serviceFavori.estEnFavori(appelant, id);
        if (Conditionnel.nonModifie(requete, etag(version, media, appelant, enFavori), version.dateModification(), cache)) {
            return null;
        }
        // 2. Représentation complète.
        Annonce annonce = service.consulter(id, appelant);
        Conditionnel.actualiser(requete, etag(annonce, media, appelant, enFavori), annonce.getDateModification());
        return ResponseEntity.ok().cacheControl(cache)
                .body(assembleur.toModel(annonce, appelant, appelant == null ? null : enFavori));
    }

    /** Remplacement complet. */
    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<AnnonceDto>> modifier(@PathVariable Long id,
                                                            @Valid @RequestBody FormulaireAnnonce formulaire,
                                                            @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                            HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        return representationEcrite(service.remplacer(id, moi.getId(), attendue, formulaire.versDonnees()), moi, requete);
    }

    /** Modification partielle, dont le changement de statut ({@code {"statut":"PUBLIEE"}}). */
    @PatchMapping(value = "/{id}", consumes = {MERGE_PATCH, MediaType.APPLICATION_JSON_VALUE},
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<AnnonceDto>> modifierPartiellement(
            @PathVariable Long id, @Valid @RequestBody ModificationAnnonce modification,
            @AuthenticationPrincipal UtilisateurAuthentifie moi, HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        return representationEcrite(
                service.modifierPartiellement(id, moi.getId(), attendue, modification.versDonnees()), moi, requete);
    }

    /** Retrait de l'annonce. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable Long id, @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                          HttpServletRequest requete) {
        service.retirer(id, moi.getId(), Conditionnel.versionAttendue(requete, TYPE, id));
        return ResponseEntity.noContent().build();
    }

    // ------------------------------------------------- sous-ressource mots-clés

    @GetMapping(value = "/{id}/mots-cles", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<MotsClesAnnonce>> motsClesHal(@PathVariable Long id,
                                                                    @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                                    ServletWebRequest requete) {
        Long appelant = Appelant.id(moi);
        String variante = "mots-cles-" + Conditionnel.variante(TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL));
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        VersionAnnonce version = service.versionConsultable(id, appelant);
        if (Conditionnel.nonModifie(requete, Conditionnel.etagRessource(TYPE, id, version.version(), variante),
                version.dateModification(), cache)) {
            return null;
        }
        Annonce annonce = service.consulter(id, appelant);
        Conditionnel.actualiser(requete, Conditionnel.etagRessource(TYPE, id, annonce.getVersion(), variante),
                annonce.getDateModification());
        return ResponseEntity.ok().cacheControl(cache).body(modeleMotsCles(annonce));
    }

    @PutMapping(value = "/{id}/mots-cles", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<MotsClesAnnonce>> remplacerMotsCles(
            @PathVariable Long id, @Valid @RequestBody MotsClesAnnonce motsCles,
            @AuthenticationPrincipal UtilisateurAuthentifie moi, HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        Annonce annonce = service.remplacerMotsCles(id, moi.getId(), attendue, motsCles.motsCles());
        String variante = "mots-cles-" + Conditionnel.variante(TypesMedias.choisir(requete, PRODUITS_HAL));
        return Conditionnel.validateurs(ResponseEntity.ok(),
                        Conditionnel.etagRessource(TYPE, id, annonce.getVersion(), variante), annonce.getDateModification())
                .body(modeleMotsCles(annonce));
    }

    /** Ajout idempotent (opération sur un ensemble : pas de mise à jour perdue possible, pas d'If-Match). */
    @PutMapping("/{id}/mots-cles/{libelle}")
    public ResponseEntity<Void> ajouterMotCle(@PathVariable Long id, @PathVariable String libelle,
                                              @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        service.ajouterMotCle(id, moi.getId(), libelle);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}/mots-cles/{libelle}")
    public ResponseEntity<Void> retirerMotCle(@PathVariable Long id, @PathVariable String libelle,
                                              @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        service.retirerMotCle(id, moi.getId(), libelle);
        return ResponseEntity.noContent().build();
    }

    // ===================================================== représentation HTML

    /** Recherche HTML : mêmes critères, même service, même logique conditionnelle que la variante HAL. */
    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public String rechercherHtml(@Valid @ModelAttribute("criteres") CritereRecherche criteres, BindingResult erreurs,
                                 @RequestParam(required = false) String donneur,
                                 @RequestParam(defaultValue = "recent") String tri,
                                 @PageableDefault(size = 20) Pageable pagination,
                                 @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                 Model modele, ServletWebRequest requete) {
        // Sélecteur de catégorie des filtres : son contenu entre dans l'ETag de la page.
        ArbreCategories categories = ArbreCategories.de(serviceCategorie.toutes());
        referentiels(modele).addAttribute("tri", tri).addAttribute("donneur", donneur)
                .addAttribute("mesAnnonces", MOI.equals(donneur)).addAttribute("categories", categories);
        if (erreurs.hasErrors()) {
            requete.getResponse().setStatus(HttpStatus.BAD_REQUEST.value());
            Conditionnel.cache(requete, ConfigurationCache.AUCUN);
            return "annonce/liste";
        }
        Page<Annonce> page = rechercher(criteres, donneur, tri, pagination, moi);
        Long appelant = Appelant.id(moi);
        Set<Long> favoris = favoris(page, appelant);
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        if (Conditionnel.nonModifie(requete,
                etagCollection(page, MediaType.TEXT_HTML, moi, favoris, requete.getRequest(), categories),
                Conditionnel.derniereModification(page, Annonce::getDateModification), cache)) {
            return null;
        }
        Conditionnel.cache(requete, cache);
        modele.addAttribute("annonces", page.map(a -> AnnonceDto.de(a, enFavori(favoris, a, appelant))).getContent())
                .addAttribute("page", PageDto.de(page))
                .addAttribute("urlSauvegarde", LiensRecherche.avecCriteres(
                        ServletUriComponentsBuilder.fromCurrentContextPath().path("/moi/recherches/nouvelle"), criteres));
        return "annonce/liste";
    }

    @GetMapping(value = "/{id}", produces = MediaType.TEXT_HTML_VALUE)
    public String detailHtml(@PathVariable Long id, @AuthenticationPrincipal UtilisateurAuthentifie moi,
                             Model modele, ServletWebRequest requete) {
        Long appelant = Appelant.id(moi);
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        VersionAnnonce version = service.versionConsultable(id, appelant);
        boolean enFavori = serviceFavori.estEnFavori(appelant, id);
        // Après son avis, une partie du don ne voit plus le formulaire d'évaluation.
        boolean aEvalue = serviceAvis.aEvalue(id, appelant);
        if (Conditionnel.nonModifie(requete, etag(version, MediaType.TEXT_HTML, appelant, enFavori, aEvalue),
                version.dateModification(), cache)) {
            return null;
        }
        Annonce annonce = service.consulter(id, appelant);
        String etag = etag(annonce, MediaType.TEXT_HTML, appelant, enFavori, aEvalue);
        Conditionnel.actualiser(requete, etag, annonce.getDateModification());
        Conditionnel.cache(requete, cache);
        boolean estDonneur = annonce.estDonneePar(appelant);
        modele.addAttribute("annonce", AnnonceDto.de(annonce, appelant == null ? null : enFavori, appelant))
                .addAttribute("estDonneur", estDonneur)
                // ETag de la version affichée : renvoyé par les formulaires (_etag → If-Match)
                .addAttribute("etag", etag)
                .addAttribute("categorie", annonce.getCategorie().getNom())
                .addAttribute("transitions", estDonneur ? transitionsProposees(annonce.getStatut()) : List.of())
                .addAttribute("peutEvaluer", !aEvalue && Avis.estEvaluable(annonce)
                        && Avis.autrePartie(annonce, appelant) != null)
                .addAttribute("maxPhotos", Annonce.MAX_PHOTOS);
        return "annonce/detail";
    }

    /** Affordance HTML : formulaire de création, prérempli avec la zone par défaut du donneur. */
    @GetMapping(value = "/nouvelle", produces = MediaType.TEXT_HTML_VALUE)
    public String nouvelleHtml(@AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                               ServletWebRequest requete) {
        FormulaireAnnonce formulaire = new FormulaireAnnonce();
        formulaire.setCategorie(Categorie.ID_PAR_DEFAUT);
        Zone zone = serviceUtilisateur.parId(moi.getId()).getZoneDefaut();
        if (zone != null) {
            formulaire.setCodePostal(zone.getCodePostal());
            formulaire.setVille(zone.getVille());
        }
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("formulaire", formulaire);
        return vueFormulaire(modele, null, null);
    }

    /** Affordance HTML : formulaire prérempli, réservé au donneur. */
    @GetMapping(value = "/{id}/editer", produces = MediaType.TEXT_HTML_VALUE)
    public String editerHtml(@PathVariable Long id, @AuthenticationPrincipal UtilisateurAuthentifie moi,
                             Model modele, ServletWebRequest requete) {
        Annonce annonce = service.consulterModifiable(id, moi.getId());
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("formulaire", FormulaireAnnonce.depuis(annonce));
        return vueFormulaire(modele, id, etag(annonce, MediaType.TEXT_HTML, moi.getId(), false));
    }

    @PostMapping(consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView creerDepuisFormulaire(@Valid @ModelAttribute("formulaire") FormulaireAnnonce formulaire,
                                              BindingResult erreurs,
                                              @AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele) {
        if (erreurs.hasErrors()) {
            return formulaireInvalide(modele, null, null);
        }
        Annonce annonce = service.creer(moi.getId(), formulaire.versDonnees());
        return Redirections.voirAutre("/annonces/{id}?message={message}", annonce.getId(),
                annonce.getStatut() == StatutAnnonce.PUBLIEE ? "annonce-publiee" : "annonce-creee");
    }

    /** {@code _method=PUT} ; l'ETag affiché revient par le champ {@code _etag}. */
    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView modifierDepuisFormulaire(@PathVariable Long id,
                                                 @Valid @ModelAttribute("formulaire") FormulaireAnnonce formulaire,
                                                 BindingResult erreurs,
                                                 @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                 Model modele, HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        if (erreurs.hasErrors()) {
            return formulaireInvalide(modele, id, requete.getHeader(HttpHeaders.IF_MATCH));
        }
        service.remplacer(id, moi.getId(), attendue, formulaire.versDonnees());
        return Redirections.voirAutre("/annonces/{id}?message=annonce-modifiee", id);
    }

    /** {@code _method=PATCH} : changement de statut depuis la page de l'annonce. */
    @PatchMapping(value = "/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView modifierDepuisFormulaire(@PathVariable Long id,
                                                 @Valid @ModelAttribute ModificationAnnonce modification,
                                                 BindingResult erreurs,
                                                 @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                 HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        if (erreurs.hasErrors()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Modification invalide");
        }
        service.modifierPartiellement(id, moi.getId(), attendue, modification.versDonnees());
        return Redirections.voirAutre("/annonces/{id}?message=statut-modifie", id);
    }

    /** {@code _method=DELETE} : retrait, puis retour à « mes annonces ». */
    @DeleteMapping(value = "/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView supprimerDepuisFormulaire(@PathVariable Long id,
                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                  HttpServletRequest requete) {
        service.retirer(id, moi.getId(), Conditionnel.versionAttendue(requete, TYPE, id));
        return Redirections.voirAutre("/annonces?donneur=moi&message=annonce-retiree");
    }

    /** Statuts proposés au donneur (le retrait a son propre bouton). */
    static List<StatutAnnonce> transitionsProposees(StatutAnnonce courant) {
        return Arrays.stream(StatutAnnonce.values())
                .filter(courant::peutPasserA)
                .filter(cible -> cible != StatutAnnonce.RETIREE)
                .toList();
    }

    private static Model referentiels(Model modele) {
        return modele.addAttribute("etats", Etat.values())
                .addAttribute("modesRemise", ModeRemise.values())
                .addAttribute("tris", TriAnnonce.values());
    }

    /** Le formulaire propose les catégories ouvertes, plus la catégorie actuelle de l'annonce. */
    private String vueFormulaire(Model modele, Long id, String etag) {
        Long actuelle = modele.getAttribute("formulaire") instanceof FormulaireAnnonce f ? f.getCategorie() : null;
        referentiels(modele).addAttribute("id", id).addAttribute("etag", etag)
                .addAttribute("mode", id == null ? "creation" : "edition")
                .addAttribute("categories", ArbreCategories.de(serviceCategorie.toutes()).selectionnables(actuelle));
        return "annonce/formulaire";
    }

    /** Formulaire réaffiché avec ses erreurs : {@code 400}, sans perte de saisie. */
    private ModelAndView formulaireInvalide(Model modele, Long id, String etag) {
        ModelAndView vue = new ModelAndView(vueFormulaire(modele, id, etag), modele.asMap());
        vue.setStatus(HttpStatus.BAD_REQUEST);
        return vue;
    }

    // ------------------------------------------------- validateurs (partagés)

    /**
     * ETag d'une annonce pour un appelant : la représentation d'un appelant
     * authentifié est personnalisée (affordances du donneur, favori, pseudo…), son
     * ETag l'est donc aussi — y compris d'un utilisateur à l'autre sur un même
     * navigateur. Le jeton CSRF de la page HTML est ajouté par {@link Conditionnel}.
     * La version de la catégorie y figure : la page HTML affiche son nom, qu'un
     * administrateur peut changer sans que la version de l'annonce change.
     */
    static String etag(Long id, long version, long categorieVersion, Long donneurId, MediaType media,
                       Long appelantId, boolean enFavori) {
        return etag(id, version, categorieVersion, donneurId, media, appelantId, enFavori, false);
    }

    /** @param aEvalue l'appelant a déjà évalué ce don : la page HTML ne lui propose plus le formulaire d'avis */
    static String etag(Long id, long version, long categorieVersion, Long donneurId, MediaType media,
                       Long appelantId, boolean enFavori, boolean aEvalue) {
        String perspective = appelantId == null ? ""
                : (appelantId.equals(donneurId) ? "-p" : "-u" + appelantId) + (enFavori ? "f" : "") + (aEvalue ? "e" : "");
        return Conditionnel.etagRessource(TYPE, id, version,
                Conditionnel.variante(media) + "-c" + categorieVersion + perspective);
    }

    static String etag(VersionAnnonce version, MediaType media, Long appelantId, boolean enFavori) {
        return etag(version, media, appelantId, enFavori, false);
    }

    static String etag(VersionAnnonce version, MediaType media, Long appelantId, boolean enFavori, boolean aEvalue) {
        return etag(version.id(), version.version(), version.categorieVersion(), version.donneurId(), media,
                appelantId, enFavori, aEvalue);
    }

    static String etag(Annonce annonce, MediaType media, Long appelantId, boolean enFavori) {
        return etag(annonce, media, appelantId, enFavori, false);
    }

    static String etag(Annonce annonce, MediaType media, Long appelantId, boolean enFavori, boolean aEvalue) {
        return etag(annonce.getId(), annonce.getVersion(), annonce.getCategorie().getVersion(),
                annonce.getDonneur().getId(), media, appelantId, enFavori, aEvalue);
    }

    /**
     * L'empreinte couvre aussi les favoris de l'appelant parmi la page (ils changent la
     * représentation) et, pour la page HTML, les catégories proposées par ses filtres.
     */
    static String etagCollection(Page<Annonce> page, MediaType media, UtilisateurAuthentifie moi, Set<Long> favoris,
                                 HttpServletRequest requete, ArbreCategories categories) {
        String perspective = moi == null ? "anonyme"
                : "u" + moi.getId() + "|favoris=" + favoris.stream().sorted().map(String::valueOf)
                        .collect(Collectors.joining(","));
        return Conditionnel.etagCollection(page, media, Conditionnel.requeteNormalisee(requete) + "|" + perspective
                + (categories == null ? "" : "|categories=" + categories.empreinte()));
    }

    private Set<Long> favoris(Page<Annonce> page, Long appelantId) {
        return serviceFavori.favorisParmi(appelantId, page.map(Annonce::getId).getContent());
    }

    /** {@code null} pour un anonyme (le champ est alors absent de la représentation). */
    private static Boolean enFavori(Set<Long> favoris, Annonce annonce, Long appelantId) {
        return appelantId == null ? null : favoris.contains(annonce.getId());
    }

    // ---------------------------------------------------------------- interne

    /** Réponse à une écriture : la nouvelle représentation et ses nouveaux validateurs. */
    private ResponseEntity<EntityModel<AnnonceDto>> representationEcrite(Annonce annonce, UtilisateurAuthentifie moi,
                                                                         HttpServletRequest requete) {
        boolean enFavori = serviceFavori.estEnFavori(moi.getId(), annonce.getId());
        return Conditionnel.validateurs(ResponseEntity.ok(),
                        etag(annonce, TypesMedias.choisir(requete, PRODUITS_HAL), moi.getId(), enFavori),
                        annonce.getDateModification())
                .body(assembleur.toModel(annonce, moi.getId(), enFavori));
    }

    /** Même logique de recherche pour toutes les représentations. */
    Page<Annonce> rechercher(CritereRecherche criteres, String donneur, String tri, Pageable pagination,
                             UtilisateurAuthentifie moi) {
        Pageable pageTriee = PageRequest.of(pagination.getPageNumber(), pagination.getPageSize(),
                TriAnnonce.depuis(tri).tri());
        if (donneur == null || donneur.isBlank()) {
            return service.rechercher(criteres, pageTriee);
        }
        if (MOI.equals(donneur)) {
            if (moi == null) {
                throw new AuthenticationCredentialsNotFoundException("« donneur=moi » exige une authentification");
            }
            return service.rechercherMesAnnonces(moi.getId(), criteres, pageTriee);
        }
        return service.rechercherDuDonneur(donneur, criteres, pageTriee);
    }

    private static EntityModel<MotsClesAnnonce> modeleMotsCles(Annonce annonce) {
        return EntityModel.of(MotsClesAnnonce.de(annonce),
                linkTo(methodOn(ControleurAnnonce.class).motsClesHal(annonce.getId(), null, null)).withSelfRel(),
                linkTo(methodOn(ControleurAnnonce.class).detailHal(annonce.getId(), null, null)).withRel("annonce"));
    }
}
