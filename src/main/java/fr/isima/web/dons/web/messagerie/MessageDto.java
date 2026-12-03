package fr.isima.web.dons.web.messagerie;

import fr.isima.web.dons.domaine.Message;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;

/** Message d'une conversation ; {@code deMoi} indique s'il a été écrit par l'appelant. */
@Relation(itemRelation = "message", collectionRelation = "messages")
public record MessageDto(Long id, String contenu, Instant dateEnvoi, String auteurPseudo,
                         String auteurNomAffichage, boolean lu, boolean deMoi) {

    public static MessageDto de(Message message, Long appelantId) {
        return new MessageDto(message.getId(), message.getContenu(), message.getDateEnvoi(),
                message.getAuteur().getPseudo(), message.getAuteur().getNomAffichage(), message.isLu(),
                message.getAuteur().getId().equals(appelantId));
    }
}
