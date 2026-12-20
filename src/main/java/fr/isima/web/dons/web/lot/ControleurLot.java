package fr.isima.web.dons.web.lot;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.StatutLot;
import fr.isima.web.dons.securite.Appelant;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.ServiceLot;
import fr.isima.web.dons.service.VersionAttendue;
import fr.isima.web.dons.web.annonce.AnnonceDto;
import fr.isima.web.dons.web.support.Conditionnel;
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
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.PagedModel;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.DigestUtils;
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

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * Ressource lot ({@code /lots}) et sous-collection de ses annonces
 * ({@code /lots/{id}/annonces/{annonceId}}). Mêmes URL pour HTML et HAL.
 */
@Controller
@RequestMapping("/lots")
public class ControleurLot {

    static final String TYPE = "lot";
    static final String MOI = "moi";
    static final String MERGE_PATCH = "application/merge-patch+json";
    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};
    private static final Sort TRI = Sort.by(Sort.Order.desc("dateCreation"), Sort.Order.desc("id"));

    private final ServiceLot service;
    private final AssembleurLot assembleur;

    public ControleurLot(ServiceLot service, AssembleurLot assembleur) {
        this.service = service;
        this.assembleur = assembleur;
    }

    // ================================================================== HAL

    @GetMapping(produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<PagedModel<?>> rechercherHal(@RequestParam(required = false) String donneur,
                                                       @PageableDefault(size = 20) Pageable pagination,
                                                       @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                       ServletWebRequest requete) {
        Page<Lot> page = rechercher(donneur, pagination, moi);
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        if (Conditionnel.nonModifie(requete, etagCollection(page, media, moi, requete.getRequest()),
                Conditionnel.derniereModification(page, ControleurLot::derniereModification), cache)) {
            return null;
        }
        PagedModel<?> modele = Pagination.modele(page, page.map(assembleur::toModel).getContent(), LotDto.class);
        if (moi != null) {
            modele.mapLink(IanaLinkRelations.SELF,
                    lien -> lien.andAffordance(afford(methodOn(ControleurLot.class).creer(null, null))));
        }
        return ResponseEntity.ok().cacheControl(cache).body(modele);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<RepresentationModel<?>> creer(@Valid @RequestBody FormulaireLot formulaire,
                                                        @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        Lot lot = service.creer(moi.getId(), formulaire.getTitre(), formulaire.getDescription(), formulaire.getAnnonces());
        RepresentationModel<?> modele = assembleur.detail(lot, moi.getId());
        return Conditionnel.validateurs(ResponseEntity.created(modele.getRequiredLink(IanaLinkRelations.SELF).toUri()),
                        etag(lot, PRODUITS_HAL[0], moi.getId()), derniereModification(lot))
                .body(modele);
    }

    /** Détail : le lot et ses annonces ; l'ETag couvre aussi la composition du lot. */
    @GetMapping(value = "/{id}", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<RepresentationModel<?>> detailHal(@PathVariable Long id,
                                                            @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                            ServletWebRequest requete) {
        Long appelant = Appelant.id(moi);
        Lot lot = service.consulter(id, appelant);
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        if (Conditionnel.nonModifie(requete, etag(lot, media, appelant), derniereModification(lot), cache)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(cache).body(assembleur.detail(lot, appelant));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<RepresentationModel<?>> modifier(@PathVariable Long id,
                                                           @Valid @RequestBody FormulaireLot formulaire,
                                                           @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                           HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        Lot lot = service.modifier(id, moi.getId(), attendue, formulaire.getTitre(), formulaire.getDescription());
        return representationEcrite(lot, moi, requete);
    }

    /** Modification partielle, dont le statut (propagé aux annonces du lot). */
    @PatchMapping(value = "/{id}", consumes = {MERGE_PATCH, MediaType.APPLICATION_JSON_VALUE},
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<RepresentationModel<?>> modifierPartiellement(@PathVariable Long id,
                                                                        @Valid @RequestBody ModificationLot modification,
                                                                        @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                                        HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        Lot lot = service.modifierPartiellement(id, moi.getId(), attendue, modification.getTitre(),
                modification.getDescription(), modification.getStatut());
        return representationEcrite(lot, moi, requete);
    }

    /**
     * Retrait du lot, comme {@code DELETE /annonces/{id}} : ses annonces redeviennent libres,
     * les conversations à son sujet sont conservées.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable Long id, @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                          HttpServletRequest requete) {
        service.retirer(id, moi.getId(), Conditionnel.versionAttendue(requete, TYPE, id));
        return ResponseEntity.noContent().build();
    }

    /** Sous-collection des annonces du lot. */
    @GetMapping(value = "/{id}/annonces", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<CollectionModel<?>> annoncesHal(@PathVariable Long id,
                                                          @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                          ServletWebRequest requete) {
        Long appelant = Appelant.id(moi);
        Lot lot = service.consulter(id, appelant);
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        if (Conditionnel.nonModifie(requete, etag(lot, "annonces-" + Conditionnel.variante(media), appelant),
                derniereModification(lot), cache)) {
            return null;
        }
        CollectionModel<?> modele = Pagination.collection(assembleur.annonces(lot, appelant), AnnonceDto.class, List.of(
                linkTo(methodOn(ControleurLot.class).annoncesHal(id, null, null)).withSelfRel(),
                linkTo(methodOn(ControleurLot.class).detailHal(id, null, null)).withRel("lot")));
        return ResponseEntity.ok().cacheControl(cache).body(modele);
    }

    /** Rattachement idempotent d'une annonce du même donneur ({@code 422} sinon). */
    @PutMapping("/{id}/annonces/{annonceId}")
    public ResponseEntity<Void> rattacher(@PathVariable Long id, @PathVariable Long annonceId,
                                          @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        service.rattacher(id, annonceId, moi.getId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}/annonces/{annonceId}")
    public ResponseEntity<Void> detacher(@PathVariable Long id, @PathVariable Long annonceId,
                                         @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        service.detacher(id, annonceId, moi.getId());
        return ResponseEntity.noContent().build();
    }

    // ================================================================= HTML

    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public String rechercherHtml(@RequestParam(required = false) String donneur,
                                 @PageableDefault(size = 20) Pageable pagination,
                                 @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                 Model modele, ServletWebRequest requete) {
        Page<Lot> page = rechercher(donneur, pagination, moi);
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        if (Conditionnel.nonModifie(requete, etagCollection(page, MediaType.TEXT_HTML, moi, requete.getRequest()),
                Conditionnel.derniereModification(page, ControleurLot::derniereModification), cache)) {
            return null;
        }
        Conditionnel.cache(requete, cache);
        modele.addAttribute("lots", page.map(LotDto::de).getContent())
                .addAttribute("page", PageDto.de(page))
                .addAttribute("mesLots", MOI.equals(donneur));
        return "lot/liste";
    }

    @GetMapping(value = "/{id}", produces = MediaType.TEXT_HTML_VALUE)
    public String detailHtml(@PathVariable Long id, @AuthenticationPrincipal UtilisateurAuthentifie moi,
                             Model modele, ServletWebRequest requete) {
        Long appelant = Appelant.id(moi);
        Lot lot = service.consulter(id, appelant);
        boolean estDonneur = lot.estConstituePar(appelant);
        List<Annonce> rattachables = estDonneur ? service.annoncesRattachables(appelant) : List.of();
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        String etag = etag(lot, MediaType.TEXT_HTML, appelant);
        // La page du donneur propose ses annonces rattachables : elles entrent dans le validateur.
        String validateur = rattachables.isEmpty() ? etag : etag.replace("-html", "-html-" + empreinte(rattachables));
        if (Conditionnel.nonModifie(requete, validateur, derniereModification(lot), cache)) {
            return null;
        }
        Conditionnel.cache(requete, cache);
        modele.addAttribute("lot", LotDto.de(lot))
                .addAttribute("annonces", lot.getAnnonces().stream().sorted(Comparator.comparing(Annonce::getId))
                        .filter(a -> a.estConsultablePar(appelant)).map(a -> AnnonceDto.de(a, null)).toList())
                .addAttribute("estDonneur", estDonneur)
                .addAttribute("connecte", appelant != null)
                .addAttribute("etag", etag)
                .addAttribute("transitions", estDonneur ? transitionsProposees(lot.getStatut()) : List.of())
                .addAttribute("rattachables", rattachables.stream().map(a -> AnnonceDto.de(a, null)).toList());
        return "lot/detail";
    }

    @GetMapping(value = "/nouveau", produces = MediaType.TEXT_HTML_VALUE)
    public String nouveauHtml(@AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                              ServletWebRequest requete) {
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("formulaire", new FormulaireLot());
        return vueFormulaire(modele, moi, null, null);
    }

    @GetMapping(value = "/{id}/editer", produces = MediaType.TEXT_HTML_VALUE)
    public String editerHtml(@PathVariable Long id, @AuthenticationPrincipal UtilisateurAuthentifie moi,
                             Model modele, ServletWebRequest requete) {
        Lot lot = service.consulterModifiable(id, moi.getId());
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("formulaire", FormulaireLot.depuis(lot));
        return vueFormulaire(modele, moi, id, etag(lot, MediaType.TEXT_HTML, moi.getId()));
    }

    @PostMapping(consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView creerDepuisFormulaire(@Valid @ModelAttribute("formulaire") FormulaireLot formulaire,
                                              BindingResult erreurs,
                                              @AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele) {
        if (erreurs.hasErrors()) {
            return formulaireInvalide(modele, moi, null, null);
        }
        Lot lot = service.creer(moi.getId(), formulaire.getTitre(), formulaire.getDescription(), formulaire.getAnnonces());
        return Redirections.voirAutre("/lots/{id}?message=lot-cree", lot.getId());
    }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView modifierDepuisFormulaire(@PathVariable Long id,
                                                 @Valid @ModelAttribute("formulaire") FormulaireLot formulaire,
                                                 BindingResult erreurs,
                                                 @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                 Model modele, HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        if (erreurs.hasErrors()) {
            return formulaireInvalide(modele, moi, id, requete.getHeader(HttpHeaders.IF_MATCH));
        }
        service.modifier(id, moi.getId(), attendue, formulaire.getTitre(), formulaire.getDescription());
        return Redirections.voirAutre("/lots/{id}?message=lot-modifie", id);
    }

    @PatchMapping(value = "/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView modifierStatutDepuisFormulaire(@PathVariable Long id,
                                                       @Valid @ModelAttribute ModificationLot modification,
                                                       BindingResult erreurs,
                                                       @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                       HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        if (erreurs.hasErrors()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Modification invalide");
        }
        service.modifierPartiellement(id, moi.getId(), attendue, modification.getTitre(),
                modification.getDescription(), modification.getStatut());
        return Redirections.voirAutre("/lots/{id}?message=statut-lot-modifie", id);
    }

    @DeleteMapping(value = "/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView supprimerDepuisFormulaire(@PathVariable Long id,
                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                  HttpServletRequest requete) {
        service.retirer(id, moi.getId(), Conditionnel.versionAttendue(requete, TYPE, id));
        return Redirections.voirAutre("/lots?donneur=moi&message=lot-retire");
    }

    @PutMapping(value = "/{id}/annonces/{annonceId}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView rattacherDepuisFormulaire(@PathVariable Long id, @PathVariable Long annonceId,
                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        service.rattacher(id, annonceId, moi.getId());
        return Redirections.voirAutre("/lots/{id}?message=annonce-ajoutee", id);
    }

    @DeleteMapping(value = "/{id}/annonces/{annonceId}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView detacherDepuisFormulaire(@PathVariable Long id, @PathVariable Long annonceId,
                                                 @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        service.detacher(id, annonceId, moi.getId());
        return Redirections.voirAutre("/lots/{id}?message=annonce-detachee", id);
    }

    // ---------------------------------------------------------- validateurs

    /**
     * ETag fort d'un lot : sa version <b>et</b> une empreinte de sa composition —
     * rattacher une annonce modifie l'annonce (côté propriétaire de la relation),
     * pas la version du lot, alors que la représentation change.
     */
    static String etag(Lot lot, MediaType media, Long appelantId) {
        return etag(lot, Conditionnel.variante(media), appelantId);
    }

    static String etag(Lot lot, String variante, Long appelantId) {
        String perspective = appelantId == null ? "" : lot.estConstituePar(appelantId) ? "-p" : "-u" + appelantId;
        return Conditionnel.etagRessource(TYPE, lot.getId(), lot.getVersion(),
                empreinte(lot.getAnnonces().stream().toList()) + "-" + variante + perspective);
    }

    private static String empreinte(List<Annonce> annonces) {
        String composition = annonces.stream().sorted(Comparator.comparing(Annonce::getId))
                .map(a -> a.getId() + ":" + a.getVersion()).collect(Collectors.joining(","));
        return DigestUtils.md5DigestAsHex(composition.getBytes(StandardCharsets.UTF_8)).substring(0, 10);
    }

    static Instant derniereModification(Lot lot) {
        return Stream.concat(Stream.of(lot.getDateModification()), lot.getAnnonces().stream().map(Annonce::getDateModification))
                .filter(Objects::nonNull).max(Instant::compareTo).orElse(null);
    }

    private static String etagCollection(Page<Lot> page, MediaType media, UtilisateurAuthentifie moi,
                                         HttpServletRequest requete) {
        String composition = page.stream().map(l -> l.getId() + ":" + l.getAnnonces().size())
                .collect(Collectors.joining(","));
        return Conditionnel.etagCollection(page, media, Conditionnel.requeteNormalisee(requete)
                + "|" + composition + "|" + (moi == null ? "anonyme" : "u" + moi.getId()));
    }

    // ---------------------------------------------------------------- interne

    private Page<Lot> rechercher(String donneur, Pageable pagination, UtilisateurAuthentifie moi) {
        Pageable page = PageRequest.of(pagination.getPageNumber(), pagination.getPageSize(), TRI);
        if (donneur == null || donneur.isBlank()) {
            return service.rechercher(page);
        }
        if (MOI.equals(donneur)) {
            if (moi == null) {
                throw new AuthenticationCredentialsNotFoundException("« donneur=moi » exige une authentification");
            }
            return service.rechercherMesLots(moi.getId(), page);
        }
        return service.rechercherDuDonneur(donneur, page);
    }

    private ResponseEntity<RepresentationModel<?>> representationEcrite(Lot lot, UtilisateurAuthentifie moi,
                                                                        HttpServletRequest requete) {
        return Conditionnel.validateurs(ResponseEntity.ok(),
                        etag(lot, TypesMedias.choisir(requete, PRODUITS_HAL), moi.getId()), derniereModification(lot))
                .body(assembleur.detail(lot, moi.getId()));
    }

    /** Statuts proposés au donneur (le retrait a son propre bouton, comme pour une annonce). */
    static List<StatutLot> transitionsProposees(StatutLot courant) {
        return Arrays.stream(StatutLot.values())
                .filter(courant::peutPasserA)
                .filter(cible -> cible != StatutLot.RETIRE)
                .toList();
    }

    private String vueFormulaire(Model modele, UtilisateurAuthentifie moi, Long id, String etag) {
        modele.addAttribute("id", id).addAttribute("etag", etag)
                .addAttribute("mode", id == null ? "creation" : "edition")
                .addAttribute("rattachables", id == null
                        ? service.annoncesRattachables(moi.getId()).stream().map(a -> AnnonceDto.de(a, null)).toList()
                        : List.of());
        return "lot/formulaire";
    }

    private ModelAndView formulaireInvalide(Model modele, UtilisateurAuthentifie moi, Long id, String etag) {
        ModelAndView vue = new ModelAndView(vueFormulaire(modele, moi, id, etag), modele.asMap());
        vue.setStatus(HttpStatus.BAD_REQUEST);
        return vue;
    }
}
