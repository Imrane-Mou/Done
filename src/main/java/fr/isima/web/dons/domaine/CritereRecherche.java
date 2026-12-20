package fr.isima.web.dons.domaine;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.hibernate.annotations.BatchSize;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Critères de recherche d'annonces — <b>structure partagée</b>.
 * <p>
 * Le même objet sert (1) à lier les paramètres de {@code GET /annonces},
 * (2) à persister une recherche sauvegardée, (3) à construire la
 * {@code Specification} de filtrage. Il n'existe donc qu'une seule
 * implémentation du filtrage dans toute l'application.
 * <p>
 * Classe mutable (setters) pour la liaison des paramètres et des formulaires ;
 * chaque setter normalise sa valeur.
 */
@Embeddable
public class CritereRecherche {

    public static final String MOTIF_DEPARTEMENT = "\\d{2}|2[AB]|9[78]\\d";

    @Size(max = 100)
    @Column(name = "critere_texte", length = 100)
    private String texte;

    @Pattern(regexp = Zone.MOTIF_CODE_POSTAL)
    @Column(name = "critere_code_postal", length = 5)
    private String codePostal;

    @Pattern(regexp = MOTIF_DEPARTEMENT)
    @Column(name = "critere_departement", length = 3)
    private String departement;

    @BatchSize(size = 50)
    @ElementCollection
    @CollectionTable(name = "recherche_etat", joinColumns = @JoinColumn(name = "recherche_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "etat", nullable = false, length = 20)
    private Set<Etat> etats = new HashSet<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "critere_mode_remise", length = 30)
    private ModeRemise modeRemise;

    @Size(max = Annonce.MAX_MOTS_CLES)
    @BatchSize(size = 50)
    @ElementCollection
    @CollectionTable(name = "recherche_mot_cle", joinColumns = @JoinColumn(name = "recherche_id"))
    @Column(name = "libelle", nullable = false, length = MotCle.LONGUEUR_MAX)
    private Set<String> motsCles = new HashSet<>();

    @Column(name = "critere_uniquement_en_lot")
    private Boolean uniquementEnLot;

    /** Identifiant d'une catégorie : elle et ses sous-catégories ({@code ?categorie=…}). */
    @Column(name = "critere_categorie_id")
    private Long categorie;

    public CritereRecherche() {
    }

    /** Copie indépendante (pour sauvegarder les critères d'une recherche interactive). */
    public CritereRecherche copie() {
        CritereRecherche copie = new CritereRecherche();
        copie.texte = texte;
        copie.codePostal = codePostal;
        copie.departement = departement;
        copie.etats = new HashSet<>(etats);
        copie.modeRemise = modeRemise;
        copie.motsCles = new HashSet<>(motsCles);
        copie.uniquementEnLot = uniquementEnLot;
        copie.categorie = categorie;
        return copie;
    }

    /** Remplace tous les critères par ceux d'un autre objet (conserve les collections gérées par JPA). */
    public void remplacerPar(CritereRecherche autre) {
        texte = autre.texte;
        codePostal = autre.codePostal;
        departement = autre.departement;
        setEtats(autre.etats);
        modeRemise = autre.modeRemise;
        setMotsCles(autre.motsCles);
        uniquementEnLot = autre.uniquementEnLot;
        categorie = autre.categorie;
    }

    public boolean estVide() {
        return texte == null && codePostal == null && departement == null && etats.isEmpty()
                && modeRemise == null && motsCles.isEmpty() && uniquementEnLot == null && categorie == null;
    }

    private static String nettoyer(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.strip();
    }

    public String getTexte() {
        return texte;
    }

    public void setTexte(String texte) {
        this.texte = nettoyer(texte);
    }

    public String getCodePostal() {
        return codePostal;
    }

    public void setCodePostal(String codePostal) {
        this.codePostal = nettoyer(codePostal);
    }

    public String getDepartement() {
        return departement;
    }

    public void setDepartement(String departement) {
        String propre = nettoyer(departement);
        this.departement = propre == null ? null : propre.toUpperCase(Locale.ROOT);
    }

    /** Ensemble trié (ordre de l'énumération), non modifiable. */
    public Set<Etat> getEtats() {
        return etats.isEmpty() ? Collections.emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(etats));
    }

    public void setEtats(Set<Etat> etats) {
        this.etats.clear();
        if (etats != null) {
            etats.stream().filter(Objects::nonNull).forEach(this.etats::add);
        }
    }

    public ModeRemise getModeRemise() {
        return modeRemise;
    }

    public void setModeRemise(ModeRemise modeRemise) {
        this.modeRemise = modeRemise;
    }

    /** Libellés normalisés, triés, non modifiables. */
    public Set<String> getMotsCles() {
        return Collections.unmodifiableSet(new TreeSet<>(motsCles));
    }

    /**
     * Chaque libellé est normalisé par {@link MotCle#normaliser(String)}.
     * (Paramètre de type {@code Set}, comme le getter : sinon la propriété ne serait
     * pas inscriptible pour la liaison des paramètres de requête.)
     */
    public void setMotsCles(Set<String> motsCles) {
        this.motsCles.clear();
        if (motsCles != null) {
            motsCles.stream().map(MotCle::normaliser).filter(m -> !m.isEmpty()).forEach(this.motsCles::add);
        }
    }

    public Boolean getUniquementEnLot() {
        return uniquementEnLot;
    }

    public void setUniquementEnLot(Boolean uniquementEnLot) {
        this.uniquementEnLot = uniquementEnLot;
    }

    public Long getCategorie() {
        return categorie;
    }

    public void setCategorie(Long categorie) {
        this.categorie = categorie;
    }

    @Override
    public boolean equals(Object autre) {
        return autre instanceof CritereRecherche c
                && Objects.equals(texte, c.texte)
                && Objects.equals(codePostal, c.codePostal)
                && Objects.equals(departement, c.departement)
                && Objects.equals(new HashSet<>(etats), new HashSet<>(c.etats))
                && modeRemise == c.modeRemise
                && Objects.equals(new HashSet<>(motsCles), new HashSet<>(c.motsCles))
                && Objects.equals(uniquementEnLot, c.uniquementEnLot)
                && Objects.equals(categorie, c.categorie);
    }

    @Override
    public int hashCode() {
        return Objects.hash(texte, codePostal, departement, modeRemise, uniquementEnLot, categorie);
    }
}
