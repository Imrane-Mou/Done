package fr.isima.web.dons.domaine;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Compte d'un membre de la plateforme. Il est adressé publiquement par son
 * {@code pseudo} ({@code /utilisateurs/{pseudo}}).
 */
@Entity
@Table(name = "utilisateur")
@EntityListeners(AuditingEntityListener.class)
public class Utilisateur extends EntiteBase {

    public static final String MOTIF_PSEUDO = "[a-z0-9_-]{3,30}";

    @NotBlank
    @Pattern(regexp = MOTIF_PSEUDO)
    @Column(nullable = false, unique = true, updatable = false, length = 30)
    private String pseudo;

    @NotBlank
    @Email
    @Size(max = 254)
    @Column(nullable = false, unique = true, length = 254)
    private String email;

    /** Empreinte BCrypt ; ne quitte jamais la couche service. */
    @NotBlank
    @Column(name = "mot_de_passe_hash", nullable = false, length = 100)
    private String motDePasseHash;

    @NotBlank
    @Size(min = 2, max = 60)
    @Column(name = "nom_affichage", nullable = false, length = 60)
    private String nomAffichage;

    /** Zone proposée par défaut dans les formulaires (facultative). */
    @Valid
    @Embedded
    @AttributeOverride(name = "codePostal", column = @Column(name = "zone_defaut_code_postal"))
    @AttributeOverride(name = "ville", column = @Column(name = "zone_defaut_ville"))
    @AttributeOverride(name = "departement", column = @Column(name = "zone_defaut_departement"))
    private Zone zoneDefaut;

    @CreatedDate
    @Column(name = "date_inscription", nullable = false, updatable = false)
    private Instant dateInscription;

    @LastModifiedDate
    @Column(name = "date_modification", nullable = false)
    private Instant dateModification;

    /** Interrupteur global : faux ⇒ aucune notification, quelles que soient les recherches. */
    @Column(name = "notifications_activees", nullable = false)
    private boolean notificationsActivees = true;

    /**
     * Incrémentée à chaque changement de mot de passe : elle entre dans la charge
     * utile des jetons, ce qui invalide d'un coup tous les jetons déjà émis.
     */
    @Column(name = "version_compte", nullable = false)
    private int versionCompte;

    /** Faux pour un compte suspendu par la modération : connexion et jetons refusés. */
    @Column(nullable = false)
    private boolean actif = true;

    /**
     * Chargés à la demande : afficher le donneur d'une annonce ou l'auteur d'un message n'a
     * pas besoin de ses rôles. L'authentification les charge avec le compte
     * ({@code DepotUtilisateur.findAvecRolesByPseudo}).
     */
    @ElementCollection
    @CollectionTable(name = "utilisateur_role", joinColumns = @JoinColumn(name = "utilisateur_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Set<Role> roles = new HashSet<>(Set.of(Role.UTILISATEUR));

    /** Réservé à JPA. */
    protected Utilisateur() {
    }

    public Utilisateur(String pseudo, String email, String motDePasseHash, String nomAffichage) {
        this.pseudo = pseudo;
        this.email = normaliserEmail(email);
        this.motDePasseHash = motDePasseHash;
        this.nomAffichage = nomAffichage == null ? null : nomAffichage.strip();
    }

    public static String normaliserEmail(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    public void changerMotDePasse(String nouveauHash) {
        this.motDePasseHash = nouveauHash;
        this.versionCompte++;
    }

    /**
     * Suspension par la modération : le compte ne peut plus se connecter, et les jetons
     * déjà émis sont révoqués (comme après un changement de mot de passe).
     */
    public void suspendre() {
        if (actif) {
            this.actif = false;
            this.versionCompte++;
        }
    }

    public void modifierProfil(String nomAffichage, Zone zoneDefaut) {
        if (nomAffichage != null) {
            this.nomAffichage = nomAffichage.strip();
        }
        this.zoneDefaut = zoneDefaut;
    }

    public void activerNotifications(boolean actif) {
        this.notificationsActivees = actif;
    }

    public void ajouterRole(Role role) {
        roles.add(role);
    }

    /** Administrateur : gère les catégories et traite les signalements. */
    public boolean estAdministrateur() {
        return roles.contains(Role.ADMIN);
    }

    public String getPseudo() {
        return pseudo;
    }

    public String getEmail() {
        return email;
    }

    public String getMotDePasseHash() {
        return motDePasseHash;
    }

    public String getNomAffichage() {
        return nomAffichage;
    }

    public Zone getZoneDefaut() {
        return zoneDefaut;
    }

    public Instant getDateInscription() {
        return dateInscription;
    }

    public Instant getDateModification() {
        return dateModification;
    }

    public boolean isNotificationsActivees() {
        return notificationsActivees;
    }

    public int getVersionCompte() {
        return versionCompte;
    }

    public boolean isActif() {
        return actif;
    }

    public Set<Role> getRoles() {
        return Collections.unmodifiableSet(roles);
    }
}
