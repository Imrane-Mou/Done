package fr.isima.web.dons.depot;

import java.time.Instant;

/**
 * Bilan des avis reçus par un membre : note moyenne ({@code null} sans avis), nombre
 * d'avis et date du plus récent ({@code null} sans avis). Les avis étant définitifs et
 * jamais supprimés, le nombre suffit à dater la représentation d'un profil.
 */
public record BilanAvis(Double moyenne, Long nombre, Instant dernierAvis) {

    /** Moyenne arrondie au dixième, telle que l'affichent le profil et l'API. */
    public Double moyenneArrondie() {
        return moyenne == null ? null : Math.round(moyenne * 10) / 10.0;
    }
}
