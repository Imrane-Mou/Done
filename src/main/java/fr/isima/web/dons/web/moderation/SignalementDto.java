package fr.isima.web.dons.web.moderation;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import fr.isima.web.dons.domaine.MotifSignalement;
import fr.isima.web.dons.domaine.Signalement;
import fr.isima.web.dons.domaine.StatutSignalement;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;

/**
 * Représentation d'un signalement, pour son auteur ou pour un administrateur. Seuls les
 * administrateurs voient qui l'a traité.
 *
 * @param annonceTitre titre de l'annonce signalée, réservé à la page de modération HTML
 *                     (un client d'API suit le lien {@code annonce})
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Relation(itemRelation = "signalement", collectionRelation = "signalements")
public record SignalementDto(
        Long id,
        MotifSignalement motif,
        String motifLibelle,
        String description,
        StatutSignalement statut,
        String statutLibelle,
        Instant dateCreation,
        Instant dateTraitement,
        String auteurPseudo,
        Long annonceId,
        String utilisateurSignalePseudo,
        String administrateurPseudo,
        @JsonIgnore String annonceTitre
) {

    public static SignalementDto de(Signalement signalement, boolean pourAdministrateur) {
        return new SignalementDto(
                signalement.getId(),
                signalement.getMotif(),
                signalement.getMotif().getLibelle(),
                signalement.getDescription(),
                signalement.getStatut(),
                signalement.getStatut().getLibelle(),
                signalement.getDateCreation(),
                signalement.getDateTraitement(),
                signalement.getAuteur().getPseudo(),
                signalement.concerneUneAnnonce() ? signalement.getAnnonce().getId() : null,
                signalement.concerneUneAnnonce() ? null : signalement.getUtilisateurSignale().getPseudo(),
                pourAdministrateur && signalement.getAdministrateurTraitant() != null
                        ? signalement.getAdministrateurTraitant().getPseudo() : null,
                signalement.concerneUneAnnonce() ? signalement.getAnnonce().getTitre() : null);
    }

    /** Le signalement attend encore une décision. */
    @JsonIgnore
    public boolean enAttente() {
        return statut == StatutSignalement.EN_ATTENTE;
    }
}
