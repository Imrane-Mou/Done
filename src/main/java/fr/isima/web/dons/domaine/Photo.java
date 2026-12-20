package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Photo d'une annonce : métadonnées seules, les octets sont dans {@link ContenuPhoto}.
 * <p>
 * Une photo est <b>immuable</b> : la remplacer, c'est en retirer une et en ajouter
 * une autre, sous un nouvel identifiant. Le contenu servi à une URL donnée ne change
 * donc jamais, ce qui permet de le mettre en cache longtemps.
 * <p>
 * Elle n'existe qu'au sein de son annonce ({@link Annonce#ajouterPhoto}), qui en
 * possède la collection.
 */
@Entity
@Table(name = "photo")
public class Photo extends EntiteBase {

    /** 2 Mio : une photo de téléphone recompressée y tient largement. */
    public static final int TAILLE_MAX = 2 * 1024 * 1024;

    /**
     * 25 millions de pixels (6000 × 4000, un appareil de 24 Mpx) : au-delà, quelques
     * kilo-octets d'image très compressible obligeraient le navigateur de chaque visiteur
     * à décoder des centaines de mégaoctets (bombe de décompression).
     */
    public static final long PIXELS_MAX = 25_000_000L;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private FormatPhoto format;

    @Column(nullable = false, updatable = false)
    private int taille;

    @Column(name = "date_ajout", nullable = false, updatable = false)
    private Instant dateAjout;

    /**
     * SHA-256 du contenu, en hexadécimal : la même image ne figure pas deux fois dans une
     * annonce. Inconnue ({@code null}) pour les photos enregistrées avant la migration V6.
     */
    @Column(name = "empreinte_sha256", length = 64, updatable = false)
    private String empreinteSha256;

    /** Réservé à JPA. */
    protected Photo() {
    }

    Photo(FormatPhoto format, int taille, String empreinteSha256, Instant dateAjout) {
        this.format = Objects.requireNonNull(format, "format");
        this.taille = taille;
        this.empreinteSha256 = Objects.requireNonNull(empreinteSha256, "empreinteSha256");
        this.dateAjout = Objects.requireNonNull(dateAjout, "dateAjout");
    }

    /** SHA-256 des octets, en hexadécimal minuscule (64 caractères). */
    public static String empreinteSha256(byte[] octets) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(octets));
        } catch (NoSuchAlgorithmException e) {
            // Algorithme exigé de toute machine virtuelle Java : ne peut pas manquer.
            throw new IllegalStateException(e);
        }
    }

    public FormatPhoto getFormat() {
        return format;
    }

    /** Taille en octets. */
    public int getTaille() {
        return taille;
    }

    public Instant getDateAjout() {
        return dateAjout;
    }

    public String getEmpreinteSha256() {
        return empreinteSha256;
    }
}
