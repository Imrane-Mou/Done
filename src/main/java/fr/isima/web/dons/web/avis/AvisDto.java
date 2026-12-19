package fr.isima.web.dons.web.avis;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Avis;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;

/**
 * Représentation publique d'un avis. Le titre de l'annonce ne sert qu'aux pages HTML,
 * et seulement si l'annonce est encore publique : elle a pu être retirée depuis le don.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Relation(itemRelation = "avis", collectionRelation = "avis")
public record AvisDto(
        Long id,
        int note,
        String commentaire,
        Instant dateCreation,
        String auteurPseudo,
        String destinatairePseudo,
        Long annonceId,
        @JsonIgnore String annonceTitre
) {

    public static AvisDto de(Avis avis) {
        Annonce annonce = avis.getAnnonce();
        return new AvisDto(avis.getId(), avis.getNote(), avis.getCommentaire(), avis.getDateCreation(),
                avis.getAuteur().getPseudo(), avis.getDestinataire().getPseudo(), annonce.getId(),
                annonce.estConsultablePar(null) ? annonce.getTitre() : null);
    }

    /** Note en étoiles pour les pages HTML : « ★★★★☆ ». */
    @JsonIgnore
    public String etoiles() {
        return "★".repeat(note) + "☆".repeat(Avis.NOTE_MAX - note);
    }
}
