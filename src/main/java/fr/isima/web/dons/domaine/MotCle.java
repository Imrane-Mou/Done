package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Mot-clé décrivant une annonce. Le libellé est toujours stocké <b>normalisé</b>
 * par {@link #normaliser(String)}, méthode utilisée partout (création, filtre,
 * recherche sauvegardée) : c'est ce qui garantit que les filtres correspondent.
 */
@Entity
@Table(name = "mot_cle")
public class MotCle extends EntiteBase {

    public static final int LONGUEUR_MIN = 2;
    public static final int LONGUEUR_MAX = 30;

    @NotBlank
    @Size(min = LONGUEUR_MIN, max = LONGUEUR_MAX)
    @Column(nullable = false, unique = true, length = LONGUEUR_MAX)
    private String libelle;

    /** Réservé à JPA. */
    protected MotCle() {
    }

    public MotCle(String libelleBrut) {
        String normalise = normaliser(libelleBrut);
        if (normalise.length() < LONGUEUR_MIN || normalise.length() > LONGUEUR_MAX) {
            throw new RegleMetierException("Un mot-clé normalisé doit compter entre "
                    + LONGUEUR_MIN + " et " + LONGUEUR_MAX + " caractères : « " + libelleBrut + " »");
        }
        this.libelle = normalise;
    }

    /**
     * Forme canonique d'un mot-clé : minuscules, accents retirés, toute suite de
     * caractères non alphanumériques (espaces, ponctuation) remplacée par un tiret,
     * sans tiret en début ni en fin. Exemple : {@code " À réparer ! "} → {@code "a-reparer"}.
     *
     * @return la forme normalisée, éventuellement vide ; jamais {@code null}
     */
    public static String normaliser(String brut) {
        if (brut == null) {
            return "";
        }
        String sansLigatures = brut.strip().toLowerCase(Locale.ROOT)
                .replace("œ", "oe").replace("æ", "ae").replace("ß", "ss");
        String sansAccents = Normalizer.normalize(sansLigatures, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return sansAccents.replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
    }

    public String getLibelle() {
        return libelle;
    }
}
