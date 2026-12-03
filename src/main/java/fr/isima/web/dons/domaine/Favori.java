package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.domain.Persistable;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;

/**
 * Mise en favori d'une annonce par un utilisateur.
 * <p>
 * La clé primaire {@code (utilisateur_id, annonce_id)} rend l'ajout naturellement
 * idempotent ({@code PUT /moi/favoris/{annonceId}}).
 */
@Entity
@Table(name = "favori")
@EntityListeners(AuditingEntityListener.class)
public class Favori implements Persistable<FavoriId> {

    @EmbeddedId
    private FavoriId id;

    @MapsId("utilisateurId")
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "utilisateur_id")
    private Utilisateur utilisateur;

    @MapsId("annonceId")
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "annonce_id")
    private Annonce annonce;

    @CreatedDate
    @Column(name = "date_ajout", nullable = false, updatable = false)
    private Instant dateAjout;

    /** Clé attribuée par l'application : on indique à Spring Data s'il faut un INSERT. */
    @Transient
    private boolean nouveau = true;

    /** Réservé à JPA. */
    protected Favori() {
    }

    public Favori(Utilisateur utilisateur, Annonce annonce) {
        this.id = new FavoriId(utilisateur.getId(), annonce.getId());
        this.utilisateur = utilisateur;
        this.annonce = annonce;
    }

    @PostLoad
    @PostPersist
    void marquerPersiste() {
        this.nouveau = false;
    }

    @Override
    public FavoriId getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return nouveau;
    }

    public Utilisateur getUtilisateur() {
        return utilisateur;
    }

    public Annonce getAnnonce() {
        return annonce;
    }

    public Instant getDateAjout() {
        return dateAjout;
    }

    @Override
    public boolean equals(Object autre) {
        return autre instanceof Favori favori && id != null && id.equals(favori.getId());
    }

    @Override
    public int hashCode() {
        return Favori.class.hashCode();
    }
}
