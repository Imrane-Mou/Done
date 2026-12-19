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
import java.util.Objects;

/**
 * Un membre en bloque un autre.
 * <p>
 * <b>Règle</b> : deux membres ne communiquent plus dès que l'un a bloqué l'autre, dans
 * un sens comme dans l'autre : ni nouvelle conversation, ni nouveau message. Les
 * conversations existantes restent lisibles. Le blocage n'a pas d'autre effet
 * (annonces, réservations et avis ne changent pas).
 * <p>
 * La clé primaire {@code (bloqueur_id, bloque_id)} exclut les doublons et rend le
 * blocage idempotent ({@code PUT /moi/blocages/{pseudo}}).
 */
@Entity
@Table(name = "blocage_utilisateur")
@EntityListeners(AuditingEntityListener.class)
public class BlocageUtilisateur implements Persistable<BlocageId> {

    @EmbeddedId
    private BlocageId id;

    @MapsId("bloqueurId")
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "bloqueur_id")
    private Utilisateur bloqueur;

    @MapsId("bloqueId")
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "bloque_id")
    private Utilisateur bloque;

    @CreatedDate
    @Column(name = "date_blocage", nullable = false, updatable = false)
    private Instant dateBlocage;

    /** Clé attribuée par l'application : on indique à Spring Data s'il faut un INSERT. */
    @Transient
    private boolean nouveau = true;

    /** Réservé à JPA. */
    protected BlocageUtilisateur() {
    }

    /** @throws RegleMetierException si le membre veut se bloquer lui-même */
    public BlocageUtilisateur(Utilisateur bloqueur, Utilisateur bloque) {
        Objects.requireNonNull(bloqueur, "bloqueur");
        Objects.requireNonNull(bloque, "bloque");
        if (bloqueur.equals(bloque)) {
            throw new RegleMetierException("Vous ne pouvez pas vous bloquer vous-même");
        }
        this.id = new BlocageId(bloqueur.getId(), bloque.getId());
        this.bloqueur = bloqueur;
        this.bloque = bloque;
    }

    @PostLoad
    @PostPersist
    void marquerPersiste() {
        this.nouveau = false;
    }

    @Override
    public BlocageId getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return nouveau;
    }

    public Utilisateur getBloqueur() {
        return bloqueur;
    }

    public Utilisateur getBloque() {
        return bloque;
    }

    public Instant getDateBlocage() {
        return dateBlocage;
    }

    @Override
    public boolean equals(Object autre) {
        return autre instanceof BlocageUtilisateur blocage && id != null && id.equals(blocage.getId());
    }

    @Override
    public int hashCode() {
        return BlocageUtilisateur.class.hashCode();
    }
}
