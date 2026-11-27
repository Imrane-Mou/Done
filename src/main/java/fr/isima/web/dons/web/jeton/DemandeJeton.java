package fr.isima.web.dons.web.jeton;

import jakarta.validation.constraints.NotBlank;

import java.util.Locale;

/** Identifiants soumis à {@code POST /jetons} (JSON ou formulaire). */
public record DemandeJeton(@NotBlank String pseudo, @NotBlank String motDePasse) {

    public String pseudoNormalise() {
        return pseudo.strip().toLowerCase(Locale.ROOT);
    }
}
