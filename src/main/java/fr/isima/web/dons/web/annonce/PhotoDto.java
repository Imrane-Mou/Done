package fr.isima.web.dons.web.annonce;

import fr.isima.web.dons.domaine.Photo;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;

/**
 * Métadonnées d'une photo dans la collection {@code /annonces/{id}/photos} ; son
 * lien {@code self} désigne l'image elle-même.
 */
@Relation(itemRelation = "photo", collectionRelation = "photos")
public record PhotoDto(Long id, String typeMedia, int taille, Instant dateAjout) {

    public static PhotoDto de(Photo photo) {
        return new PhotoDto(photo.getId(), photo.getFormat().getTypeMedia(), photo.getTaille(), photo.getDateAjout());
    }
}
