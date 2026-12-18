package fr.isima.web.dons.web.moi;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Favori;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.ServiceFavori;
import fr.isima.web.dons.web.annonce.ControleurAnnonce;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.PageDto;
import fr.isima.web.dons.web.support.Pagination;
import fr.isima.web.dons.web.support.TypesMedias;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.time.Instant;
import java.util.stream.Collectors;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * Favoris de l'appelant : {@code /moi/favoris/{annonceId}}. {@code PUT} et
 * {@code DELETE} sont idempotents ({@code 204}, ou {@code 303} depuis un formulaire).
 * Jamais en cache partagé ({@code private}).
 */
@Controller
@RequestMapping("/moi/favoris")
public class ControleurFavori {

    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};
    private static final Sort TRI = Sort.by(Sort.Order.desc("dateAjout"));

    private final ServiceFavori service;

    public ControleurFavori(ServiceFavori service) {
        this.service = service;
    }

    @GetMapping(produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<PagedModel<?>> listeHal(@PageableDefault(size = 20) Pageable pagination,
                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                  ServletWebRequest requete) {
        Page<Favori> page = lister(pagination, moi);
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        if (Conditionnel.nonModifie(requete, etag(page, Conditionnel.variante(media), requete.getRequest()),
                null, ConfigurationCache.PRIVE)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE)
                .body(Pagination.modele(page, page.map(ControleurFavori::modele).getContent(), FavoriDto.class));
    }

    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public String listeHtml(@PageableDefault(size = 20) Pageable pagination,
                            @AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                            ServletWebRequest requete) {
        Page<Favori> page = lister(pagination, moi);
        if (Conditionnel.nonModifie(requete, etag(page, "html", requete.getRequest()), null, ConfigurationCache.PRIVE)) {
            return null;
        }
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("favoris", page.map(FavoriDto::de).getContent()).addAttribute("page", PageDto.de(page));
        return "moi/favoris";
    }

    /** {@code 200} si l'annonce est en favori, {@code 404} sinon. */
    @GetMapping(value = "/{annonceId}", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<FavoriDto>> detailHal(@PathVariable Long annonceId,
                                                            @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                            ServletWebRequest requete) {
        Favori favori = service.consulter(moi.getId(), annonceId);
        // Le favori intègre l'annonce : ses validateurs suivent aussi les modifications de celle-ci.
        Annonce annonce = favori.getAnnonce();
        String etag = Conditionnel.etagRessource("favori", annonceId, annonce.getVersion(),
                "d" + favori.getDateAjout().toEpochMilli() + "-"
                        + Conditionnel.variante(TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL)));
        Instant derniereModification = favori.getDateAjout().isAfter(annonce.getDateModification())
                ? favori.getDateAjout() : annonce.getDateModification();
        if (Conditionnel.nonModifie(requete, etag, derniereModification, ConfigurationCache.PRIVE)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE).body(modele(favori));
    }

    /** Ajout idempotent. */
    @PutMapping("/{annonceId}")
    public ResponseEntity<Void> ajouter(@PathVariable Long annonceId, @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                        HttpServletRequest requete) {
        service.ajouter(moi.getId(), annonceId);
        return reponse(requete, annonceId, "favori-ajoute");
    }

    /** Retrait idempotent. */
    @DeleteMapping("/{annonceId}")
    public ResponseEntity<Void> retirer(@PathVariable Long annonceId, @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                        HttpServletRequest requete) {
        service.retirer(moi.getId(), annonceId);
        return reponse(requete, annonceId, "favori-retire");
    }

    // ---------------------------------------------------------------- interne

    private Page<Favori> lister(Pageable pagination, UtilisateurAuthentifie moi) {
        return service.lister(moi.getId(), PageRequest.of(pagination.getPageNumber(), pagination.getPageSize(), TRI));
    }

    private static EntityModel<FavoriDto> modele(Favori favori) {
        Long annonceId = favori.getId().getAnnonceId();
        return EntityModel.of(FavoriDto.de(favori),
                linkTo(methodOn(ControleurFavori.class).detailHal(annonceId, null, null)).withSelfRel()
                        .andAffordance(afford(methodOn(ControleurFavori.class).retirer(annonceId, null, null))),
                linkTo(methodOn(ControleurAnnonce.class).detailHal(annonceId, null, null)).withRel("annonce"));
    }

    /** Empreinte de la page : favoris (date d'ajout) et versions des annonces. */
    private static String etag(Page<Favori> page, String variante, HttpServletRequest requete) {
        String empreinte = page.stream()
                .map(f -> f.getId().getAnnonceId() + ":" + f.getAnnonce().getVersion() + ":" + f.getDateAjout().toEpochMilli())
                .collect(Collectors.joining(",")) + "|" + page.getTotalElements() + "|" + variante
                + "|" + Conditionnel.requeteNormalisee(requete);
        return Conditionnel.etagFaible(empreinte);
    }

    /** {@code 204} pour l'API ; {@code 303} vers l'annonce (ou la liste des favoris) depuis un formulaire. */
    private static ResponseEntity<Void> reponse(HttpServletRequest requete, Long annonceId, String message) {
        if (!TypesMedias.estSoumissionFormulaire(requete)) {
            return ResponseEntity.noContent().build();
        }
        String chemin = "favoris".equals(requete.getParameter("retour")) ? "/moi/favoris" : "/annonces/" + annonceId;
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
                .location(ServletUriComponentsBuilder.fromCurrentContextPath().path(chemin)
                        .queryParam("message", message).build().toUri())
                .build();
    }
}
