package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.FormatPhoto;
import fr.isima.web.dons.domaine.StatutAnnonce;

import java.time.Instant;

/**
 * Métadonnées d'une photo et visibilité de son annonce : de quoi calculer les
 * validateurs ({@code 304}) et la politique de cache sans lire les octets.
 */
public record VersionPhoto(Long id, Long version, FormatPhoto format, int taille, Instant dateAjout,
                           StatutAnnonce statutAnnonce, Long donneurId) {

    /** Mêmes règles de visibilité que l'annonce : la photo d'un brouillon n'existe que pour son donneur. */
    public boolean estConsultablePar(Long appelantId) {
        return (appelantId != null && appelantId.equals(donneurId)) || estPublique();
    }

    /** Visible de tous : peut être conservée par les caches partagés. */
    public boolean estPublique() {
        return statutAnnonce != StatutAnnonce.BROUILLON && statutAnnonce != StatutAnnonce.RETIREE;
    }
}
