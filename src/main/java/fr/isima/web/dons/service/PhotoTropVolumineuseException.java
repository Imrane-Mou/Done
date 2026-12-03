package fr.isima.web.dons.service;

import fr.isima.web.dons.domaine.Photo;

/** Photo de plus de {@link Photo#TAILLE_MAX} octets ({@code 413}). */
public class PhotoTropVolumineuseException extends RuntimeException {

    public static final String MESSAGE = "Une photo pèse au plus " + Photo.TAILLE_MAX / (1024 * 1024)
                                         + " Mo : réduisez-la avant de l'envoyer.";

    public PhotoTropVolumineuseException() {
        super(MESSAGE);
    }
}
