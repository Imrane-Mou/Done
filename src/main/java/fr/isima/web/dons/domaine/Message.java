package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.Objects;

/** Message d'une conversation. */
@Entity
@Table(name = "message")
@EntityListeners(AuditingEntityListener.class)
public class Message extends EntiteBase {

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "conversation_id", nullable = false, updatable = false)
    private Conversation conversation;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "auteur_id", nullable = false, updatable = false)
    private Utilisateur auteur;

    @NotBlank
    @Size(min = 1, max = 2000)
    @Column(nullable = false, length = 2000)
    private String contenu;

    @CreatedDate
    @Column(name = "date_envoi", nullable = false, updatable = false)
    private Instant dateEnvoi;

    @Column(nullable = false)
    private boolean lu;

    /**
     * Instant de la lecture par le destinataire (accusé de lecture daté). {@code null} pour
     * un message non lu, ou lu avant la migration V6 (date inconnue).
     */
    @Column(name = "date_lecture")
    private Instant dateLecture;

    /** Réservé à JPA. */
    protected Message() {
    }

    public Message(Conversation conversation, Utilisateur auteur, String contenu) {
        this.conversation = Objects.requireNonNull(conversation, "conversation");
        this.auteur = Objects.requireNonNull(auteur, "auteur");
        if (!conversation.aPourParticipant(auteur.getId())) {
            throw new RegleMetierException("Seuls les participants peuvent écrire dans une conversation");
        }
        this.contenu = contenu == null ? null : contenu.strip();
    }

    /** Sans effet si le message est déjà lu : la première lecture seule est datée. */
    public void marquerLu(Instant maintenant) {
        if (!lu) {
            this.lu = true;
            this.dateLecture = Objects.requireNonNull(maintenant, "maintenant");
        }
    }

    public Conversation getConversation() {
        return conversation;
    }

    public Utilisateur getAuteur() {
        return auteur;
    }

    public String getContenu() {
        return contenu;
    }

    public Instant getDateEnvoi() {
        return dateEnvoi;
    }

    public boolean isLu() {
        return lu;
    }

    public Instant getDateLecture() {
        return dateLecture;
    }
}
