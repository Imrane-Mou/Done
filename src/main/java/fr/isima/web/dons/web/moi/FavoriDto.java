package fr.isima.web.dons.web.moi;

import fr.isima.web.dons.domaine.Favori;
import fr.isima.web.dons.web.annonce.AnnonceDto;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;

/** Mise en favori d'une annonce par l'appelant. */
@Relation(itemRelation = "favori", collectionRelation = "favoris")
public record FavoriDto(Long annonceId, Instant dateAjout, AnnonceDto annonce) {

    public static FavoriDto de(Favori favori) {
        return new FavoriDto(favori.getId().getAnnonceId(), favori.getDateAjout(),
                AnnonceDto.de(favori.getAnnonce(), true, favori.getId().getUtilisateurId()));
    }
}
