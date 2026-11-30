package fr.isima.web.dons.service;

/** Le contenu envoyé n'est pas une image JPEG, PNG ou WebP ({@code 415}). */
public class PhotoInvalideException extends RuntimeException {

    public PhotoInvalideException() {
        super("Le fichier envoyé n'est pas une image JPEG, PNG ou WebP.");
    }
}
