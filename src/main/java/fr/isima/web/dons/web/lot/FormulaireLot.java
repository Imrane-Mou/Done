package fr.isima.web.dons.web.lot;

import fr.isima.web.dons.domaine.Lot;
import jakarta.validation.constraints.NotBlank;
import org.hibernate.validator.constraints.Length;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Corps de {@code POST /lots} et {@code PUT /lots/{id}}, et formulaire HTML.
 * {@code annonces} (identifiants) n'est pris en compte qu'à la création ; ensuite,
 * la sous-ressource {@code /lots/{id}/annonces/{annonceId}} sert à rattacher/détacher.
 */
public class FormulaireLot {

    @NotBlank
    @Length(min = 5, max = 120)
    private String titre;

    @Length(max = 2000)
    private String description;

    private Set<Long> annonces = new LinkedHashSet<>();

    public static FormulaireLot depuis(Lot lot) {
        FormulaireLot formulaire = new FormulaireLot();
        formulaire.titre = lot.getTitre();
        formulaire.description = lot.getDescription();
        return formulaire;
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

    public Set<Long> getAnnonces() {
        return annonces;
    }

    public void setAnnonces(Set<Long> annonces) {
        this.annonces = annonces == null ? new LinkedHashSet<>() : new LinkedHashSet<>(annonces);
    }
}
