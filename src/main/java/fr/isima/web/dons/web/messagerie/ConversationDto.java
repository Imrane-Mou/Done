package fr.isima.web.dons.web.messagerie;

import com.fasterxml.jackson.annotation.JsonInclude;
import fr.isima.web.dons.domaine.Conversation;
import fr.isima.web.dons.domaine.Utilisateur;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;

/** Conversation vue par l'un de ses participants (l'« interlocuteur » est l'autre). */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Relation(itemRelation = "conversation", collectionRelation = "conversations")
public record ConversationDto(
        Long id,
        String sujet,
        Long annonceId,
        Long lotId,
        String initiateurPseudo,
        String destinatairePseudo,
        String interlocuteurPseudo,
        String interlocuteurNomAffichage,
        Instant dateCreation,
        Instant dernierMessageLe,
        Long nonLus
) {

    public static ConversationDto de(Conversation conversation, Long appelantId, Long nonLus) {
        Utilisateur interlocuteur = conversation.interlocuteurDe(appelantId);
        String sujet = conversation.getAnnonce() != null
                ? conversation.getAnnonce().getTitre()
                : "Lot : " + conversation.getLot().getTitre();
        return new ConversationDto(conversation.getId(), sujet,
                conversation.getAnnonce() == null ? null : conversation.getAnnonce().getId(),
                conversation.getLot() == null ? null : conversation.getLot().getId(),
                conversation.getInitiateur().getPseudo(), conversation.getDestinataire().getPseudo(),
                interlocuteur.getPseudo(), interlocuteur.getNomAffichage(),
                conversation.getDateCreation(), conversation.getDernierMessageLe(), nonLus);
    }
}
