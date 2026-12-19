package fr.isima.web.dons.domaine;

/**
 * Cycle de vie d'un signalement : {@code EN_ATTENTE → RETENU | REJETE}. Une décision
 * est définitive : un signalement traité ne change plus de statut.
 */
public enum StatutSignalement {
    EN_ATTENTE("En attente"),
    /** Fondé : l'annonce signalée est retirée, ou le compte signalé suspendu. */
    RETENU("Retenu"),
    /** Non fondé : sans suite. */
    REJETE("Rejeté");

    private final String libelle;

    StatutSignalement(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }

    /** @return vrai si le passage de ce statut au statut {@code cible} est autorisé. */
    public boolean peutPasserA(StatutSignalement cible) {
        return this == EN_ATTENTE && cible != EN_ATTENTE;
    }
}
