package fr.isima.web.dons.web.messagerie;

import com.fasterxml.jackson.annotation.JsonInclude;
import fr.isima.web.dons.domaine.Message;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;

/**
 * Message d'une conversation ; {@code deMoi} indique s'il a été écrit par l'appelant.
 * {@code dateLecture} : accusé de lecture, quand le destinataire a lu le message (absente
 * tant qu'il ne l'a pas lu, et pour les messages lus avant la migration V6, qui ne
 * conservait pas cette date).
 */
@Relation(itemRelation = "message", collectionRelation = "messages")
public record MessageDto(Long id, String contenu, Instant dateEnvoi, String auteurPseudo,
                         String auteurNomAffichage, boolean lu,
                         @JsonInclude(JsonInclude.Include.NON_NULL) Instant dateLecture, boolean deMoi) {

    public static MessageDto de(Message message, Long appelantId) {
        return new MessageDto(message.getId(), message.getContenu(), message.getDateEnvoi(),
                message.getAuteur().getPseudo(), message.getAuteur().getNomAffichage(), message.isLu(),
                message.getDateLecture(), message.getAuteur().getId().equals(appelantId));
    }
}
