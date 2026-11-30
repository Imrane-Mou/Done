package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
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

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private FormatPhoto format;

    @Column(nullable = false, updatable = false)
    private int taille;

    @Column(name = "date_ajout", nullable = false, updatable = false)
    private Instant dateAjout;

    /** Réservé à JPA. */
    protected Photo() {
    }

    Photo(FormatPhoto format, int taille, Instant dateAjout) {
        this.format = Objects.requireNonNull(format, "format");
        this.taille = taille;
        this.dateAjout = Objects.requireNonNull(dateAjout, "dateAjout");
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
}
