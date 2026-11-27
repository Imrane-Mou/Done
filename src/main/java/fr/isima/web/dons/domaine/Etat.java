package fr.isima.web.dons.domaine;

/** État de l'objet donné. */
public enum Etat {
    NEUF("Neuf"),
    TRES_BON_ETAT("Très bon état"),
    BON_ETAT("Bon état"),
    USAGE("Usagé"),
    A_REPARER("À réparer");

    private final String libelle;

    Etat(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}
