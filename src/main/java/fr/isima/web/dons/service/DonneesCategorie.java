package fr.isima.web.dons.service;

/**
 * Contenu d'une catégorie, en création comme en remplacement.
 *
 * @param parent identifiant de la catégorie parente, {@code null} pour une catégorie principale
 * @param active {@code false} : la catégorie n'accueille plus de nouvelle annonce
 */
public record DonneesCategorie(String nom, String description, Long parent, boolean active) {
}
