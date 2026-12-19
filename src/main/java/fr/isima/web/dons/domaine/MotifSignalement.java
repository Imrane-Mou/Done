package fr.isima.web.dons.domaine;

/** Motif d'un signalement ; {@link #AUTRE} exige une description. */
public enum MotifSignalement {
    CONTENU_INAPPROPRIE("Contenu inapproprié"),
    ARNAQUE("Arnaque ou fraude"),
    OBJET_INTERDIT("Objet interdit"),
    SPAM("Spam ou publicité"),
    COMPORTEMENT_ABUSIF("Comportement abusif"),
    AUTRE("Autre motif");

    private final String libelle;

    MotifSignalement(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}
