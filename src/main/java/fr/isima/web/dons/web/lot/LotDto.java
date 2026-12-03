package fr.isima.web.dons.web.lot;

import com.fasterxml.jackson.annotation.JsonInclude;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.StatutLot;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;

/** Représentation d'un lot ; ses annonces sont embarquées ({@code _embedded}) dans le détail. */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Relation(itemRelation = "lot", collectionRelation = "lots")
public record LotDto(
        Long id,
        String titre,
        String description,
        StatutLot statut,
        String statutLibelle,
        Instant dateCreation,
        Instant dateModification,
        String donneurPseudo,
        String donneurNomAffichage,
        int nombreAnnonces
) {

    public static LotDto de(Lot lot) {
        return new LotDto(lot.getId(), lot.getTitre(), lot.getDescription(), lot.getStatut(),
                lot.getStatut().getLibelle(), lot.getDateCreation(), lot.getDateModification(),
                lot.getDonneur().getPseudo(), lot.getDonneur().getNomAffichage(), lot.getAnnonces().size());
    }
}
