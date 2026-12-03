package fr.isima.web.dons.service;

/** Ressource inexistante — ou invisible pour l'appelant (traduite en {@code 404} par {@code GestionnaireErreurs}). */
public class RessourceIntrouvableException extends RuntimeException {

    public RessourceIntrouvableException(String message) {
        super(message);
    }

    public static RessourceIntrouvableException de(String type, Object identifiant) {
        return new RessourceIntrouvableException(type + " introuvable : " + identifiant);
    }
}
