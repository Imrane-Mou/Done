package fr.isima.web.dons.web.utilisateur;

import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.web.support.OctetsMax;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

/**
 * Données d'inscription — formulaire HTML ou corps JSON de {@code POST /utilisateurs}
 * (classe mutable : Thymeleaf et la liaison de formulaires ont besoin de setters).
 */
public class FormulaireInscription {

    @NotBlank
    @Pattern(regexp = Utilisateur.MOTIF_PSEUDO,
            message = "3 à 30 caractères : lettres minuscules, chiffres, « _ » ou « - »")
    private String pseudo;

    @NotBlank
    @Email
    @Size(max = 254)
    private String email;

    /** BCrypt refuse un mot de passe de plus de 72 octets : la limite porte aussi sur l'encodage UTF-8. */
    @NotBlank
    @Size(min = 8, max = 72, message = "8 à 72 caractères")
    @OctetsMax(72)
    private String motDePasse;

    @NotBlank
    @Size(min = 2, max = 60)
    private String nomAffichage;

    public String getPseudo() {
        return pseudo;
    }

    /** Le pseudo est insensible à la casse : saisi « Marie », il devient « marie ». */
    public void setPseudo(String pseudo) {
        this.pseudo = pseudo == null ? null : pseudo.strip().toLowerCase(Locale.ROOT);
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email == null ? null : email.strip();
    }

    public String getMotDePasse() {
        return motDePasse;
    }

    public void setMotDePasse(String motDePasse) {
        this.motDePasse = motDePasse;
    }

    public String getNomAffichage() {
        return nomAffichage;
    }

    public void setNomAffichage(String nomAffichage) {
        this.nomAffichage = nomAffichage;
    }
}
