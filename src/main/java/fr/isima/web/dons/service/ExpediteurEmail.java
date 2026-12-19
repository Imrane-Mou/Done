package fr.isima.web.dons.service;

import fr.isima.web.dons.domaine.Notification;
import fr.isima.web.dons.domaine.Utilisateur;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Expéditeur par courriel : envoie au destinataire un message en texte brut qui
 * renvoie, par un lien absolu, vers la ressource concernée (annonce ou conversation).
 * <p>
 * Le message est composé tout de suite (les associations de la notification sont
 * encore chargeables), mais envoyé seulement <b>après validation</b> de la transaction
 * en cours : une notification finalement annulée (doublon refusé par la base, échec
 * d'une notification suivante du même traitement) ne part jamais par courriel, et le
 * rattrapage qui la recrée n'en envoie donc pas un second.
 */
public class ExpediteurEmail implements ExpediteurNotification {

    private static final Logger JOURNAL = LoggerFactory.getLogger(ExpediteurEmail.class);

    private final JavaMailSender courrier;
    private final String expediteur;
    private final String urlBase;

    /**
     * @param expediteur adresse d'expédition
     * @param urlBase    adresse publique de l'application (sans barre finale), pour les liens
     */
    public ExpediteurEmail(JavaMailSender courrier, String expediteur, String urlBase) {
        this.courrier = courrier;
        this.expediteur = expediteur;
        this.urlBase = urlBase.endsWith("/") ? urlBase.substring(0, urlBase.length() - 1) : urlBase;
    }

    @Override
    public void expedier(Notification notification) {
        Utilisateur destinataire = notification.getDestinataire();
        if (destinataire.getEmail() == null || destinataire.getEmail().isBlank()) {
            JOURNAL.warn("Notification {} sans courriel : {} n'a pas d'adresse", notification.getId(),
                    destinataire.getPseudo());
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(expediteur);
        message.setTo(destinataire.getEmail());
        switch (notification.getType()) {
            case NOUVELLE_ANNONCE_RECHERCHE -> {
                message.setSubject("Nouvelle annonce pour votre recherche « "
                        + notification.getRecherche().getNom() + " »");
                message.setText("Bonjour " + destinataire.getNomAffichage() + ",\n\n"
                        + "L'annonce « " + notification.getAnnonce().getTitre() + " » correspond à votre "
                        + "recherche sauvegardée.\n\n"
                        + "Voir l'annonce : " + urlBase + "/annonces/" + notification.getAnnonce().getId() + "\n");
            }
            case ANNONCE_RESERVEE -> {
                message.setSubject("Annonce réservée pour vous : « " + notification.getAnnonce().getTitre() + " »");
                message.setText("Bonjour " + destinataire.getNomAffichage() + ",\n\n"
                        + "L'annonce « " + notification.getAnnonce().getTitre() + " » a été réservée pour vous par "
                        + notification.getAnnonce().getDonneur().getNomAffichage() + ".\n\n"
                        + "Voir l'annonce : " + urlBase + "/annonces/" + notification.getAnnonce().getId() + "\n");
            }
            case NOUVEAU_MESSAGE -> {
                message.setSubject("Vous avez reçu un nouveau message");
                message.setText("Bonjour " + destinataire.getNomAffichage() + ",\n\n"
                        + "Vous avez reçu un nouveau message.\n\n"
                        + "Lire la conversation : " + urlBase + "/conversations/"
                        + notification.getConversation().getId() + "\n");
            }
        }
        Long id = notification.getId();
        String pseudo = destinataire.getPseudo();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    envoyer(message, id, pseudo);
                }
            });
        } else {
            envoyer(message, id, pseudo);
        }
    }

    private void envoyer(SimpleMailMessage message, Long notificationId, String pseudo) {
        try {
            courrier.send(message);
        } catch (MailException e) {
            // La notification est enregistrée et reste consultable sur /moi/notifications :
            // une panne du serveur de courrier n'a pas d'autre conséquence.
            JOURNAL.error("Échec de l'envoi du courriel de la notification {} à {}", notificationId, pseudo, e);
        }
    }
}
