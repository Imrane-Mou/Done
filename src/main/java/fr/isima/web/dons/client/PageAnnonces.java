package fr.isima.web.dons.client;

import java.util.List;

/** Une page de résultats de recherche et le nombre total d'annonces correspondantes. */
public record PageAnnonces(List<Annonce> annonces, long total, int numero) {
}
