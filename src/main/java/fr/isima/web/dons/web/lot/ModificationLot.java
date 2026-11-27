package fr.isima.web.dons.web.lot;

import fr.isima.web.dons.domaine.StatutLot;
import org.hibernate.validator.constraints.Length;

/**
 * Corps de {@code PATCH /lots/{id}} (JSON Merge Patch) : par exemple
 * {@code {"statut":"RESERVE"}}, propagé aux annonces du lot.
 */
public class ModificationLot {

    @Length(min = 5, max = 120)
    private String titre;

    @Length(max = 2000)
    private String description;

    private StatutLot statut;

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

    public StatutLot getStatut() {
        return statut;
    }

    public void setStatut(StatutLot statut) {
        this.statut = statut;
    }
}
