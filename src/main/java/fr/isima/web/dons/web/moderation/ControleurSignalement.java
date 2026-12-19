package fr.isima.web.dons.web.moderation;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.domaine.Signalement;
import fr.isima.web.dons.domaine.StatutSignalement;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.ServiceSignalement;
import fr.isima.web.dons.service.VersionAttendue;
import fr.isima.web.dons.web.annonce.ControleurAnnonce;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.PageDto;
import fr.isima.web.dons.web.support.Pagination;
import fr.isima.web.dons.web.support.Redirections;
import fr.isima.web.dons.web.support.TypesMedias;
import fr.isima.web.dons.web.utilisateur.ControleurUtilisateur;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

import java.util.Objects;
import java.util.stream.Collectors;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * Signalements : tout membre connecté signale une annonce ({@code POST /annonces/{id}/signalements})
 * ou un membre ({@code POST /utilisateurs/{pseudo}/signalements}) ; les administrateurs
 * consultent la file ({@code GET /signalements}) et décident ({@code PATCH /signalements/{id}},
 * conditionnel). Un signalement n'est visible que de son auteur et des administrateurs.
 */
@Controller
public class ControleurSignalement {

    static final String TYPE = "signalement";
    static final String MERGE_PATCH = "application/merge-patch+json";
    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};
    /** File de modération : les plus anciens d'abord. */
    private static final Sort TRI = Sort.by(Sort.Order.asc("dateCreation"), Sort.Order.asc("id"));

    private final ServiceSignalement service;

    public ControleurSignalement(ServiceSignalement service) {
        this.service = service;
    }

    // ------------------------------------------------------------- création

    @PostMapping(value = "/annonces/{id}/signalements", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<SignalementDto>> signalerAnnonce(
            @PathVariable Long id, @Valid @RequestBody DemandeSignalement demande,
            @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        return cree(service.signalerAnnonce(moi.getId(), id, demande.getMotif(), demande.getDescription()), moi);
    }

    @PostMapping(value = "/annonces/{id}/signalements", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView signalerAnnonceDepuisFormulaire(@PathVariable Long id,
                                                        @Valid @ModelAttribute DemandeSignalement demande,
                                                        BindingResult erreurs,
                                                        @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        verifier(erreurs);
        service.signalerAnnonce(moi.getId(), id, demande.getMotif(), demande.getDescription());
        return Redirections.voirAutre("/annonces/{id}?message=signalement-envoye", id);
    }

    @PostMapping(value = "/utilisateurs/{pseudo}/signalements", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<SignalementDto>> signalerUtilisateur(
            @PathVariable String pseudo, @Valid @RequestBody DemandeSignalement demande,
            @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        return cree(service.signalerUtilisateur(moi.getId(), pseudo, demande.getMotif(), demande.getDescription()), moi);
    }

    @PostMapping(value = "/utilisateurs/{pseudo}/signalements", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView signalerUtilisateurDepuisFormulaire(@PathVariable String pseudo,
                                                            @Valid @ModelAttribute DemandeSignalement demande,
                                                            BindingResult erreurs,
                                                            @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        verifier(erreurs);
        service.signalerUtilisateur(moi.getId(), pseudo, demande.getMotif(), demande.getDescription());
        return Redirections.voirAutre("/utilisateurs/{pseudo}?message=signalement-envoye", pseudo);
    }

    // ------------------------------------------------------------ modération

    /** File de modération (administrateurs), filtrable par statut. */
    @GetMapping(value = "/signalements", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<PagedModel<?>> listeHal(@RequestParam(required = false) StatutSignalement statut,
                                                  @PageableDefault(size = 20) Pageable pagination,
                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                  ServletWebRequest requete) {
        Page<Signalement> page = lister(statut, pagination, moi);
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        if (Conditionnel.nonModifie(requete, etagCollection(page, Conditionnel.variante(media), requete.getRequest()),
                null, ConfigurationCache.PRIVE)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE).body(
                Pagination.modele(page, page.map(s -> modele(s, true)).getContent(), SignalementDto.class));
    }

    @GetMapping(value = "/signalements", produces = MediaType.TEXT_HTML_VALUE)
    public String listeHtml(@RequestParam(required = false) StatutSignalement statut,
                            @PageableDefault(size = 20) Pageable pagination,
                            @AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                            ServletWebRequest requete) {
        Page<Signalement> page = lister(statut, pagination, moi);
        if (Conditionnel.nonModifie(requete, etagCollection(page, "html", requete.getRequest()), null,
                ConfigurationCache.PRIVE)) {
            return null;
        }
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("signalements", page.map(s -> SignalementDto.de(s, true)).getContent())
                // ETag de chaque signalement affiché : renvoyé par ses boutons de décision (_etag → If-Match)
                .addAttribute("etags", page.map(s -> etag(s, "html", true)).getContent())
                .addAttribute("statut", statut)
                .addAttribute("page", PageDto.de(page));
        return "moderation/signalements";
    }

    /** Auteur ou administrateur ; {@code 404} pour tout autre membre. */
    @GetMapping(value = "/signalements/{id}",
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<SignalementDto>> detailHal(@PathVariable Long id,
                                                                 @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                                 ServletWebRequest requete) {
        Signalement signalement = service.consulter(id, moi.getId());
        boolean administrateur = moi.estAdministrateur();
        String etag = etag(signalement, Conditionnel.variante(TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL)),
                administrateur);
        if (Conditionnel.nonModifie(requete, etag, null, ConfigurationCache.PRIVE)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE).body(modele(signalement, administrateur));
    }

    /** Décision (administrateurs, {@code If-Match} obligatoire). */
    @PatchMapping(value = "/signalements/{id}", consumes = {MERGE_PATCH, MediaType.APPLICATION_JSON_VALUE},
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<SignalementDto>> traiter(@PathVariable Long id,
                                                               @Valid @RequestBody DecisionSignalement decision,
                                                               @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                               HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        Signalement signalement = service.traiter(id, moi.getId(), attendue, decision.getStatut());
        String variante = Conditionnel.variante(TypesMedias.choisir(requete, PRODUITS_HAL));
        return Conditionnel.validateurs(ResponseEntity.ok(), etag(signalement, variante, true), null)
                .body(modele(signalement, true));
    }

    /** {@code _method=PATCH} depuis la page de modération, puis retour à la file. */
    @PatchMapping(value = "/signalements/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView traiterDepuisFormulaire(@PathVariable Long id,
                                                @Valid @ModelAttribute DecisionSignalement decision,
                                                BindingResult erreurs,
                                                @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        verifier(erreurs);
        service.traiter(id, moi.getId(), attendue, decision.getStatut());
        return Redirections.voirAutre("/signalements?statut=EN_ATTENTE&message=signalement-traite");
    }

    // ---------------------------------------------------------------- interne

    private Page<Signalement> lister(StatutSignalement statut, Pageable pagination, UtilisateurAuthentifie moi) {
        return service.lister(moi.getId(), statut,
                PageRequest.of(pagination.getPageNumber(), pagination.getPageSize(), TRI));
    }

    private ResponseEntity<EntityModel<SignalementDto>> cree(Signalement signalement, UtilisateurAuthentifie moi) {
        boolean administrateur = moi.estAdministrateur();
        EntityModel<SignalementDto> modele = modele(signalement, administrateur);
        return Conditionnel.validateurs(ResponseEntity.created(modele.getRequiredLink(IanaLinkRelations.SELF).toUri()),
                etag(signalement, Conditionnel.variante(PRODUITS_HAL[0]), administrateur), null).body(modele);
    }

    private static void verifier(BindingResult erreurs) {
        if (erreurs.hasErrors()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Signalement invalide : choisissez un motif");
        }
    }

    private static EntityModel<SignalementDto> modele(Signalement signalement, boolean administrateur) {
        Long id = signalement.getId();
        Link self = linkTo(methodOn(ControleurSignalement.class).detailHal(id, null, null)).withSelfRel();
        if (administrateur && signalement.getStatut() == StatutSignalement.EN_ATTENTE) {
            self = self.andAffordance(afford(methodOn(ControleurSignalement.class).traiter(id, null, null, null)));
        }
        EntityModel<SignalementDto> modele = EntityModel.of(SignalementDto.de(signalement, administrateur), self,
                linkTo(methodOn(ControleurUtilisateur.class).detailHal(signalement.getAuteur().getPseudo(), null))
                        .withRel("auteur"));
        modele.add(signalement.concerneUneAnnonce()
                ? linkTo(methodOn(ControleurAnnonce.class).detailHal(signalement.getAnnonce().getId(), null, null))
                        .withRel("annonce")
                : linkTo(methodOn(ControleurUtilisateur.class)
                        .detailHal(signalement.getUtilisateurSignale().getPseudo(), null)).withRel("utilisateur"));
        if (administrateur) {
            modele.add(linkTo(ControleurSignalement.class).slash("signalements").withRel(IanaLinkRelations.COLLECTION));
        }
        return modele;
    }

    /** La représentation d'un administrateur (affordance, administrateur traitant) diffère de celle de l'auteur. */
    static String etag(Signalement signalement, String variante, boolean administrateur) {
        return Conditionnel.etagRessource(TYPE, signalement.getId(), signalement.getVersion(),
                variante + (administrateur ? "-a" : "-u"));
    }

    /** La page HTML affiche le titre des annonces signalées : leurs versions entrent dans l'empreinte. */
    private static String etagCollection(Page<Signalement> page, String variante, HttpServletRequest requete) {
        String annonces = page.stream().map(Signalement::getAnnonce).filter(Objects::nonNull)
                .map(a -> a.getId() + ":" + a.getVersion()).collect(Collectors.joining(","));
        return Conditionnel.etagCollection(page, variante,
                Conditionnel.requeteNormalisee(requete) + "|annonces=" + annonces);
    }
}
