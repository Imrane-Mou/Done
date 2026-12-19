package fr.isima.web.dons.web.avis;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.depot.BilanAvis;
import fr.isima.web.dons.domaine.Avis;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.securite.Appelant;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.ServiceAvis;
import fr.isima.web.dons.service.ServiceUtilisateur;
import fr.isima.web.dons.web.annonce.ControleurAnnonce;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.PageDto;
import fr.isima.web.dons.web.support.Pagination;
import fr.isima.web.dons.web.support.Redirections;
import fr.isima.web.dons.web.support.TypesMedias;
import fr.isima.web.dons.web.utilisateur.ControleurUtilisateur;
import fr.isima.web.dons.web.utilisateur.UtilisateurDto;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.PagedModel;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * Avis sur les dons : chaque partie d'un don effectué évalue l'autre une fois
 * ({@code POST /annonces/{id}/avis}) ; les avis sont publics ({@code GET /avis/{id}},
 * avis d'un don, avis reçus par un membre et leur bilan sur son profil).
 */
@Controller
public class ControleurAvis {

    static final String TYPE = "avis";
    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};
    /** Avis reçus : les plus récents d'abord. */
    private static final Sort TRI = Sort.by(Sort.Order.desc("dateCreation"), Sort.Order.desc("id"));

    private final ServiceAvis service;
    private final ServiceUtilisateur serviceUtilisateur;

    public ControleurAvis(ServiceAvis service, ServiceUtilisateur serviceUtilisateur) {
        this.service = service;
        this.serviceUtilisateur = serviceUtilisateur;
    }

    // ------------------------------------------------------------- création

    @PostMapping(value = "/annonces/{id}/avis", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<AvisDto>> evaluer(@PathVariable Long id, @Valid @RequestBody DemandeAvis demande,
                                                        @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        Avis avis = service.evaluer(id, moi.getId(), demande.getNote(), demande.getCommentaire());
        EntityModel<AvisDto> modele = modele(avis);
        return Conditionnel.validateurs(ResponseEntity.created(modele.getRequiredLink(IanaLinkRelations.SELF).toUri()),
                etag(avis, Conditionnel.variante(PRODUITS_HAL[0])), avis.getDateCreation()).body(modele);
    }

    /** Formulaire de la page de l'annonce : {@code 303} vers l'annonce. */
    @PostMapping(value = "/annonces/{id}/avis", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView evaluerDepuisFormulaire(@PathVariable Long id, @Valid @ModelAttribute DemandeAvis demande,
                                                BindingResult erreurs,
                                                @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        if (erreurs.hasErrors()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Avis invalide : choisissez une note de 1 à 5");
        }
        service.evaluer(id, moi.getId(), demande.getNote(), demande.getCommentaire());
        return Redirections.voirAutre("/annonces/{id}?message=avis-publie", id);
    }

    // ---------------------------------------------------------------- lecture

    /** Avis d'un don (deux au plus). */
    @GetMapping(value = "/annonces/{id}/avis",
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<CollectionModel<?>> avisDuDon(@PathVariable Long id,
                                                        @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                        ServletWebRequest requete) {
        List<Avis> avis = service.duDon(id, Appelant.id(moi));
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        String etag = Conditionnel.etagFaible("avis-du-don|" + id + "|"
                + avis.stream().map(a -> a.getId() + ":" + a.getVersion()).collect(Collectors.joining(","))
                + "|" + Conditionnel.variante(TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL)));
        if (Conditionnel.nonModifie(requete, etag, null, cache)) {
            return null;
        }
        List<Link> liens = List.of(linkTo(methodOn(ControleurAvis.class).avisDuDon(id, null, null)).withSelfRel(),
                linkTo(methodOn(ControleurAnnonce.class).detailHal(id, null, null)).withRel("annonce"));
        return ResponseEntity.ok().cacheControl(cache)
                .body(Pagination.collection(avis.stream().map(ControleurAvis::modele).toList(), AvisDto.class, liens));
    }

    @GetMapping(value = "/avis/{id}", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<AvisDto>> detailHal(@PathVariable Long id,
                                                          @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                          ServletWebRequest requete) {
        Avis avis = service.consulter(id);
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        String etag = etag(avis, Conditionnel.variante(TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL)));
        if (Conditionnel.nonModifie(requete, etag, avis.getDateCreation(), cache)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(cache).body(modele(avis));
    }

    /** Avis reçus par un membre, les plus récents d'abord. */
    @GetMapping(value = "/utilisateurs/{pseudo}/avis",
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<PagedModel<?>> recusHal(@PathVariable String pseudo,
                                                  @PageableDefault(size = 20) Pageable pagination,
                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                  ServletWebRequest requete) {
        Page<Avis> page = recus(serviceUtilisateur.parPseudo(pseudo), pagination);
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        String etag = Conditionnel.etagCollection(page,
                Conditionnel.variante(TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL)),
                Conditionnel.requeteNormalisee(requete.getRequest()));
        if (Conditionnel.nonModifie(requete, etag, null, cache)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(cache)
                .body(Pagination.modele(page, page.map(ControleurAvis::modele).getContent(), AvisDto.class));
    }

    @GetMapping(value = "/utilisateurs/{pseudo}/avis", produces = MediaType.TEXT_HTML_VALUE)
    public String recusHtml(@PathVariable String pseudo, @PageableDefault(size = 20) Pageable pagination,
                            @AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                            ServletWebRequest requete) {
        Utilisateur membre = serviceUtilisateur.parPseudo(pseudo);
        Page<Avis> page = recus(membre, pagination);
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        // La page affiche le nom du membre, la navigation de l'appelant et le titre des annonces
        // encore publiques : tous entrent dans l'empreinte.
        String annonces = page.stream().map(Avis::getAnnonce).filter(Objects::nonNull)
                .map(a -> a.getId() + ":" + a.getVersion()).collect(Collectors.joining(","));
        String etag = Conditionnel.etagCollection(page, "html", "membre=" + membre.getId() + ":" + membre.getVersion()
                + "|" + Conditionnel.requeteNormalisee(requete.getRequest()) + "|annonces=" + annonces
                + "|appelant=" + Appelant.id(moi));
        if (Conditionnel.nonModifie(requete, etag, null, cache)) {
            return null;
        }
        Conditionnel.cache(requete, cache);
        BilanAvis bilan = service.bilan(membre.getId());
        modele.addAttribute("utilisateur", UtilisateurDto.publicDe(membre, bilan))
                .addAttribute("avis", page.map(AvisDto::de).getContent())
                .addAttribute("page", PageDto.de(page));
        return "utilisateur/avis";
    }

    // ---------------------------------------------------------------- interne

    private Page<Avis> recus(Utilisateur membre, Pageable pagination) {
        return service.recus(membre, PageRequest.of(pagination.getPageNumber(), pagination.getPageSize(), TRI));
    }

    /** Lien vers les avis reçus par un membre (sans gabarit de pagination). */
    public static Link lienAvisRecus(String pseudo) {
        return linkTo(ControleurAvis.class).slash("utilisateurs").slash(pseudo).slash("avis").withRel("avis");
    }

    private static EntityModel<AvisDto> modele(Avis avis) {
        return EntityModel.of(AvisDto.de(avis),
                linkTo(methodOn(ControleurAvis.class).detailHal(avis.getId(), null, null)).withSelfRel(),
                linkTo(methodOn(ControleurUtilisateur.class).detailHal(avis.getAuteur().getPseudo(), null))
                        .withRel("auteur"),
                linkTo(methodOn(ControleurUtilisateur.class).detailHal(avis.getDestinataire().getPseudo(), null))
                        .withRel("destinataire"),
                linkTo(methodOn(ControleurAnnonce.class).detailHal(avis.getAnnonce().getId(), null, null))
                        .withRel("annonce"));
    }

    /** Un avis est définitif : son ETag ne change qu'avec le déploiement. */
    static String etag(Avis avis, String variante) {
        return Conditionnel.etagRessource(TYPE, avis.getId(), avis.getVersion(), variante);
    }
}
