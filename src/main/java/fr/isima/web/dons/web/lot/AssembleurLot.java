package fr.isima.web.dons.web.lot;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.securite.Appelant;
import fr.isima.web.dons.web.annonce.AnnonceDto;
import fr.isima.web.dons.web.annonce.AssembleurAnnonce;
import fr.isima.web.dons.web.messagerie.ControleurConversation;
import fr.isima.web.dons.web.utilisateur.ControleurUtilisateur;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.mediatype.hal.HalModelBuilder;
import org.springframework.hateoas.server.RepresentationModelAssembler;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/** Représentation HAL d'un lot ; affordances d'écriture pour son seul donneur. */
@Component
public class AssembleurLot implements RepresentationModelAssembler<Lot, EntityModel<LotDto>> {

    static final LinkRelation ANNONCES = LinkRelation.of("annonces");

    private final AssembleurAnnonce assembleurAnnonce;

    public AssembleurLot(AssembleurAnnonce assembleurAnnonce) {
        this.assembleurAnnonce = assembleurAnnonce;
    }

    /** Résumé (éléments de la collection {@code /lots}). */
    @Override
    public EntityModel<LotDto> toModel(Lot lot) {
        return EntityModel.of(LotDto.de(lot), liens(lot, Appelant.courant().map(u -> u.getId()).orElse(null)));
    }

    /** Détail : le lot et ses annonces embarquées. */
    public RepresentationModel<?> detail(Lot lot, Long appelantId) {
        return HalModelBuilder.halModelOf(LotDto.de(lot))
                .links(liens(lot, appelantId))
                .embed(annonces(lot, appelantId), ANNONCES)
                .build();
    }

    public List<EntityModel<AnnonceDto>> annonces(Lot lot, Long appelantId) {
        return lot.getAnnonces().stream()
                .sorted(Comparator.comparing(Annonce::getId))
                .filter(a -> a.estConsultablePar(appelantId))
                .map(a -> assembleurAnnonce.toModel(a, appelantId, null))
                .toList();
    }

    private static List<Link> liens(Lot lot, Long appelantId) {
        Long id = lot.getId();
        Link self = linkTo(methodOn(ControleurLot.class).detailHal(id, null, null)).withSelfRel();
        if (lot.estConstituePar(appelantId)) {
            self = self
                    .andAffordance(afford(methodOn(ControleurLot.class).modifier(id, null, null, null)))
                    .andAffordance(afford(methodOn(ControleurLot.class).modifierPartiellement(id, null, null, null)))
                    .andAffordance(afford(methodOn(ControleurLot.class).supprimer(id, null, null)));
        }
        List<Link> liens = new ArrayList<>(List.of(self,
                linkTo(methodOn(ControleurLot.class).annoncesHal(id, null, null)).withRel(ANNONCES),
                linkTo(methodOn(ControleurUtilisateur.class).detailHal(lot.getDonneur().getPseudo(), null))
                        .withRel("donneur"),
                linkTo(ControleurLot.class).withRel(IanaLinkRelations.COLLECTION)));
        if (appelantId != null) {
            Link conversations = ControleurConversation.lienConversationsLot(id);
            liens.add(lot.estConstituePar(appelantId) ? conversations
                    : conversations.andAffordance(afford(methodOn(ControleurConversation.class).ouvrir(null, null))));
        }
        return liens;
    }
}
