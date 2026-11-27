package fr.isima.web.dons.web.annonce;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.securite.Appelant;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.ServiceAnnonce;
import fr.isima.web.dons.web.support.Pagination;
import fr.isima.web.dons.web.support.TypesMedias;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.PagedModel;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * Ressource annonce. <b>Un seul contrôleur par ressource</b> : les représentations
 * HAL / HAL-FORMS / JSON (ici) et HTML partagent les mêmes URL et le même service,
 * seule la sérialisation diffère (négociation de contenu sur {@code Accept}).
 */
@Controller
@RequestMapping("/annonces")
public class ControleurAnnonce {

    /** Valeur de {@code donneur} désignant l'appelant : ses annonces, brouillons compris. */
    static final String MOI = "moi";
    static final String MERGE_PATCH = "application/merge-patch+json";

    private final ServiceAnnonce service;
    private final AssembleurAnnonce assembleur;

    public ControleurAnnonce(ServiceAnnonce service, AssembleurAnnonce assembleur) {
        this.service = service;
        this.assembleur = assembleur;
    }

    // ------------------------------------------------------------ collection

    @GetMapping(produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<PagedModel<?>> rechercherHal(
            @Valid CritereRecherche criteres,
            @RequestParam(required = false) String donneur,
            @RequestParam(defaultValue = "recent") String tri,
            @PageableDefault(size = 20) Pageable pagination,
            @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        Page<Annonce> page = rechercher(criteres, donneur, tri, pagination, moi);
        Long appelant = Appelant.id(moi);
        List<EntityModel<AnnonceDto>> contenu = page.getContent().stream()
                .map(annonce -> assembleur.toModel(annonce, appelant, null)).toList();
        PagedModel<?> modele = Pagination.modele(page, contenu, AnnonceDto.class);
        if (moi != null) {
            modele.mapLink(IanaLinkRelations.SELF,
                    lien -> lien.andAffordance(afford(methodOn(ControleurAnnonce.class).creer(null, null))));
        }
        return ResponseEntity.ok(modele);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<AnnonceDto>> creer(@Valid @RequestBody FormulaireAnnonce formulaire,
                                                         @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        Annonce annonce = service.creer(moi.getId(), formulaire.versDonnees());
        EntityModel<AnnonceDto> modele = assembleur.toModel(annonce, moi.getId(), null);
        return ResponseEntity.created(modele.getRequiredLink(IanaLinkRelations.SELF).toUri()).body(modele);
    }

    // ------------------------------------------------------- ressource unique

    @GetMapping(value = "/{id}", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<AnnonceDto>> detailHal(@PathVariable Long id,
                                                             @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        Long appelant = Appelant.id(moi);
        return ResponseEntity.ok(assembleur.toModel(service.consulter(id, appelant), appelant, null));
    }

    /** Remplacement complet. */
    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<AnnonceDto>> modifier(@PathVariable Long id,
                                                            @Valid @RequestBody FormulaireAnnonce formulaire,
                                                            @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        Annonce annonce = service.remplacer(id, moi.getId(), formulaire.versDonnees());
        return ResponseEntity.ok(assembleur.toModel(annonce, moi.getId(), null));
    }

    /** Modification partielle, dont le changement de statut ({@code {"statut":"PUBLIEE"}}). */
    @PatchMapping(value = "/{id}", consumes = {MERGE_PATCH, MediaType.APPLICATION_JSON_VALUE},
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<AnnonceDto>> modifierPartiellement(
            @PathVariable Long id, @Valid @RequestBody ModificationAnnonce modification,
            @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        Annonce annonce = service.modifierPartiellement(id, moi.getId(), modification.versDonnees());
        return ResponseEntity.ok(assembleur.toModel(annonce, moi.getId(), null));
    }

    /** Retrait de l'annonce. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable Long id, @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        service.retirer(id, moi.getId());
        return ResponseEntity.noContent().build();
    }

    // ------------------------------------------------- sous-ressource mots-clés

    @GetMapping(value = "/{id}/mots-cles", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<MotsClesAnnonce>> motsClesHal(@PathVariable Long id,
                                                                    @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        return ResponseEntity.ok(modeleMotsCles(service.consulter(id, Appelant.id(moi))));
    }

    @PutMapping(value = "/{id}/mots-cles", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<MotsClesAnnonce>> remplacerMotsCles(
            @PathVariable Long id, @Valid @RequestBody MotsClesAnnonce motsCles,
            @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        return ResponseEntity.ok(modeleMotsCles(service.remplacerMotsCles(id, moi.getId(), motsCles.motsCles())));
    }

    /** Ajout idempotent. */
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

    // ---------------------------------------------------------------- interne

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
                linkTo(methodOn(ControleurAnnonce.class).motsClesHal(annonce.getId(), null)).withSelfRel(),
                linkTo(methodOn(ControleurAnnonce.class).detailHal(annonce.getId(), null)).withRel("annonce"));
    }
}
