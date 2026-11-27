package fr.isima.web.dons.web.annonce;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.securite.Appelant;
import fr.isima.web.dons.web.lot.ControleurLot;
import fr.isima.web.dons.web.utilisateur.ControleurUtilisateur;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.server.RepresentationModelAssembler;
import org.springframework.stereotype.Component;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * Représentation HAL d'une annonce. <b>Les liens et affordances dépendent des
 * droits de l'appelant</b> : seuls les donneurs voient les écritures possibles
 * ({@code _templates} en HAL-FORMS). Un client n'a ainsi aucune URL ni règle
 * d'autorisation codée en dur. Toutes les URL sont construites par
 * {@code linkTo(...)}, donc correctes derrière un reverse proxy.
 */
@Component
public class AssembleurAnnonce implements RepresentationModelAssembler<Annonce, EntityModel<AnnonceDto>> {

    /** Appelant déduit du contexte de sécurité de la requête. */
    @Override
    public EntityModel<AnnonceDto> toModel(Annonce annonce) {
        return toModel(annonce, Appelant.courant().map(u -> u.getId()).orElse(null), null);
    }

    /**
     * @param appelantId identifiant de l'appelant, {@code null} s'il est anonyme
     * @param enFavori   vrai/faux pour un appelant authentifié, {@code null} sinon
     */
    public EntityModel<AnnonceDto> toModel(Annonce annonce, Long appelantId, Boolean enFavori) {
        Long id = annonce.getId();
        Link self = linkTo(methodOn(ControleurAnnonce.class).detailHal(id, null, null)).withSelfRel();
        if (annonce.estDonneePar(appelantId)) {
            self = self
                    .andAffordance(afford(methodOn(ControleurAnnonce.class).modifier(id, null, null, null)))
                    .andAffordance(afford(methodOn(ControleurAnnonce.class).modifierPartiellement(id, null, null, null)))
                    .andAffordance(afford(methodOn(ControleurAnnonce.class).supprimer(id, null, null)));
        }
        EntityModel<AnnonceDto> modele = EntityModel.of(AnnonceDto.de(annonce, enFavori), self);
        modele.add(linkTo(methodOn(ControleurUtilisateur.class)
                .detailHal(annonce.getDonneur().getPseudo(), null)).withRel("donneur"));
        modele.add(linkTo(methodOn(ControleurAnnonce.class).motsClesHal(id, null, null)).withRel("mots-cles"));
        modele.add(linkTo(ControleurAnnonce.class).withRel(IanaLinkRelations.COLLECTION));
        if (annonce.getLot() != null) {
            modele.add(linkTo(methodOn(ControleurLot.class).detailHal(annonce.getLot().getId(), null, null)).withRel("lot"));
        }
        return modele;
    }
}
