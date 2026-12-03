package fr.isima.web.dons.service;

import fr.isima.web.dons.domaine.Notification;
import fr.isima.web.dons.domaine.Utilisateur;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Expéditeur par courriel : envoie au destinataire un message en texte brut qui
 * renvoie, par un lien absolu, vers la ressource concernée (annonce ou conversation).
 */
public class ExpediteurEmail implements ExpediteurNotification {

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
            case NOUVEAU_MESSAGE -> {
                message.setSubject("Vous avez reçu un nouveau message");
                message.setText("Bonjour " + destinataire.getNomAffichage() + ",\n\n"
                        + "Vous avez reçu un nouveau message.\n\n"
                        + "Lire la conversation : " + urlBase + "/conversations/"
                        + notification.getConversation().getId() + "\n");
            }
        }
        courrier.send(message);
    }
}
