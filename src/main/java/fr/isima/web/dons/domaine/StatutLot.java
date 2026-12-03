package fr.isima.web.dons.domaine;

/**
 * Cycle de vie d'un lot, calqué sur celui des annonces :
 * {@code OUVERT→RESERVE}, {@code RESERVE→DONNE|OUVERT}, {@code *→RETIRE}.
 */
public enum StatutLot {
    OUVERT("Ouvert"),
    RESERVE("Réservé"),
    DONNE("Donné"),
    RETIRE("Retiré");

    private final String libelle;

    StatutLot(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }

    /** @return vrai si le passage de ce statut au statut {@code cible} est autorisé. */
    public boolean peutPasserA(StatutLot cible) {
        if (cible == RETIRE) {
            return this != RETIRE;
        }
        return switch (this) {
            case OUVERT -> cible == RESERVE;
            case RESERVE -> cible == DONNE || cible == OUVERT;
            case DONNE, RETIRE -> false;
        };
    }
}
