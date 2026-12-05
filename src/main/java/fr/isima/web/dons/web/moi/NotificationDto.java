package fr.isima.web.dons.web.moi;

import com.fasterxml.jackson.annotation.JsonInclude;
import fr.isima.web.dons.domaine.Notification;
import fr.isima.web.dons.domaine.TypeNotification;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;

/** Représentation d'une notification, avec un texte lisible. */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Relation(itemRelation = "notification", collectionRelation = "notifications")
public record NotificationDto(
        Long id,
        TypeNotification type,
        String texte,
        boolean lue,
        Instant dateCreation,
        Long annonceId,
        String annonceTitre,
        Long rechercheId,
        String rechercheNom,
        Long conversationId
) {

    public static NotificationDto de(Notification n) {
        Long annonceId = n.getAnnonce() == null ? null : n.getAnnonce().getId();
        String annonceTitre = n.getAnnonce() == null ? null : n.getAnnonce().getTitre();
        Long rechercheId = n.getRecherche() == null ? null : n.getRecherche().getId();
        String rechercheNom = n.getRecherche() == null ? null : n.getRecherche().getNom();
        Long conversationId = n.getConversation() == null ? null : n.getConversation().getId();
        String texte = switch (n.getType()) {
            case NOUVELLE_ANNONCE_RECHERCHE -> "Nouvelle annonce pour « " + rechercheNom + " » : " + annonceTitre;
            case NOUVEAU_MESSAGE -> "Nouveau message dans une conversation";
            case ANNONCE_RESERVEE -> "L'annonce « " + annonceTitre + " » est réservée pour vous";
        };
        return new NotificationDto(n.getId(), n.getType(), texte, n.isLue(), n.getDateCreation(), annonceId,
                annonceTitre, rechercheId, rechercheNom, conversationId);
    }
}
