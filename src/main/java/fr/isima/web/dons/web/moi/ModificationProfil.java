package fr.isima.web.dons.web.moi;

import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.Length;

/**
 * Corps de {@code PATCH /moi} et formulaire du tableau de bord : seuls les champs
 * présents sont modifiés. Zone par défaut : code postal et ville ensemble, ou
 * tous deux vides pour l'effacer.
 */
public class ModificationProfil {

    @Length(min = 2, max = 60)
    private String nomAffichage;

    /** Interrupteur global des notifications (toutes recherches confondues). */
    private Boolean notificationsActivees;

    @Pattern(regexp = "|\\d{5}", message = "5 chiffres")
    private String codePostal;

    @Length(max = 100)
    private String ville;

    public static ModificationProfil depuis(Utilisateur utilisateur) {
        ModificationProfil profil = new ModificationProfil();
        profil.nomAffichage = utilisateur.getNomAffichage();
        profil.notificationsActivees = utilisateur.isNotificationsActivees();
        if (utilisateur.getZoneDefaut() != null) {
            profil.codePostal = utilisateur.getZoneDefaut().getCodePostal();
            profil.ville = utilisateur.getZoneDefaut().getVille();
        }
        return profil;
    }

    public String getNomAffichage() {
        return nomAffichage;
    }

    public void setNomAffichage(String nomAffichage) {
        this.nomAffichage = nomAffichage;
    }

    public Boolean getNotificationsActivees() {
        return notificationsActivees;
    }

    public void setNotificationsActivees(Boolean notificationsActivees) {
        this.notificationsActivees = notificationsActivees;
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
        this.ville = ville == null ? null : ville.strip();
    }
}
