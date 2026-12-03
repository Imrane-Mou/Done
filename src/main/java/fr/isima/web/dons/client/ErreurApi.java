package fr.isima.web.dons.client;

/**
 * Échec d'un échange avec le serveur : réponse d'erreur (le titre et le détail du
 * {@code application/problem+json} sont repris dans le message), relation absente
 * ou serveur injoignable ({@code statut} vaut alors 0).
 */
public class ErreurApi extends RuntimeException {

    private final int statut;

    public ErreurApi(int statut, String message) {
        super(message);
        this.statut = statut;
    }

    public ErreurApi(String message, Throwable cause) {
        super(message, cause);
        this.statut = 0;
    }

    public int statut() {
        return statut;
    }
}
