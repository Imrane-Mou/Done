package fr.isima.web.dons.web.annonce;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Zone;
import fr.isima.web.dons.service.DonneesAnnonce;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.Length;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Contenu complet d'une annonce : corps de {@code POST /annonces} et de
 * {@code PUT /annonces/{id}}, et formulaire HTML (classe mutable pour Thymeleaf).
 * Ses contraintes alimentent aussi les propriétés des affordances HAL-FORMS
 * ({@code @Length} plutôt que {@code @Size} sur les chaînes : rendu en
 * {@code minLength}/{@code maxLength}).
 */
public class FormulaireAnnonce {

    @NotBlank
    @Length(min = 5, max = 120)
    private String titre;

    @NotBlank
    @Length(min = 10, max = 5000)
    private String description;

    @NotNull
    private Etat etat;

    @NotBlank
    @Pattern(regexp = Zone.MOTIF_CODE_POSTAL, message = "5 chiffres")
    private String codePostal;

    @NotBlank
    @Length(max = 100)
    private String ville;

    @NotNull
    private ModeRemise modeRemise;

    @Size(max = Annonce.MAX_MOTS_CLES)
    private Set<String> motsCles = new LinkedHashSet<>();

    /** Facultatif : {@code BROUILLON} (défaut) ou {@code PUBLIEE} à la création. */
    private StatutAnnonce statut;

    /**
     * Identifiant de la catégorie ({@code /categories/{id}}). Facultatif pour l'API : à
     * défaut, « Divers » à la création et catégorie inchangée lors d'un remplacement.
     */
    private Long categorie;

    public static FormulaireAnnonce depuis(Annonce annonce) {
        FormulaireAnnonce formulaire = new FormulaireAnnonce();
        formulaire.titre = annonce.getTitre();
        formulaire.description = annonce.getDescription();
        formulaire.etat = annonce.getEtat();
        formulaire.codePostal = annonce.getZone().getCodePostal();
        formulaire.ville = annonce.getZone().getVille();
        formulaire.modeRemise = annonce.getModeRemise();
        formulaire.motsCles = annonce.getMotsCles().stream().map(MotCle::getLibelle)
                .collect(Collectors.toCollection(TreeSet::new));
        formulaire.statut = annonce.getStatut();
        formulaire.categorie = annonce.getCategorie().getId();
        return formulaire;
    }

    public DonneesAnnonce versDonnees() {
        return new DonneesAnnonce(titre, description, etat, codePostal, ville, modeRemise, motsCles, statut,
                null, categorie);
    }

    public String getTitre() {
        return titre;
    }

    public void setTitre(String titre) {
        this.titre = titre;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Etat getEtat() {
        return etat;
    }

    public void setEtat(Etat etat) {
        this.etat = etat;
    }

    public String getCodePostal() {
        return codePostal;
    }

    public void setCodePostal(String codePostal) {
        this.codePostal = codePostal == null ? null : codePostal.strip();
    }

    public String getVille() {
        return ville;
    }

    public void setVille(String ville) {
        this.ville = ville;
    }

    public ModeRemise getModeRemise() {
        return modeRemise;
    }

    public void setModeRemise(ModeRemise modeRemise) {
        this.modeRemise = modeRemise;
    }

    public Set<String> getMotsCles() {
        return motsCles;
    }

    /** Accepte aussi une saisie « velo, sport » (séparée par des virgules) depuis un champ texte. */
    public void setMotsCles(Set<String> motsCles) {
        this.motsCles = motsCles == null ? new LinkedHashSet<>() : new LinkedHashSet<>(motsCles);
    }

    public StatutAnnonce getStatut() {
        return statut;
    }

    public void setStatut(StatutAnnonce statut) {
        this.statut = statut;
    }

    public Long getCategorie() {
        return categorie;
    }

    public void setCategorie(Long categorie) {
        this.categorie = categorie;
    }
}
