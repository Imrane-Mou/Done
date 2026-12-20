package fr.isima.web.dons.web.annonce;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Avis;
import fr.isima.web.dons.securite.Appelant;
import fr.isima.web.dons.web.avis.ControleurAvis;
import fr.isima.web.dons.web.categorie.ControleurCategorie;
import fr.isima.web.dons.web.lot.ControleurLot;
import fr.isima.web.dons.web.messagerie.ControleurConversation;
import fr.isima.web.dons.web.moderation.ControleurSignalement;
import fr.isima.web.dons.web.moi.ControleurFavori;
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
        EntityModel<AnnonceDto> modele = EntityModel.of(AnnonceDto.de(annonce, enFavori, appelantId), self);
        modele.add(linkTo(methodOn(ControleurUtilisateur.class)
                .detailHal(annonce.getDonneur().getPseudo(), null)).withRel("donneur"));
        modele.add(linkTo(methodOn(ControleurCategorie.class).detailHal(annonce.getCategorie().getId(), null, null))
                .withRel("categorie"));
        modele.add(linkTo(methodOn(ControleurAnnonce.class).motsClesHal(id, null, null)).withRel("mots-cles"));
        // Images directement utilisables (principale en tête, type de média annoncé) + leur collection.
        annonce.getPhotos().forEach(photo -> modele.add(ControleurPhoto.lienImage(id, photo).withRel("photo")));
        modele.add(ControleurPhoto.lienCollection(id));
        modele.add(linkTo(ControleurAnnonce.class).withRel(IanaLinkRelations.COLLECTION));
        if (appelantId != null) {
            // Affordance selon l'état : ajouter (PUT) ou retirer (DELETE) le favori.
            Link favori = linkTo(methodOn(ControleurFavori.class).detailHal(id, null, null)).withRel("favori");
            modele.add(Boolean.TRUE.equals(enFavori)
                    ? favori.andAffordance(afford(methodOn(ControleurFavori.class).retirer(id, null, null)))
                    : favori.andAffordance(afford(methodOn(ControleurFavori.class).ajouter(id, null, null))));
            // Conversations de l'appelant sur cette annonce ; un tiers peut en ouvrir une (POST /conversations).
            Link conversations = ControleurConversation.lienConversationsAnnonce(id);
            modele.add(annonce.estDonneePar(appelantId) ? conversations
                    : conversations.andAffordance(afford(methodOn(ControleurConversation.class).ouvrir(null, null))));
            if (!annonce.estDonneePar(appelantId)) {
                // Signaler l'annonce : POST uniquement (affordance HAL-FORMS).
                modele.add(linkTo(methodOn(ControleurSignalement.class).signalerAnnonce(id, null, null))
                        .withRel("signalements")
                        .andAffordance(afford(methodOn(ControleurSignalement.class).signalerAnnonce(id, null, null))));
            }
        }
        if (Avis.estEvaluable(annonce)) {
            // Avis du don (publics) ; ses deux parties peuvent y déposer le leur.
            Link avis = linkTo(methodOn(ControleurAvis.class).avisDuDon(id, null, null)).withRel("avis");
            modele.add(Avis.autrePartie(annonce, appelantId) == null ? avis
                    : avis.andAffordance(afford(methodOn(ControleurAvis.class).evaluer(id, null, null))));
        }
        if (annonce.getLot() != null) {
            modele.add(linkTo(methodOn(ControleurLot.class).detailHal(annonce.getLot().getId(), null, null)).withRel("lot"));
        }
        return modele;
    }
}
