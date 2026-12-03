package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Objects;

/**
 * Zone géographique d'une annonce (valeur immuable).
 * <p>
 * Le département est <b>dérivé</b> du code postal à la construction ; il n'est
 * jamais saisi. Les colonnes sont préfixées {@code zone_} par l'entité qui l'embarque.
 */
@Embeddable
public class Zone {

    public static final String MOTIF_CODE_POSTAL = "\\d{5}";

    @NotBlank
    @Pattern(regexp = MOTIF_CODE_POSTAL)
    @Column(name = "code_postal", length = 5)
    private String codePostal;

    @NotBlank
    @Size(max = 100)
    @Column(name = "ville", length = 100)
    private String ville;

    @Column(name = "departement", length = 3)
    private String departement;

    /** Réservé à JPA. */
    protected Zone() {
    }

    public Zone(String codePostal, String ville) {
        String cp = codePostal == null ? "" : codePostal.strip();
        if (!cp.matches(MOTIF_CODE_POSTAL)) {
            throw new RegleMetierException("Code postal invalide (5 chiffres attendus) : " + codePostal);
        }
        if (ville == null || ville.isBlank()) {
            throw new RegleMetierException("La ville est obligatoire");
        }
        this.codePostal = cp;
        this.ville = ville.strip();
        this.departement = deriverDepartement(cp);
    }

    /**
     * Département correspondant à un code postal :
     * Corse {@code 2A} (codes &lt; 20200) / {@code 2B}, outre-mer sur trois caractères
     * ({@code 971}…{@code 988}), sinon les deux premiers chiffres.
     */
    public static String deriverDepartement(String codePostal) {
        if (codePostal.startsWith("20")) {
            return Integer.parseInt(codePostal) < 20200 ? "2A" : "2B";
        }
        if (codePostal.startsWith("97") || codePostal.startsWith("98")) {
            return codePostal.substring(0, 3);
        }
        return codePostal.substring(0, 2);
    }

    public String getCodePostal() {
        return codePostal;
    }

    public String getVille() {
        return ville;
    }

    public String getDepartement() {
        return departement;
    }

    @Override
    public boolean equals(Object autre) {
        return autre instanceof Zone zone
                && Objects.equals(codePostal, zone.codePostal)
                && Objects.equals(ville, zone.ville);
    }

    @Override
    public int hashCode() {
        return Objects.hash(codePostal, ville);
    }

    @Override
    public String toString() {
        return codePostal + " " + ville;
    }
}
