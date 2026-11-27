package fr.isima.web.dons.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Ressource inexistante — ou invisible pour l'appelant (traduite en {@code 404}). */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class RessourceIntrouvableException extends RuntimeException {

    public RessourceIntrouvableException(String message) {
        super(message);
    }

    public static RessourceIntrouvableException de(String type, Object identifiant) {
        return new RessourceIntrouvableException(type + " introuvable : " + identifiant);
    }
}
