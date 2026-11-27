package fr.isima.web.dons.service.evenement;

/**
 * Une annonce vient d'être publiée pour la première fois. Écouté <b>après validation</b>
 * de la transaction : une publication annulée ne déclenche aucune notification.
 */
public record AnnoncePubliee(Long annonceId, Long donneurId) {
}
