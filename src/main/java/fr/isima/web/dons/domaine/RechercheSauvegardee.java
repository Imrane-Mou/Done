package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.hibernate.annotations.OptimisticLock;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.Objects;

/**
 * Recherche enregistrée par un utilisateur. Lorsqu'une nouvelle annonce y
 * correspond, une notification est créée — sauf si {@code notificationsActivees}
 * est faux (aspect « désactivable » du sujet).
 */
@Entity
@Table(name = "recherche_sauvegardee")
@EntityListeners(AuditingEntityListener.class)
public class RechercheSauvegardee extends EntiteBase {

    @NotBlank
    @Size(min = 2, max = 60)
    @Column(nullable = false, length = 60)
    private String nom;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "proprietaire_id", nullable = false, updatable = false)
    private Utilisateur proprietaire;

    @Valid
    @NotNull
    @Embedded
    private CritereRecherche criteres = new CritereRecherche();

    @Column(name = "notifications_activees", nullable = false)
    private boolean notificationsActivees = true;

    @CreatedDate
    @Column(name = "date_creation", nullable = false, updatable = false)
    private Instant dateCreation;

    @LastModifiedDate
    @Column(name = "date_modification", nullable = false)
    private Instant dateModification;

    /**
     * Borne du rattrapage : annonces publiées après cet instant non encore examinées.
     * Donnée technique : sa mise à jour n'incrémente pas la version (ni l'ETag) de la recherche.
     */
    @OptimisticLock(excluded = true)
    @Column(name = "derniere_verification")
    private Instant derniereVerification;

    /** Réservé à JPA. */
    protected RechercheSauvegardee() {
    }

    public RechercheSauvegardee(Utilisateur proprietaire, String nom, CritereRecherche criteres, Instant maintenant) {
        this.proprietaire = Objects.requireNonNull(proprietaire, "proprietaire");
        this.derniereVerification = maintenant;
        modifier(nom, criteres);
    }

    public void modifier(String nom, CritereRecherche nouveauxCriteres) {
        if (nom != null) {
            this.nom = nom.strip();
        }
        if (nouveauxCriteres != null) {
            this.criteres.remplacerPar(nouveauxCriteres);
        }
    }

    public void activerNotifications(boolean actif) {
        this.notificationsActivees = actif;
    }

    public void marquerVerifiee(Instant instant) {
        this.derniereVerification = instant;
    }

    /**
     * Règle de notification : notifications actives sur la recherche <b>et</b> sur le
     * compte du propriétaire, et propriétaire distinct du donneur de l'annonce.
     */
    public boolean peutNotifierPour(Long donneurId) {
        return notificationsActivees && proprietaire.isNotificationsActivees()
                && !proprietaire.getId().equals(donneurId);
    }

    public boolean appartientA(Long utilisateurId) {
        return utilisateurId != null && utilisateurId.equals(proprietaire.getId());
    }

    public String getNom() {
        return nom;
    }

    public Utilisateur getProprietaire() {
        return proprietaire;
    }

    public CritereRecherche getCriteres() {
        return criteres;
    }

    public boolean isNotificationsActivees() {
        return notificationsActivees;
    }

    public Instant getDateCreation() {
        return dateCreation;
    }

    public Instant getDateModification() {
        return dateModification;
    }

    public Instant getDerniereVerification() {
        return derniereVerification;
    }
}
