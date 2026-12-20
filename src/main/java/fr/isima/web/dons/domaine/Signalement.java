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
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.Objects;

/**
 * Signalement d'une annonce inappropriée <b>ou</b> d'un membre abusif, adressé aux
 * administrateurs.
 * <p>
 * Invariants (aussi garantis en SQL) : exactement une cible ; on ne se signale pas
 * soi-même ; un membre n'a qu'un signalement en attente par cible ; un signalement
 * traité porte sa date de traitement et l'administrateur qui l'a traité.
 */
@Entity
@Table(name = "signalement")
@EntityListeners(AuditingEntityListener.class)
public class Signalement extends EntiteBase {

    public static final int DESCRIPTION_MAX = 1000;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private MotifSignalement motif;

    @Size(max = DESCRIPTION_MAX)
    @Column(length = DESCRIPTION_MAX, updatable = false)
    private String description;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutSignalement statut = StatutSignalement.EN_ATTENTE;

    @CreatedDate
    @Column(name = "date_creation", nullable = false, updatable = false)
    private Instant dateCreation;

    @Column(name = "date_traitement")
    private Instant dateTraitement;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "auteur_id", nullable = false, updatable = false)
    private Utilisateur auteur;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "annonce_id", updatable = false)
    private Annonce annonce;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "utilisateur_signale_id", updatable = false)
    private Utilisateur utilisateurSignale;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "administrateur_traitant_id")
    private Utilisateur administrateurTraitant;

    /**
     * {@code TRUE} tant que le signalement est en attente, {@code null} ensuite : clé des
     * contraintes d'unicité « un signalement en attente par auteur et par cible » (la base
     * ignore les {@code NULL}, donc les signalements traités).
     */
    @Column(name = "en_attente")
    private Boolean enAttente = Boolean.TRUE;

    /** Réservé à JPA. */
    protected Signalement() {
    }

    private Signalement(Utilisateur auteur, MotifSignalement motif, String description) {
        this.auteur = Objects.requireNonNull(auteur, "auteur");
        this.motif = Objects.requireNonNull(motif, "motif");
        this.description = description == null || description.isBlank() ? null : description.strip();
        if (motif == MotifSignalement.AUTRE && this.description == null) {
            throw new RegleMetierException("Précisez le motif du signalement dans sa description");
        }
    }

    /** @throws RegleMetierException si l'auteur signale sa propre annonce */
    public static Signalement surAnnonce(Utilisateur auteur, Annonce annonce, MotifSignalement motif,
                                         String description) {
        Signalement signalement = new Signalement(auteur, motif, description);
        if (annonce.estDonneePar(auteur.getId())) {
            throw new RegleMetierException("Vous ne pouvez pas signaler votre propre annonce");
        }
        signalement.annonce = annonce;
        return signalement;
    }

    /** @throws RegleMetierException si l'auteur se signale lui-même */
    public static Signalement surUtilisateur(Utilisateur auteur, Utilisateur signale, MotifSignalement motif,
                                             String description) {
        Signalement signalement = new Signalement(auteur, motif, description);
        if (signale.equals(auteur)) {
            throw new RegleMetierException("Vous ne pouvez pas vous signaler vous-même");
        }
        signalement.utilisateurSignale = signale;
        return signalement;
    }

    /**
     * Décision d'un administrateur. Redonner la décision déjà prise est sans effet
     * (idempotence) ; revenir sur une décision est refusé.
     *
     * @return vrai si la décision vient d'être prise (et ses conséquences doivent être appliquées)
     * @throws TransitionInterditeException si le signalement a déjà reçu une autre décision
     */
    public boolean traiter(StatutSignalement decision, Utilisateur administrateur, Instant maintenant) {
        Objects.requireNonNull(decision, "decision");
        if (decision == statut) {
            return false;
        }
        if (!statut.peutPasserA(decision)) {
            throw new TransitionInterditeException(statut, decision);
        }
        statut = decision;
        administrateurTraitant = Objects.requireNonNull(administrateur, "administrateur");
        dateTraitement = Objects.requireNonNull(maintenant, "maintenant");
        enAttente = null;
        return true;
    }

    public boolean estAuteur(Long utilisateurId) {
        return utilisateurId != null && utilisateurId.equals(auteur.getId());
    }

    public boolean concerneUneAnnonce() {
        return annonce != null;
    }

    public MotifSignalement getMotif() {
        return motif;
    }

    public String getDescription() {
        return description;
    }

    public StatutSignalement getStatut() {
        return statut;
    }

    public Instant getDateCreation() {
        return dateCreation;
    }

    public Instant getDateTraitement() {
        return dateTraitement;
    }

    public Utilisateur getAuteur() {
        return auteur;
    }

    public Annonce getAnnonce() {
        return annonce;
    }

    public Utilisateur getUtilisateurSignale() {
        return utilisateurSignale;
    }

    public Utilisateur getAdministrateurTraitant() {
        return administrateurTraitant;
    }
}
