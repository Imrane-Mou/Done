package fr.isima.web.dons.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * La ressource a changé depuis que le client l'a lue (ETag de {@code If-Match}
 * périmé) : {@code 412 Precondition Failed}, le client doit relire avant d'écrire.
 */
@ResponseStatus(HttpStatus.PRECONDITION_FAILED)
public class VersionPerimeeException extends RuntimeException {

    public VersionPerimeeException() {
        super("La ressource a été modifiée depuis votre dernière lecture : relisez-la (GET) "
              + "puis renvoyez votre modification avec le nouvel ETag.");
    }
}
