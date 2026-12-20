package fr.isima.web.dons.web.utilisateur;

import com.fasterxml.jackson.annotation.JsonInclude;
import fr.isima.web.dons.depot.BilanAvis;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.web.support.ZoneDto;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;

/**
 * Représentation d'un utilisateur. Les champs privés ({@code email},
 * {@code notificationsActivees}, {@code zoneDefaut}) ne sont renseignés que pour
 * l'utilisateur lui-même ({@code /moi}) ; l'empreinte du mot de passe n'apparaît jamais.
 * Le profil public porte le bilan des avis reçus ({@code noteMoyenne}, absente sans avis,
 * et {@code nombreAvis}).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Relation(itemRelation = "utilisateur", collectionRelation = "utilisateurs")
public record UtilisateurDto(
        String pseudo,
        String nomAffichage,
        Instant dateInscription,
        String email,
        Boolean notificationsActivees,
        ZoneDto zoneDefaut,
        Double noteMoyenne,
        Long nombreAvis
) {

    /** Profil public (sans bilan des avis : réponse à l'inscription). */
    public static UtilisateurDto publicDe(Utilisateur utilisateur) {
        return new UtilisateurDto(utilisateur.getPseudo(), utilisateur.getNomAffichage(),
                utilisateur.getDateInscription(), null, null, null, null, null);
    }

    /** Profil public et bilan des avis reçus. */
    public static UtilisateurDto publicDe(Utilisateur utilisateur, BilanAvis bilan) {
        return new UtilisateurDto(utilisateur.getPseudo(), utilisateur.getNomAffichage(),
                utilisateur.getDateInscription(), null, null, null, bilan.moyenneArrondie(), bilan.nombre());
    }

    /** Profil complet, réservé au titulaire du compte. */
    public static UtilisateurDto completDe(Utilisateur utilisateur) {
        return new UtilisateurDto(utilisateur.getPseudo(), utilisateur.getNomAffichage(),
                utilisateur.getDateInscription(), utilisateur.getEmail(),
                utilisateur.isNotificationsActivees(), ZoneDto.de(utilisateur.getZoneDefaut()), null, null);
    }
}
