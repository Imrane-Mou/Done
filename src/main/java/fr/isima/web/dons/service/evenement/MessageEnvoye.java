package fr.isima.web.dons.service.evenement;

/** Un message a été envoyé dans une conversation ; traité après validation de la transaction. */
public record MessageEnvoye(Long messageId, Long conversationId, Long destinataireId) {
}
