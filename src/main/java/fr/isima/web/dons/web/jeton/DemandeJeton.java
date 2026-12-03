package fr.isima.web.dons.web.jeton;

import jakarta.validation.constraints.NotBlank;

import java.util.Locale;

/**
 * Identifiants soumis à {@code POST /jetons} (JSON ou formulaire). Classe à setters :
 * liaison de formulaire et propriétés inscriptibles dans l'affordance HAL-FORMS.
 */
public class DemandeJeton {

    @NotBlank
    private String pseudo;

    @NotBlank
    private String motDePasse;

    public String pseudoNormalise() {
        return pseudo.strip().toLowerCase(Locale.ROOT);
    }

    public String getPseudo() {
        return pseudo;
    }

    public void setPseudo(String pseudo) {
        this.pseudo = pseudo;
    }

    public String getMotDePasse() {
        return motDePasse;
    }

    public void setMotDePasse(String motDePasse) {
        this.motDePasse = motDePasse;
    }
}
