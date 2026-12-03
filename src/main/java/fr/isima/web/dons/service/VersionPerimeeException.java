package fr.isima.web.dons.service;

/**
 * La ressource a changé depuis que le client l'a lue (ETag de {@code If-Match}
 * périmé) : {@code 412 Precondition Failed}, le client doit relire avant d'écrire.
 */
public class VersionPerimeeException extends RuntimeException {

    public VersionPerimeeException() {
        super("La ressource a été modifiée depuis votre dernière lecture : relisez-la (GET) "
              + "puis renvoyez votre modification avec le nouvel ETag.");
    }
}
