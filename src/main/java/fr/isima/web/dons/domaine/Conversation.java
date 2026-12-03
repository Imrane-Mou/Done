package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.OptimisticLock;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.Objects;

/**
 * Fil de discussion entre un demandeur ({@code initiateur}) et un donneur
 * ({@code destinataire}) à propos d'une annonce <b>ou</b> d'un lot.
 * <p>
 * Invariants (aussi garantis en SQL) : exactement un sujet parmi
 * {@code annonce}/{@code lot} ; au plus une conversation par sujet et par initiateur.
 */
@Entity
@Table(name = "conversation")
@EntityListeners(AuditingEntityListener.class)
public class Conversation extends EntiteBase {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "annonce_id", updatable = false)
    private Annonce annonce;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lot_id", updatable = false)
    private Lot lot;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "initiateur_id", nullable = false, updatable = false)
    private Utilisateur initiateur;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "destinataire_id", nullable = false, updatable = false)
    private Utilisateur destinataire;

    @CreatedDate
    @Column(name = "date_creation", nullable = false, updatable = false)
    private Instant dateCreation;

    /**
     * Date du dernier message (tri des conversations). Exclue du verrouillage
     * optimiste : deux participants qui écrivent en même temps ne sont pas en conflit.
     */
    @OptimisticLock(excluded = true)
    @Column(name = "dernier_message_le", nullable = false)
    private Instant dernierMessageLe;

    /** Réservé à JPA. */
    protected Conversation() {
    }

    private Conversation(Annonce annonce, Lot lot, Utilisateur initiateur, Utilisateur destinataire) {
        this.annonce = annonce;
        this.lot = lot;
        this.initiateur = Objects.requireNonNull(initiateur, "initiateur");
        this.destinataire = Objects.requireNonNull(destinataire, "destinataire");
        if (initiateur.equals(destinataire)) {
            throw new RegleMetierException("Impossible d'ouvrir une conversation avec soi-même");
        }
    }

    public static Conversation surAnnonce(Annonce annonce, Utilisateur initiateur) {
        return new Conversation(annonce, null, initiateur, annonce.getDonneur());
    }

    public static Conversation surLot(Lot lot, Utilisateur initiateur) {
        return new Conversation(null, lot, initiateur, lot.getDonneur());
    }

    @PrePersist
    void initialiserDernierMessage() {
        if (dernierMessageLe == null) {
            dernierMessageLe = dateCreation != null ? dateCreation : Instant.now();
        }
    }

    public boolean aPourParticipant(Long utilisateurId) {
        return utilisateurId != null
                && (utilisateurId.equals(initiateur.getId()) || utilisateurId.equals(destinataire.getId()));
    }

    /** L'autre participant que celui d'identifiant donné. */
    public Utilisateur interlocuteurDe(Long utilisateurId) {
        return Objects.equals(utilisateurId, initiateur.getId()) ? destinataire : initiateur;
    }

    public void noterMessage(Instant dateEnvoi) {
        if (dernierMessageLe == null || dateEnvoi.isAfter(dernierMessageLe)) {
            dernierMessageLe = dateEnvoi;
        }
    }

    public Annonce getAnnonce() {
        return annonce;
    }

    public Lot getLot() {
        return lot;
    }

    public Utilisateur getInitiateur() {
        return initiateur;
    }

    public Utilisateur getDestinataire() {
        return destinataire;
    }

    public Instant getDateCreation() {
        return dateCreation;
    }

    public Instant getDernierMessageLe() {
        return dernierMessageLe;
    }
}
