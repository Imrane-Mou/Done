package fr.isima.web.dons.securite;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

/** Accès à l'utilisateur à l'origine de la requête courante (contexte de requête, jamais de session). */
public final class Appelant {

    private Appelant() {
    }

    public static Optional<UtilisateurAuthentifie> courant() {
        Authentication authentification = SecurityContextHolder.getContext().getAuthentication();
        return authentification != null && authentification.getPrincipal() instanceof UtilisateurAuthentifie u
                ? Optional.of(u) : Optional.empty();
    }

    /** Identifiant de l'appelant, {@code null} s'il est anonyme. */
    public static Long id(UtilisateurAuthentifie utilisateur) {
        return utilisateur == null ? null : utilisateur.getId();
    }
}
