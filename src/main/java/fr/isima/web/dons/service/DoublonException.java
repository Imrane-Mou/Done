package fr.isima.web.dons.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Valeur unique déjà utilisée (pseudo, adresse, nom de recherche…), détectée
 * avant l'écriture pour donner un message précis (traduite en {@code 409}).
 * La contrainte d'unicité SQL reste le garde-fou en cas d'écritures concurrentes.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class DoublonException extends DataIntegrityViolationException {

    private final String champ;

    public DoublonException(String champ, String message) {
        super(message);
        this.champ = champ;
    }

    public String getChamp() {
        return champ;
    }
}
