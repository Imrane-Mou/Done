package fr.isima.web.dons.web.annonce;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Zone;
import fr.isima.web.dons.service.DonneesAnnonce;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.Length;

import java.util.Set;

/**
 * Corps de {@code PATCH /annonces/{id}} (JSON Merge Patch, RFC 7396) : seuls les
 * champs présents sont modifiés — par exemple {@code {"statut":"RESERVEE"}}.
 * (Classe à setters et non record : les propriétés doivent apparaître
 * inscriptibles dans l'affordance HAL-FORMS.)
 */
public class ModificationAnnonce {

    @Length(min = 5, max = 120)
    private String titre;

    @Length(min = 10, max = 5000)
    private String description;

    private Etat etat;

    @Pattern(regexp = Zone.MOTIF_CODE_POSTAL)
    private String codePostal;

    @Length(min = 1, max = 100)
    private String ville;

    private ModeRemise modeRemise;

    @Size(max = Annonce.MAX_MOTS_CLES)
    private Set<String> motsCles;

    private StatutAnnonce statut;

    /** Pseudo de la personne pour qui l'annonce est réservée ; exige {@code "statut": "RESERVEE"}. */
    @Length(max = 30)
    private String reservePour;

    /** Identifiant de la nouvelle catégorie ({@code /categories/{id}}). */
    private Long categorie;

    public DonneesAnnonce versDonnees() {
        String beneficiaire = reservePour == null || reservePour.isBlank() ? null : reservePour.strip();
        return new DonneesAnnonce(titre, description, etat, codePostal, ville, modeRemise, motsCles, statut,
                beneficiaire, categorie);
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
        this.codePostal = codePostal;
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

    public void setMotsCles(Set<String> motsCles) {
        this.motsCles = motsCles;
    }

    public StatutAnnonce getStatut() {
        return statut;
    }

    public void setStatut(StatutAnnonce statut) {
        this.statut = statut;
    }

    public String getReservePour() {
        return reservePour;
    }

    public void setReservePour(String reservePour) {
        this.reservePour = reservePour;
    }

    public Long getCategorie() {
        return categorie;
    }

    public void setCategorie(Long categorie) {
        this.categorie = categorie;
    }
}
