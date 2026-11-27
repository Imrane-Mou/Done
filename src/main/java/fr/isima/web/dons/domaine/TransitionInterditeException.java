package fr.isima.web.dons.domaine;

/**
 * Changement de statut non autorisé par le cycle de vie d'une annonce ou d'un lot
 * (traduit en {@code 409 Conflict}).
 */
public class TransitionInterditeException extends RuntimeException {

    private final String depuis;
    private final String vers;

    public TransitionInterditeException(Enum<?> depuis, Enum<?> vers) {
        super("Transition de statut interdite : " + depuis + " → " + vers);
        this.depuis = depuis.name();
        this.vers = vers.name();
    }

    public String getDepuis() {
        return depuis;
    }

    public String getVers() {
        return vers;
    }
}
