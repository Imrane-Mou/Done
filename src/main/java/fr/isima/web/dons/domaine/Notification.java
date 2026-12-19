package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.Objects;

/**
 * Notification persistée, consultable sur {@code /moi/notifications}.
 * <p>
 * L'unicité {@code (destinataire, recherche, annonce)} en base empêche tout
 * doublon, même si le rattrapage repasse sur une annonce déjà traitée ; l'unicité
 * {@code (destinataire, conversationNonLueId)}, au plus une notification de message
 * non lue par conversation, même pour deux messages envoyés au même instant.
 */
@Entity
@Table(name = "notification")
@EntityListeners(AuditingEntityListener.class)
public class Notification extends EntiteBase {

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "destinataire_id", nullable = false, updatable = false)
    private Utilisateur destinataire;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 40)
    private TypeNotification type;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "annonce_id", updatable = false)
    private Annonce annonce;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recherche_id", updatable = false)
    private RechercheSauvegardee recherche;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conversation_id", updatable = false)
    private Conversation conversation;

    @CreatedDate
    @Column(name = "date_creation", nullable = false, updatable = false)
    private Instant dateCreation;

    @Column(nullable = false)
    private boolean lue;

    /**
     * Identifiant de la conversation tant qu'une notification de message n'est pas lue,
     * {@code null} ensuite : clé de l'unicité « une seule notification non lue par
     * conversation et par destinataire » (V7), qu'un index partiel exprimerait en
     * PostgreSQL mais pas en H2.
     */
    @Column(name = "conversation_non_lue_id")
    private Long conversationNonLueId;

    /** Réservé à JPA. */
    protected Notification() {
    }

    private Notification(Utilisateur destinataire, TypeNotification type) {
        this.destinataire = Objects.requireNonNull(destinataire, "destinataire");
        this.type = type;
    }

    /** Une annonce nouvellement publiée correspond à la recherche sauvegardée. */
    public static Notification nouvelleAnnonce(RechercheSauvegardee recherche, Annonce annonce) {
        Notification notification = new Notification(recherche.getProprietaire(),
                TypeNotification.NOUVELLE_ANNONCE_RECHERCHE);
        notification.recherche = recherche;
        notification.annonce = annonce;
        return notification;
    }

    /** Un message a été reçu dans la conversation. */
    public static Notification nouveauMessage(Utilisateur destinataire, Conversation conversation) {
        Notification notification = new Notification(destinataire, TypeNotification.NOUVEAU_MESSAGE);
        notification.conversation = conversation;
        notification.conversationNonLueId = conversation.getId();
        return notification;
    }

    /** L'annonce a été réservée pour le destinataire. */
    public static Notification annonceReservee(Utilisateur destinataire, Annonce annonce) {
        Notification notification = new Notification(destinataire, TypeNotification.ANNONCE_RESERVEE);
        notification.annonce = annonce;
        return notification;
    }

    public void marquerLue() {
        this.lue = true;
        this.conversationNonLueId = null;
    }

    public boolean estDestineeA(Long utilisateurId) {
        return utilisateurId != null && utilisateurId.equals(destinataire.getId());
    }

    public Utilisateur getDestinataire() {
        return destinataire;
    }

    public TypeNotification getType() {
        return type;
    }

    public Annonce getAnnonce() {
        return annonce;
    }

    public RechercheSauvegardee getRecherche() {
        return recherche;
    }

    public Conversation getConversation() {
        return conversation;
    }

    public Instant getDateCreation() {
        return dateCreation;
    }

    public boolean isLue() {
        return lue;
    }
}
