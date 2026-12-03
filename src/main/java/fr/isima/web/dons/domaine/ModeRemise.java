package fr.isima.web.dons.domaine;

/** Manière dont l'objet est remis au demandeur. */
public enum ModeRemise {
    MAIN_PROPRE("En main propre"),
    ENVOI("Envoi"),
    MAIN_PROPRE_OU_ENVOI("En main propre ou envoi");

    private final String libelle;

    ModeRemise(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}
