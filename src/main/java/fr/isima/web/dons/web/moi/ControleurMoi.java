package fr.isima.web.dons.web.moi;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.ServiceNotification;
import fr.isima.web.dons.service.ServiceUtilisateur;
import fr.isima.web.dons.service.VersionAttendue;
import fr.isima.web.dons.web.annonce.ControleurAnnonce;
import fr.isima.web.dons.web.lot.ControleurLot;
import fr.isima.web.dons.web.messagerie.ControleurConversation;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.Redirections;
import fr.isima.web.dons.web.support.TypesMedias;
import fr.isima.web.dons.web.utilisateur.ControleurUtilisateur;
import fr.isima.web.dons.web.utilisateur.UtilisateurDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.http.HttpHeaders;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.ModelAndView;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * {@code /moi} : <b>alias</b> de la ressource de l'utilisateur courant (lien
 * {@code canonical} vers {@code /utilisateurs/{pseudo}}). Un client n'a pas besoin
 * de connaître son propre pseudo pour construire des URL ; tous les liens de
 * l'espace personnel partent d'ici.
 */
@Controller
@RequestMapping("/moi")
public class ControleurMoi {

    static final String MERGE_PATCH = "application/merge-patch+json";
    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};

    private final ServiceUtilisateur service;
    private final ServiceNotification serviceNotification;

    public ControleurMoi(ServiceUtilisateur service, ServiceNotification serviceNotification) {
        this.service = service;
        this.serviceNotification = serviceNotification;
    }

    @GetMapping(produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<UtilisateurDto>> moiHal(@AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                              ServletWebRequest requete) {
        Utilisateur utilisateur = service.parId(moi.getId());
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        if (Conditionnel.nonModifie(requete, etag(utilisateur, Conditionnel.variante(media)),
                utilisateur.getDateModification(), ConfigurationCache.PRIVE)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE).body(modele(utilisateur));
    }

    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public String tableauDeBordHtml(@AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                                    ServletWebRequest requete) {
        Utilisateur utilisateur = service.parId(moi.getId());
        long nonLues = serviceNotification.compterNonLues(moi.getId());
        String etag = etag(utilisateur, "html");
        // Le compteur de notifications fait partie de la page : il entre dans le validateur.
        if (Conditionnel.nonModifie(requete, etag.replace("-html", "-html-n" + nonLues),
                utilisateur.getDateModification(), ConfigurationCache.PRIVE)) {
            return null;
        }
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("profil", ModificationProfil.depuis(utilisateur)).addAttribute("nonLues", nonLues);
        return vue(modele, utilisateur, etag);
    }

    /** Profil, zone par défaut, interrupteur global des notifications. */
    @PatchMapping(consumes = {MERGE_PATCH, MediaType.APPLICATION_JSON_VALUE},
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<UtilisateurDto>> modifier(@Valid @RequestBody ModificationProfil modification,
                                                                @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                                HttpServletRequest requete) {
        Utilisateur utilisateur = appliquer(modification, moi, requete);
        String variante = Conditionnel.variante(TypesMedias.choisir(requete, PRODUITS_HAL));
        return Conditionnel.validateurs(ResponseEntity.ok(), etag(utilisateur, variante), utilisateur.getDateModification())
                .body(modele(utilisateur));
    }

    @PatchMapping(consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView modifierDepuisFormulaire(@Valid @ModelAttribute("profil") ModificationProfil modification,
                                                 BindingResult erreurs,
                                                 @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                 HttpServletRequest requete, Model modele) {
        if (erreurs.hasErrors()) {
            Utilisateur utilisateur = service.parId(moi.getId());
            modele.addAttribute("nonLues", serviceNotification.compterNonLues(moi.getId()));
            ModelAndView vue = new ModelAndView(vue(modele, utilisateur, requete.getHeader(HttpHeaders.IF_MATCH)),
                    modele.asMap());
            vue.setStatus(HttpStatus.BAD_REQUEST);
            return vue;
        }
        appliquer(modification, moi, requete);
        return Redirections.voirAutre("/moi?message=profil-modifie");
    }

    // ---------------------------------------------------------------- interne

    private Utilisateur appliquer(ModificationProfil modification, UtilisateurAuthentifie moi,
                                  HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, "utilisateur", moi.getId());
        return service.modifierProfil(moi.getId(), attendue, modification.getNomAffichage(),
                modification.getNotificationsActivees(), modification.getCodePostal(), modification.getVille());
    }

    private static String vue(Model modele, Utilisateur utilisateur, String etag) {
        modele.addAttribute("utilisateur", UtilisateurDto.completDe(utilisateur)).addAttribute("etag", etag);
        return "moi/tableau-de-bord";
    }

    static String etag(Utilisateur utilisateur, String variante) {
        return Conditionnel.etagRessource("utilisateur", utilisateur.getId(), utilisateur.getVersion(), "moi-" + variante);
    }

    /** Profil complet et liens de l'espace personnel. */
    static EntityModel<UtilisateurDto> modele(Utilisateur utilisateur) {
        Link self = linkTo(methodOn(ControleurMoi.class).moiHal(null, null)).withSelfRel()
                .andAffordance(afford(methodOn(ControleurMoi.class).modifier(null, null, null)));
        return EntityModel.of(UtilisateurDto.completDe(utilisateur), self,
                linkTo(methodOn(ControleurUtilisateur.class).detailHal(utilisateur.getPseudo(), null))
                        .withRel(IanaLinkRelations.CANONICAL),
                Link.of(linkTo(ControleurAnnonce.class).toUriComponentsBuilder().queryParam("donneur", "moi")
                        .build().toUriString(), "mes-annonces"),
                Link.of(linkTo(ControleurLot.class).toUriComponentsBuilder().queryParam("donneur", "moi")
                        .build().toUriString(), "mes-lots"),
                linkTo(ControleurFavori.class).withRel("mes-favoris"),
                linkTo(ControleurRechercheSauvegardee.class).withRel("mes-recherches"),
                linkTo(ControleurNotification.class).withRel("mes-notifications"),
                linkTo(ControleurConversation.class).withRel("mes-conversations"));
    }
}
