package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.StatutAnnonce;

import java.time.Instant;

/**
 * Projection minimale d'une annonce — juste de quoi calculer ses validateurs
 * (ETag, Last-Modified) et sa visibilité, sans charger l'entité ni ses associations.
 */
public record VersionAnnonce(Long id, Long version, Instant dateModification, StatutAnnonce statut, Long donneurId) {

    public boolean estConsultablePar(Long appelantId) {
        return (appelantId != null && appelantId.equals(donneurId))
                || (statut != StatutAnnonce.BROUILLON && statut != StatutAnnonce.RETIREE);
    }
}
