package fr.isima.web.dons.depot;

/** Zone où au moins une annonce visible est proposée. */
public record ZoneUtilisee(String departement, String codePostal, String ville, long nombreAnnonces) {
}
