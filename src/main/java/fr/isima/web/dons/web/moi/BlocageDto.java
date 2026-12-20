package fr.isima.web.dons.web.moi;

import fr.isima.web.dons.domaine.BlocageUtilisateur;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;

/** Membre bloqué par l'appelant. */
@Relation(itemRelation = "blocage", collectionRelation = "blocages")
public record BlocageDto(String pseudo, String nomAffichage, Instant dateBlocage) {

    public static BlocageDto de(BlocageUtilisateur blocage) {
        return new BlocageDto(blocage.getBloque().getPseudo(), blocage.getBloque().getNomAffichage(),
                blocage.getDateBlocage());
    }
}
