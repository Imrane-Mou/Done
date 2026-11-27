package fr.isima.web.dons.web.moi;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.domaine.Notification;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.ServiceNotification;
import fr.isima.web.dons.service.VersionAttendue;
import fr.isima.web.dons.web.annonce.ControleurAnnonce;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.PageDto;
import fr.isima.web.dons.web.support.Pagination;
import fr.isima.web.dons.web.support.Redirections;
import fr.isima.web.dons.web.support.TypesMedias;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.PagedModel;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.ModelAndView;

import java.util.ArrayList;
import java.util.List;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/** Notifications de l'appelant ({@code /moi/notifications}, filtrables par {@code ?lue=false}). */
@Controller
@RequestMapping("/moi/notifications")
public class ControleurNotification {

    static final String TYPE = "notification";
    static final String MERGE_PATCH = "application/merge-patch+json";
    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};
    private static final Sort TRI = Sort.by(Sort.Order.desc("dateCreation"), Sort.Order.desc("id"));

    /** Corps de {@code PATCH /moi/notifications/{id}} : {@code {"lue": true}}. */
    public record ModificationNotification(Boolean lue) {
    }

    private final ServiceNotification service;

    public ControleurNotification(ServiceNotification service) {
        this.service = service;
    }

    @GetMapping(produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<PagedModel<?>> listeHal(@RequestParam(required = false) Boolean lue,
                                                  @PageableDefault(size = 20) Pageable pagination,
                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                  ServletWebRequest requete) {
        Page<Notification> page = lister(lue, pagination, moi);
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        if (Conditionnel.nonModifie(requete,
                Conditionnel.etagCollection(page, media, Conditionnel.requeteNormalisee(requete.getRequest())),
                Conditionnel.derniereModification(page, Notification::getDateCreation), ConfigurationCache.PRIVE)) {
            return null;
        }
        PagedModel<?> modele = Pagination.modele(page, page.map(ControleurNotification::modele).getContent(),
                NotificationDto.class);
        modele.mapLink(IanaLinkRelations.SELF,
                lien -> lien.andAffordance(afford(methodOn(ControleurNotification.class).vider(null, null))));
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE).body(modele);
    }

    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public String listeHtml(@RequestParam(required = false) Boolean lue,
                            @PageableDefault(size = 20) Pageable pagination,
                            @AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                            ServletWebRequest requete) {
        Page<Notification> page = lister(lue, pagination, moi);
        if (Conditionnel.nonModifie(requete,
                Conditionnel.etagCollection(page, MediaType.TEXT_HTML, Conditionnel.requeteNormalisee(requete.getRequest())),
                Conditionnel.derniereModification(page, Notification::getDateCreation), ConfigurationCache.PRIVE)) {
            return null;
        }
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("notifications", page.map(NotificationDto::de).getContent())
                .addAttribute("etags", page.map(n -> etag(n, MediaType.TEXT_HTML)).getContent())
                .addAttribute("page", PageDto.de(page))
                .addAttribute("nonLuesSeulement", Boolean.FALSE.equals(lue));
        return "moi/notifications";
    }

    @GetMapping(value = "/{id}", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<NotificationDto>> detailHal(@PathVariable Long id,
                                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                                  ServletWebRequest requete) {
        Notification notification = service.consulter(id, moi.getId());
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        if (Conditionnel.nonModifie(requete, etag(notification, media), notification.getDateCreation(),
                ConfigurationCache.PRIVE)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE).body(modele(notification));
    }

    /** Marquer lue : {@code {"lue": true}} (conditionnel, comme toute écriture sur une ressource). */
    @PatchMapping(value = "/{id}", consumes = {MERGE_PATCH, MediaType.APPLICATION_JSON_VALUE},
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<NotificationDto>> modifier(@PathVariable Long id,
                                                                 @RequestBody ModificationNotification modification,
                                                                 @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                                 HttpServletRequest requete) {
        Notification notification = marquerLue(id, modification.lue(), moi, requete);
        return Conditionnel.validateurs(ResponseEntity.ok(),
                        etag(notification, TypesMedias.choisir(requete, PRODUITS_HAL)), notification.getDateCreation())
                .body(modele(notification));
    }

    @PatchMapping(value = "/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView modifierDepuisFormulaire(@PathVariable Long id,
                                                 @RequestParam(defaultValue = "true") boolean lue,
                                                 @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                 HttpServletRequest requete) {
        marquerLue(id, lue, moi, requete);
        return Redirections.voirAutre("/moi/notifications");
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable Long id, @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                          HttpServletRequest requete) {
        service.supprimer(id, moi.getId(), Conditionnel.versionAttendue(requete, TYPE, id));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping(value = "/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView supprimerDepuisFormulaire(@PathVariable Long id,
                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                  HttpServletRequest requete) {
        service.supprimer(id, moi.getId(), Conditionnel.versionAttendue(requete, TYPE, id));
        return Redirections.voirAutre("/moi/notifications");
    }

    /** Vide la liste ({@code DELETE} sur la collection). */
    @DeleteMapping
    public ResponseEntity<Void> vider(@AuthenticationPrincipal UtilisateurAuthentifie moi, HttpServletRequest requete) {
        service.vider(moi.getId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping(consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView viderDepuisFormulaire(@AuthenticationPrincipal UtilisateurAuthentifie moi) {
        service.vider(moi.getId());
        return Redirections.voirAutre("/moi/notifications?message=notifications-videes");
    }

    // ---------------------------------------------------------------- interne

    private Page<Notification> lister(Boolean lue, Pageable pagination, UtilisateurAuthentifie moi) {
        return service.lister(moi.getId(), lue, PageRequest.of(pagination.getPageNumber(), pagination.getPageSize(), TRI));
    }

    private Notification marquerLue(Long id, Boolean lue, UtilisateurAuthentifie moi, HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendue(requete, TYPE, id);
        if (!Boolean.TRUE.equals(lue)) {
            // Une notification ne redevient pas « non lue » : opération sans effet.
            return service.consulter(id, moi.getId());
        }
        return service.marquerLue(id, moi.getId(), attendue);
    }

    static String etag(Notification notification, MediaType media) {
        return Conditionnel.etagRessource(TYPE, notification.getId(), notification.getVersion(), media);
    }

    static EntityModel<NotificationDto> modele(Notification notification) {
        Long id = notification.getId();
        Link self = linkTo(methodOn(ControleurNotification.class).detailHal(id, null, null)).withSelfRel();
        self = notification.isLue() ? self
                : self.andAffordance(afford(methodOn(ControleurNotification.class).modifier(id, null, null, null)));
        self = self.andAffordance(afford(methodOn(ControleurNotification.class).supprimer(id, null, null)));
        List<Link> liens = new ArrayList<>(List.of(self,
                linkTo(ControleurNotification.class).withRel(IanaLinkRelations.COLLECTION)));
        if (notification.getAnnonce() != null) {
            liens.add(linkTo(methodOn(ControleurAnnonce.class).detailHal(notification.getAnnonce().getId(), null, null))
                    .withRel("annonce"));
        }
        if (notification.getRecherche() != null) {
            liens.add(linkTo(methodOn(ControleurRechercheSauvegardee.class)
                    .detailHal(notification.getRecherche().getId(), null, null)).withRel("recherche"));
        }
        return EntityModel.of(NotificationDto.de(notification), liens);
    }
}
