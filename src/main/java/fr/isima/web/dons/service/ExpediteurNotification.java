package fr.isima.web.dons.service;

import fr.isima.web.dons.domaine.Notification;

/**
 * Canal de diffusion d'une notification déjà persistée (consultable sur
 * {@code /moi/notifications}). Point d'extension : un expéditeur SMTP pourra être
 * branché sans toucher au métier.
 */
public interface ExpediteurNotification {

    void expedier(Notification notification);
}
