package fr.isima.web.dons.web.moi;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.RechercheSauvegardee;
import fr.isima.web.dons.domaine.Zone;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.Length;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Corps de {@code POST /moi/recherches} et {@code PUT /moi/recherches/{id}}, et
 * formulaire HTML : le nom, les critères (mêmes noms que les paramètres de
 * {@code GET /annonces}) et l'activation des notifications.
 */
public class FormulaireRecherche {

    @NotBlank
    @Length(min = 2, max = 60)
    private String nom;

    @Length(max = 100)
    private String texte;

    @Pattern(regexp = "|" + Zone.MOTIF_CODE_POSTAL, message = "5 chiffres")
    private String codePostal;

    @Pattern(regexp = "|" + CritereRecherche.MOTIF_DEPARTEMENT, flags = Pattern.Flag.CASE_INSENSITIVE,
            message = "2 chiffres, 2A, 2B ou 97x")
    private String departement;

    private Set<Etat> etats = new LinkedHashSet<>();

    private ModeRemise modeRemise;

    @Size(max = Annonce.MAX_MOTS_CLES)
    private Set<String> motsCles = new LinkedHashSet<>();

    private Boolean uniquementEnLot;

    /** Identifiant d'une catégorie ; une catégorie principale inclut ses sous-catégories. */
    private Long categorie;

    private boolean notificationsActivees = true;

    public static FormulaireRecherche depuis(RechercheSauvegardee recherche) {
        FormulaireRecherche formulaire = depuis(recherche.getCriteres());
        formulaire.nom = recherche.getNom();
        formulaire.notificationsActivees = recherche.isNotificationsActivees();
        return formulaire;
    }

    /** Préremplissage depuis une recherche interactive (« sauvegarder cette recherche »). */
    public static FormulaireRecherche depuis(CritereRecherche criteres) {
        FormulaireRecherche formulaire = new FormulaireRecherche();
        formulaire.texte = criteres.getTexte();
        formulaire.codePostal = criteres.getCodePostal();
        formulaire.departement = criteres.getDepartement();
        formulaire.etats = new LinkedHashSet<>(criteres.getEtats());
        formulaire.modeRemise = criteres.getModeRemise();
        formulaire.motsCles = new LinkedHashSet<>(criteres.getMotsCles());
        formulaire.uniquementEnLot = criteres.getUniquementEnLot();
        formulaire.categorie = criteres.getCategorie();
        return formulaire;
    }

    /** Critères normalisés (les setters de {@link CritereRecherche} normalisent chaque valeur). */
    public CritereRecherche versCriteres() {
        CritereRecherche criteres = new CritereRecherche();
        criteres.setTexte(texte);
        criteres.setCodePostal(codePostal);
        criteres.setDepartement(departement);
        criteres.setEtats(etats);
        criteres.setModeRemise(modeRemise);
        criteres.setMotsCles(motsCles);
        criteres.setUniquementEnLot(uniquementEnLot);
        criteres.setCategorie(categorie);
        return criteres;
    }

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        this.nom = nom;
    }

    public String getTexte() {
        return texte;
    }

    public void setTexte(String texte) {
        this.texte = texte;
    }

    public String getCodePostal() {
        return codePostal;
    }

    public void setCodePostal(String codePostal) {
        this.codePostal = codePostal;
    }

    public String getDepartement() {
        return departement;
    }

    public void setDepartement(String departement) {
        this.departement = departement;
    }

    public Set<Etat> getEtats() {
        return etats;
    }

    public void setEtats(Set<Etat> etats) {
        this.etats = etats == null ? new LinkedHashSet<>() : new LinkedHashSet<>(etats);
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

    public void setMotsCles(Set<String> motsCles) {
        this.motsCles = motsCles == null ? new LinkedHashSet<>() : new LinkedHashSet<>(motsCles);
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

    public boolean isNotificationsActivees() {
        return notificationsActivees;
    }

    public void setNotificationsActivees(boolean notificationsActivees) {
        this.notificationsActivees = notificationsActivees;
    }
}
