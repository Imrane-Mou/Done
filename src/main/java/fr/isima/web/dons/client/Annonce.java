package fr.isima.web.dons.client;

import java.util.List;

/** Annonce telle que la voit le client en ligne de commande (extrait de la représentation HAL). */
public record Annonce(long id, String titre, String etat, String ville, String codePostal,
                      List<String> motsCles, String donneur) {
}
