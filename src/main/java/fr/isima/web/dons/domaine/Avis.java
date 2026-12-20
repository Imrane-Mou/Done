package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.Objects;

/**
 * Avis d'une partie d'un don sur l'autre : le donneur évalue le bénéficiaire, le
 * bénéficiaire évalue le donneur.
 * <p>
 * Un don n'est évaluable que s'il a <b>réellement eu lieu</b> : l'annonce est passée
 * au statut {@link StatutAnnonce#DONNEE} (sa date de don est posée, et le reste si le
 * donneur la retire ensuite) et porte un bénéficiaire désigné à la réservation
 * ({@code reservataire}). Une annonce donnée sans bénéficiaire désigné (par exemple
 * au sein d'un lot) ne l'est pas : rien n'y désigne l'autre partie.
 * <p>
 * Un avis est définitif (aucune modification). Invariants aussi garantis en SQL :
 * note de 1 à 5, pas d'auto-évaluation, un seul avis par don et par auteur.
 */
@Entity
@Table(name = "avis")
@EntityListeners(AuditingEntityListener.class)
public class Avis extends EntiteBase {

    public static final int NOTE_MIN = 1;
    public static final int NOTE_MAX = 5;
    public static final int COMMENTAIRE_MAX = 1000;

    @Min(NOTE_MIN)
    @Max(NOTE_MAX)
    @Column(nullable = false, updatable = false)
    private int note;

    @Size(max = COMMENTAIRE_MAX)
    @Column(length = COMMENTAIRE_MAX, updatable = false)
    private String commentaire;

    @CreatedDate
    @Column(name = "date_creation", nullable = false, updatable = false)
    private Instant dateCreation;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "auteur_id", nullable = false, updatable = false)
    private Utilisateur auteur;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "destinataire_id", nullable = false, updatable = false)
    private Utilisateur destinataire;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "annonce_id", nullable = false, updatable = false)
    private Annonce annonce;

    /** Réservé à JPA. */
    protected Avis() {
    }

    /**
     * Avis de {@code auteur} sur l'autre partie du don de {@code annonce}.
     *
     * @throws RegleMetierException si le don n'a pas eu lieu, si l'auteur n'en est pas une
     *                              partie, ou si la note sort de 1 à 5
     */
    public static Avis surDon(Annonce annonce, Utilisateur auteur, int note, String commentaire) {
        Objects.requireNonNull(annonce, "annonce");
        Objects.requireNonNull(auteur, "auteur");
        if (!estEvaluable(annonce)) {
            throw new RegleMetierException("Seul un don effectué, à un bénéficiaire désigné, peut être évalué");
        }
        Utilisateur destinataire = autrePartie(annonce, auteur.getId());
        if (destinataire == null) {
            throw new RegleMetierException("Seuls le donneur et le bénéficiaire d'un don peuvent l'évaluer");
        }
        if (note < NOTE_MIN || note > NOTE_MAX) {
            throw new RegleMetierException("La note va de " + NOTE_MIN + " à " + NOTE_MAX);
        }
        Avis avis = new Avis();
        avis.annonce = annonce;
        avis.auteur = auteur;
        avis.destinataire = destinataire;
        avis.note = note;
        avis.commentaire = commentaire == null || commentaire.isBlank() ? null : commentaire.strip();
        return avis;
    }

    /**
     * Don effectué, dont le bénéficiaire est connu. Retirer l'annonce après le don ne
     * ferme pas l'évaluation : sinon le donneur pourrait empêcher tout avis sur lui.
     */
    public static boolean estEvaluable(Annonce annonce) {
        return annonce.getDateDon() != null && annonce.getReservataire() != null;
    }

    /**
     * L'autre partie du don pour l'utilisateur donné : le bénéficiaire pour le donneur,
     * le donneur pour le bénéficiaire, {@code null} pour quiconque d'autre.
     */
    public static Utilisateur autrePartie(Annonce annonce, Long utilisateurId) {
        Utilisateur reservataire = annonce.getReservataire();
        if (utilisateurId == null || reservataire == null) {
            return null;
        }
        if (annonce.estDonneePar(utilisateurId)) {
            return reservataire;
        }
        return utilisateurId.equals(reservataire.getId()) ? annonce.getDonneur() : null;
    }

    public int getNote() {
        return note;
    }

    public String getCommentaire() {
        return commentaire;
    }

    public Instant getDateCreation() {
        return dateCreation;
    }

    public Utilisateur getAuteur() {
        return auteur;
    }

    public Utilisateur getDestinataire() {
        return destinataire;
    }

    public Annonce getAnnonce() {
        return annonce;
    }
}
