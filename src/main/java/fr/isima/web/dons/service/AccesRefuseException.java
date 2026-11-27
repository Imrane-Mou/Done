package fr.isima.web.dons.service;

import org.springframework.security.access.AccessDeniedException;

/**
 * L'appelant n'a pas le droit d'agir sur la ressource (propriétaire ou
 * participant uniquement) : {@code 403}, ou {@code 401} s'il est anonyme.
 */
public class AccesRefuseException extends AccessDeniedException {

    public AccesRefuseException(String message) {
        super(message);
    }
}
