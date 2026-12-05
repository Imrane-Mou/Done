package fr.isima.web.dons.domaine;

/** Nature d'une notification. */
public enum TypeNotification {
    /** Une annonce nouvellement publiée correspond à une recherche sauvegardée. */
    NOUVELLE_ANNONCE_RECHERCHE,
    /** Un message a été reçu dans une conversation. */
    NOUVEAU_MESSAGE,
    /** Une annonce a été réservée pour le destinataire. */
    ANNONCE_RESERVEE
}
