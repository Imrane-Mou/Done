package fr.isima.web.dons.domaine;

import java.util.Set;

/**
 * Cycle de vie d'une annonce.
 * <p>
 * Transitions autorisées uniquement :
 * {@code BROUILLON→PUBLIEE}, {@code PUBLIEE→RESERVEE|RETIREE},
 * {@code RESERVEE→DONNEE|PUBLIEE}, {@code *→RETIREE}.
 */
public enum StatutAnnonce {
    BROUILLON("Brouillon"),
    PUBLIEE("Publiée"),
    RESERVEE("Réservée"),
    DONNEE("Donnée"),
    RETIREE("Retirée");

    /** Statuts visibles dans les recherches publiques. */
    public static final Set<StatutAnnonce> VISIBLES_PUBLIQUEMENT = Set.of(PUBLIEE, RESERVEE);

    private final String libelle;

    StatutAnnonce(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }

    public boolean estVisiblePubliquement() {
        return VISIBLES_PUBLIQUEMENT.contains(this);
    }

    /** @return vrai si le passage de ce statut au statut {@code cible} est autorisé. */
    public boolean peutPasserA(StatutAnnonce cible) {
        if (cible == RETIREE) {
            return this != RETIREE;
        }
        return switch (this) {
            case BROUILLON -> cible == PUBLIEE;
            case PUBLIEE -> cible == RESERVEE;
            case RESERVEE -> cible == DONNEE || cible == PUBLIEE;
            case DONNEE, RETIREE -> false;
        };
    }
}
