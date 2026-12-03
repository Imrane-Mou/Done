package fr.isima.web.dons.securite;

import org.springframework.security.core.AuthenticationException;

/** Jeton présenté dans {@code Authorization: Bearer} falsifié, expiré ou révoqué. */
public class JetonInvalideException extends AuthenticationException {

    public JetonInvalideException(String message) {
        super(message);
    }
}
