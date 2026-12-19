package fr.isima.web.dons.web.moi;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.Zone;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.Length;

import java.util.Set;

/**
 * Corps de {@code PATCH /moi/recherches/{id}} (JSON Merge Patch) : par exemple
 * {@code {"notificationsActivees": false}} pour couper les notifications de cette recherche.
 */
public class ModificationRecherche {

    @Length(min = 2, max = 60)
    private String nom;
    @Length(max = 100)
    private String texte;
    @Pattern(regexp = "|" + Zone.MOTIF_CODE_POSTAL)
    private String codePostal;
    @Pattern(regexp = "|" + CritereRecherche.MOTIF_DEPARTEMENT, flags = Pattern.Flag.CASE_INSENSITIVE)
    private String departement;
    private Set<Etat> etats;
    private ModeRemise modeRemise;
    @Size(max = Annonce.MAX_MOTS_CLES)
    private Set<String> motsCles;
    private Boolean uniquementEnLot;
    private Long categorie;
    private Boolean notificationsActivees;

    /** Vrai si au moins un critère est présent. */
    public boolean modifieCriteres() {
        return texte != null || codePostal != null || departement != null || etats != null || modeRemise != null
                || motsCles != null || uniquementEnLot != null || categorie != null;
    }

    /** Critères actuels fusionnés avec les champs présents (un champ vide efface le critère). */
    public CritereRecherche fusionnerAvec(CritereRecherche actuels) {
        CritereRecherche resultat = actuels.copie();
        if (texte != null) {
            resultat.setTexte(texte);
        }
        if (codePostal != null) {
            resultat.setCodePostal(codePostal);
        }
        if (departement != null) {
            resultat.setDepartement(departement);
        }
        if (etats != null) {
            resultat.setEtats(etats);
        }
        if (modeRemise != null) {
            resultat.setModeRemise(modeRemise);
        }
        if (motsCles != null) {
            resultat.setMotsCles(motsCles);
        }
        if (uniquementEnLot != null) {
            resultat.setUniquementEnLot(uniquementEnLot);
        }
        if (categorie != null) {
            resultat.setCategorie(categorie);
        }
        return resultat;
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
        this.etats = etats;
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
        this.motsCles = motsCles;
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

    public Boolean getNotificationsActivees() {
        return notificationsActivees;
    }

    public void setNotificationsActivees(Boolean notificationsActivees) {
        this.notificationsActivees = notificationsActivees;
    }
}
