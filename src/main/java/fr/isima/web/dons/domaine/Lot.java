package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Lot d'objets d'un même donneur, cédés ensemble (transaction groupée).
 * <p>
 * <b>Invariant</b> : toutes les annonces du lot ont le même donneur que le lot.
 * Il est garanti ici, seul point par lequel une annonce entre dans un lot.
 */
@Entity
@Table(name = "lot")
@EntityListeners(AuditingEntityListener.class)
public class Lot extends EntiteBase {

    @NotBlank
    @Size(min = 5, max = 120)
    @Column(nullable = false, length = 120)
    private String titre;

    @Size(max = 2000)
    @Column(length = 2000)
    private String description;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "donneur_id", nullable = false, updatable = false)
    private Utilisateur donneur;

    @CreatedDate
    @Column(name = "date_creation", nullable = false, updatable = false)
    private Instant dateCreation;

    @LastModifiedDate
    @Column(name = "date_modification", nullable = false)
    private Instant dateModification;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutLot statut = StatutLot.OUVERT;

    @OneToMany(mappedBy = "lot")
    private Set<Annonce> annonces = new HashSet<>();

    /** Réservé à JPA. */
    protected Lot() {
    }

    public Lot(Utilisateur donneur, String titre, String description) {
        this.donneur = Objects.requireNonNull(donneur, "donneur");
        modifier(titre, description);
    }

    public void modifier(String titre, String description) {
        this.titre = titre == null ? null : titre.strip();
        this.description = description == null || description.isBlank() ? null : description.strip();
    }

    /**
     * Rattache une annonce au lot (idempotent).
     *
     * @throws RegleMetierException si l'annonce n'appartient pas au donneur du lot
     *                              ou figure déjà dans un autre lot
     */
    public void rattacher(Annonce annonce) {
        if (!annonce.estDonneePar(donneur.getId())) {
            throw new RegleMetierException(
                    "Une annonce ne peut être rattachée qu'à un lot de son propre donneur");
        }
        if (annonce.getLot() != null && !annonce.getLot().equals(this)) {
            throw new RegleMetierException("L'annonce fait déjà partie d'un autre lot");
        }
        if (statut == StatutLot.DONNE || statut == StatutLot.RETIRE) {
            throw new RegleMetierException("Ce lot est clos : on ne peut plus y ajouter d'annonce");
        }
        if (annonce.getStatut() == StatutAnnonce.DONNEE || annonce.getStatut() == StatutAnnonce.RETIREE) {
            throw new RegleMetierException("Une annonce donnée ou retirée ne peut pas rejoindre un lot");
        }
        annonce.affecterLot(this);
        annonces.add(annonce);
    }

    /** Détache une annonce du lot (idempotent). */
    public void detacher(Annonce annonce) {
        if (this.equals(annonce.getLot())) {
            annonce.affecterLot(null);
        }
        annonces.remove(annonce);
    }

    /** Libère toutes les annonces, préalable à la suppression du lot. */
    public void detacherTout() {
        annonces.forEach(a -> a.affecterLot(null));
        annonces.clear();
    }

    /**
     * Transaction groupée : le statut du lot se propage à ses annonces
     * (réserver le lot réserve ses annonces publiées, le donner donne les annonces
     * réservées, le rouvrir les remet en ligne) ; retirer le lot libère ses annonces.
     */
    public void changerStatut(StatutLot cible, Instant maintenant) {
        Objects.requireNonNull(cible, "statut");
        if (cible == statut) {
            return;
        }
        if (!statut.peutPasserA(cible)) {
            throw new TransitionInterditeException(statut, cible);
        }
        statut = cible;
        switch (cible) {
            case RESERVE -> propager(StatutAnnonce.PUBLIEE, StatutAnnonce.RESERVEE, maintenant);
            case DONNE -> propager(StatutAnnonce.RESERVEE, StatutAnnonce.DONNEE, maintenant);
            case OUVERT -> propager(StatutAnnonce.RESERVEE, StatutAnnonce.PUBLIEE, maintenant);
            case RETIRE -> detacherTout();
        }
    }

    private void propager(StatutAnnonce depuis, StatutAnnonce vers, Instant maintenant) {
        annonces.stream().filter(a -> a.getStatut() == depuis).forEach(a -> a.changerStatut(vers, maintenant));
    }

    /** Un lot retiré n'existe plus que pour son donneur. */
    public boolean estConsultablePar(Long appelantId) {
        return estConstituePar(appelantId) || statut != StatutLot.RETIRE;
    }

    public boolean estConstituePar(Long utilisateurId) {
        return utilisateurId != null && utilisateurId.equals(donneur.getId());
    }

    public String getTitre() {
        return titre;
    }

    public String getDescription() {
        return description;
    }

    public Utilisateur getDonneur() {
        return donneur;
    }

    public Instant getDateCreation() {
        return dateCreation;
    }

    public Instant getDateModification() {
        return dateModification;
    }

    public StatutLot getStatut() {
        return statut;
    }

    public Set<Annonce> getAnnonces() {
        return Collections.unmodifiableSet(annonces);
    }
}
