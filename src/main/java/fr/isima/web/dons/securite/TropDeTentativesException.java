package fr.isima.web.dons.securite;

import java.time.Duration;
import org.springframework.security.core.AuthenticationException;

/** Trop d'échecs de connexion : la clé (pseudo + adresse) est verrouillée pendant {@link #delai()}. */
public class TropDeTentativesException extends AuthenticationException {

    private final Duration delai;

    public TropDeTentativesException(Duration delai) {
        super("Trop de tentatives de connexion");
        this.delai = delai;
    }

    /** Temps restant avant la prochaine tentative autorisée. */
    public Duration delai() {
        return delai;
    }
}
