package fr.isima.web.dons.service.evenement;

/**
 * Une annonce vient d'être réservée pour {@code beneficiaireId}. Écouté <b>après validation</b>
 * de la transaction : une réservation annulée ne notifie personne.
 */
public record AnnonceReservee(Long annonceId, Long beneficiaireId) {
}
