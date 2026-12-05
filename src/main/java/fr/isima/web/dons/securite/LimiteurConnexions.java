package fr.isima.web.dons.securite;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limite les tentatives de connexion pour freiner les devinettes de mot de passe.
 *
 * <p>Les échecs sont comptés par clé (pseudo normalisé + adresse). Au-delà de {@code maxEchecs}
 * échecs dans une fenêtre, la clé est verrouillée pendant {@code blocage}. Un succès remet le
 * compteur à zéro. Les compteurs sont en mémoire, propres à chaque instance, et leur nombre est
 * borné pour qu'un balayage de pseudos ne fasse pas gonfler la mémoire.
 */
public class LimiteurConnexions {

    private record Etat(int echecs, Instant debutFenetre, Instant bloqueJusqua, Instant derniereActivite) {
        boolean bloque(Instant maintenant) {
            return bloqueJusqua != null && maintenant.isBefore(bloqueJusqua);
        }
    }

    private final int maxEchecs;
    private final Duration fenetre;
    private final Duration blocage;
    private final int capacite;
    private final Clock horloge;
    private final Map<String, Etat> etats = new ConcurrentHashMap<>();

    public LimiteurConnexions(int maxEchecs, Duration fenetre, Duration blocage, int capacite, Clock horloge) {
        this.maxEchecs = maxEchecs;
        this.fenetre = fenetre;
        this.blocage = blocage;
        this.capacite = capacite;
        this.horloge = horloge;
    }

    /** Clé de comptage : le pseudo est normalisé comme à l'authentification. */
    public static String cle(String pseudo, String adresse) {
        String normalise = pseudo == null ? "" : pseudo.strip().toLowerCase(Locale.ROOT);
        return normalise + "|" + adresse;
    }

    /** Lève {@link TropDeTentativesException} si la clé est verrouillée. */
    public void verifier(String cle) {
        Instant maintenant = horloge.instant();
        Etat etat = etats.get(cle);
        if (etat != null && etat.bloque(maintenant)) {
            throw new TropDeTentativesException(Duration.between(maintenant, etat.bloqueJusqua()));
        }
    }

    /** Enregistre un échec d'authentification. */
    public void echec(String cle) {
        Instant maintenant = horloge.instant();
        etats.compute(cle, (k, ancien) -> {
            if (ancien != null && ancien.bloque(maintenant)) {
                return ancien;
            }
            boolean repart = ancien == null
                    || ancien.bloqueJusqua() != null
                    || !maintenant.isBefore(ancien.debutFenetre().plus(fenetre));
            int echecs = repart ? 1 : ancien.echecs() + 1;
            Instant debut = repart ? maintenant : ancien.debutFenetre();
            Instant jusqua = echecs >= maxEchecs ? maintenant.plus(blocage) : null;
            return new Etat(echecs, debut, jusqua, maintenant);
        });
        if (etats.size() > capacite) {
            evincer(maintenant);
        }
    }

    /** Un succès efface l'historique de la clé. */
    public void succes(String cle) {
        etats.remove(cle);
    }

    /** Nombre de clés suivies (pour les tests et la supervision). */
    public int taille() {
        return etats.size();
    }

    private synchronized void evincer(Instant maintenant) {
        etats.entrySet().removeIf(e -> perime(e.getValue(), maintenant));
        // Au besoin, on sacrifie d'abord les clés non verrouillées les plus anciennes, puis les verrouillées.
        Comparator<Map.Entry<String, Etat>> ordre = Comparator
                .comparing((Map.Entry<String, Etat> e) -> e.getValue().bloque(maintenant))
                .thenComparing(e -> e.getValue().derniereActivite());
        while (etats.size() > capacite) {
            etats.entrySet().stream().min(ordre).ifPresent(e -> etats.remove(e.getKey()));
        }
    }

    private boolean perime(Etat etat, Instant maintenant) {
        if (etat.bloqueJusqua() != null) {
            return !etat.bloque(maintenant);
        }
        return !maintenant.isBefore(etat.debutFenetre().plus(fenetre));
    }
}
