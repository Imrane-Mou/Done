package fr.isima.web.dons.domaine;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Annonce de don d'un objet.
 * <p>
 * {@code version} (verrouillage optimiste) et {@code dateModification} sont les
 * sources respectives de l'ETag et de l'en-tête {@code Last-Modified}.
 */
@Entity
@Table(name = "annonce")
@EntityListeners(AuditingEntityListener.class)
public class Annonce extends EntiteBase {

    public static final int MAX_MOTS_CLES = 10;
    public static final int MAX_PHOTOS = 6;

    @NotBlank
    @Size(min = 5, max = 120)
    @Column(nullable = false, length = 120)
    private String titre;

    @NotBlank
    @Size(min = 10, max = 5000)
    @Column(nullable = false, length = 5000)
    private String description;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Etat etat;

    /** Positionnée au premier passage à {@link StatutAnnonce#PUBLIEE}. */
    @Column(name = "date_publication")
    private Instant datePublication;

    /**
     * Positionnée au passage à {@link StatutAnnonce#DONNEE} et conservée si l'annonce est
     * retirée ensuite : preuve durable que le don a eu lieu, condition d'un {@link Avis}.
     */
    @Column(name = "date_don")
    private Instant dateDon;

    @CreatedDate
    @Column(name = "date_creation", nullable = false, updatable = false)
    private Instant dateCreation;

    @LastModifiedDate
    @Column(name = "date_modification", nullable = false)
    private Instant dateModification;

    @Valid
    @NotNull
    @Embedded
    @AttributeOverride(name = "codePostal", column = @Column(name = "zone_code_postal", nullable = false))
    @AttributeOverride(name = "ville", column = @Column(name = "zone_ville", nullable = false))
    @AttributeOverride(name = "departement", column = @Column(name = "zone_departement", nullable = false))
    private Zone zone;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "mode_remise", nullable = false, length = 30)
    private ModeRemise modeRemise;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutAnnonce statut = StatutAnnonce.BROUILLON;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "donneur_id", nullable = false, updatable = false)
    private Utilisateur donneur;

    /** Personne pour qui l'annonce est réservée ; renseigné seulement pendant (ou après) la réservation. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reservataire_id")
    private Utilisateur reservataire;

    @Size(max = MAX_MOTS_CLES)
    @ManyToMany
    @JoinTable(name = "annonce_mot_cle",
            joinColumns = @JoinColumn(name = "annonce_id"),
            inverseJoinColumns = @JoinColumn(name = "mot_cle_id"))
    private Set<MotCle> motsCles = new HashSet<>();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lot_id")
    private Lot lot;

    /** Catégorie (racine ou sous-catégorie) ; toute annonce en a une. */
    @NotNull
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "categorie_id", nullable = false)
    private Categorie categorie;

    /**
     * Photos, la première étant la photo principale. Collection <b>possédée</b> par
     * l'annonce (association unidirectionnelle) : ajouter ou retirer une photo
     * incrémente {@code version} et met à jour {@code dateModification}, donc l'ETag
     * et le {@code Last-Modified} de l'annonce changent avec ses photos.
     */
    @Size(max = MAX_PHOTOS)
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "annonce_id", nullable = false, updatable = false)
    @OrderBy("id")
    private List<Photo> photos = new ArrayList<>();

    /** Réservé à JPA. */
    protected Annonce() {
    }

    public Annonce(Utilisateur donneur, String titre, String description,
                   Etat etat, Zone zone, ModeRemise modeRemise, Categorie categorie) {
        this.donneur = Objects.requireNonNull(donneur, "donneur");
        modifier(titre, description, etat, zone, modeRemise);
        classerDans(categorie);
    }

    /** Remplace le contenu descriptif de l'annonce (hors statut, mots-clés et lot). */
    public void modifier(String titre, String description, Etat etat, Zone zone, ModeRemise modeRemise) {
        this.titre = titre == null ? null : titre.strip();
        this.description = description == null ? null : description.strip();
        this.etat = etat;
        this.zone = zone;
        this.modeRemise = modeRemise;
    }

    /**
     * Classe l'annonce dans une catégorie (sans effet si elle y est déjà).
     *
     * @throws RegleMetierException si la catégorie n'accueille plus de nouvelle annonce (inactive)
     */
    public void classerDans(Categorie nouvelle) {
        Objects.requireNonNull(nouvelle, "categorie");
        if (nouvelle.equals(categorie)) {
            return;
        }
        if (!nouvelle.estSelectionnable()) {
            throw new RegleMetierException("La catégorie « " + nouvelle.getNom() + " » n'accueille plus d'annonce");
        }
        categorie = nouvelle;
    }

    /**
     * Applique une transition de statut, refusée si le cycle de vie l'interdit.
     * Demander le statut courant est sans effet (idempotence).
     *
     * @return vrai s'il s'agit de la <b>première</b> publication de l'annonce,
     *         c'est-à-dire du moment où les recherches sauvegardées doivent être notifiées
     */
    public boolean changerStatut(StatutAnnonce cible, Instant maintenant) {
        Objects.requireNonNull(cible, "statut");
        if (cible == statut) {
            return false;
        }
        if (!statut.peutPasserA(cible)) {
            throw new TransitionInterditeException(statut, cible);
        }
        boolean premierePublication = cible == StatutAnnonce.PUBLIEE && datePublication == null;
        if (premierePublication) {
            datePublication = maintenant;
        }
        if (cible == StatutAnnonce.PUBLIEE) {
            reservataire = null;
        }
        if (cible == StatutAnnonce.DONNEE) {
            dateDon = maintenant;
        }
        statut = cible;
        return premierePublication;
    }

    /**
     * Réserve l'annonce publiée pour {@code beneficiaire}.
     *
     * @throws RegleMetierException         si le bénéficiaire est le donneur, ou si l'annonce est déjà réservée
     * @throws TransitionInterditeException si l'annonce n'est pas publiée
     */
    public void reserverPour(Utilisateur beneficiaire, Instant maintenant) {
        Objects.requireNonNull(beneficiaire, "beneficiaire");
        if (beneficiaire == donneur || (beneficiaire.getId() != null && beneficiaire.getId().equals(donneur.getId()))) {
            throw new RegleMetierException("Le donneur ne peut pas réserver sa propre annonce");
        }
        if (statut == StatutAnnonce.RESERVEE) {
            throw new RegleMetierException("Cette annonce est déjà réservée");
        }
        changerStatut(StatutAnnonce.RESERVEE, maintenant);
        reservataire = beneficiaire;
    }

    public void remplacerMotsCles(Collection<MotCle> nouveaux) {
        Set<MotCle> distincts = new HashSet<>(nouveaux);
        verifierNombreMotsCles(distincts.size());
        motsCles.retainAll(distincts);
        motsCles.addAll(distincts);
    }

    /** Ajout idempotent d'un mot-clé. */
    public void ajouterMotCle(MotCle motCle) {
        if (motsCles.stream().anyMatch(m -> m.getLibelle().equals(motCle.getLibelle()))) {
            return;
        }
        verifierNombreMotsCles(motsCles.size() + 1);
        motsCles.add(motCle);
    }

    /** Retrait idempotent d'un mot-clé (libellé brut ou normalisé). */
    public void retirerMotCle(String libelle) {
        String normalise = MotCle.normaliser(libelle);
        motsCles.removeIf(m -> m.getLibelle().equals(normalise));
    }

    /**
     * Ajoute une photo en dernière position.
     *
     * @throws RegleMetierException si l'annonce a déjà {@value #MAX_PHOTOS} photos
     */
    public Photo ajouterPhoto(FormatPhoto format, int taille, String empreinteSha256, Instant maintenant) {
        if (photos.size() >= MAX_PHOTOS) {
            throw new RegleMetierException("Une annonce porte au plus " + MAX_PHOTOS + " photos");
        }
        Photo photo = new Photo(format, taille, empreinteSha256, maintenant);
        photos.add(photo);
        return photo;
    }

    /** Vrai si une photo de même contenu (même empreinte SHA-256) figure déjà dans l'annonce. */
    public boolean contientPhoto(String empreinteSha256) {
        return photos.stream().anyMatch(photo -> Objects.equals(photo.getEmpreinteSha256(), empreinteSha256));
    }

    /** Retrait idempotent d'une photo (ses octets sont supprimés avec elle). */
    public void retirerPhoto(Long photoId) {
        photos.removeIf(photo -> photo.getId() != null && photo.getId().equals(photoId));
    }

    private static void verifierNombreMotsCles(int nombre) {
        if (nombre > MAX_MOTS_CLES) {
            throw new RegleMetierException("Une annonce porte au plus " + MAX_MOTS_CLES + " mots-clés");
        }
    }

    /**
     * Un brouillon ou une annonce retirée n'existe que pour son donneur : pour
     * quiconque d'autre, elle est « introuvable » (pas de divulgation de son existence).
     */
    public boolean estConsultablePar(Long appelantId) {
        return estDonneePar(appelantId)
                || (statut != StatutAnnonce.BROUILLON && statut != StatutAnnonce.RETIREE);
    }

    /** Vrai si l'utilisateur d'identifiant donné est le donneur (sans charger le proxy). */
    public boolean estDonneePar(Long utilisateurId) {
        return utilisateurId != null && utilisateurId.equals(donneur.getId());
    }

    /** Utilisé exclusivement par {@link Lot}, garant de l'invariant de donneur. */
    void affecterLot(Lot nouveauLot) {
        this.lot = nouveauLot;
    }

    public String getTitre() {
        return titre;
    }

    public String getDescription() {
        return description;
    }

    public Etat getEtat() {
        return etat;
    }

    public Instant getDatePublication() {
        return datePublication;
    }

    /** Date du don, {@code null} si l'annonce n'a jamais été donnée. */
    public Instant getDateDon() {
        return dateDon;
    }

    public Instant getDateCreation() {
        return dateCreation;
    }

    public Instant getDateModification() {
        return dateModification;
    }

    public Zone getZone() {
        return zone;
    }

    public ModeRemise getModeRemise() {
        return modeRemise;
    }

    public StatutAnnonce getStatut() {
        return statut;
    }

    public Utilisateur getDonneur() {
        return donneur;
    }

    /** Bénéficiaire de la réservation, {@code null} si l'annonce n'est pas (ou plus) réservée pour quelqu'un. */
    public Utilisateur getReservataire() {
        return reservataire;
    }

    public Set<MotCle> getMotsCles() {
        return Collections.unmodifiableSet(motsCles);
    }

    public Lot getLot() {
        return lot;
    }

    public Categorie getCategorie() {
        return categorie;
    }

    public List<Photo> getPhotos() {
        return Collections.unmodifiableList(photos);
    }
}
