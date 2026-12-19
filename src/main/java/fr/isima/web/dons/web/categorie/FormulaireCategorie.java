package fr.isima.web.dons.web.categorie;

import fr.isima.web.dons.service.DonneesCategorie;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corps de {@code POST /categories} et de {@code PUT /categories/{id}} (administrateurs). */
public class FormulaireCategorie {

    @NotBlank
    @Size(min = 2, max = 60)
    private String nom;

    @Size(max = 500)
    private String description;

    /** Identifiant de la catégorie parente ; absent pour une catégorie principale. */
    private Long parent;

    /** Absent : {@code true}. */
    private Boolean active;

    DonneesCategorie versDonnees() {
        return new DonneesCategorie(nom, description, parent, active == null || active);
    }

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        this.nom = nom;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Long getParent() {
        return parent;
    }

    public void setParent(Long parent) {
        this.parent = parent;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }
}
